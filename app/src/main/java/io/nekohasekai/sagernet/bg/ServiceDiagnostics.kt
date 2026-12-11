package io.nekohasekai.sagernet.bg

import android.content.Context
import android.os.Process
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.fmt.EmptyProxyChainException
import io.nekohasekai.sagernet.plugin.PluginManager
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.UnknownHostException

internal enum class ServiceStage(val label: String) {
    Authorization("VPN 授权"),
    Dispatch("发送服务启动请求"),
    Binder("连接服务进程"),
    NativeInit("加载 Go 核心"),
    Notification("注册前台通知"),
    Profile("读取所选配置"),
    Receivers("注册服务事件"),
    Network("监听底层网络"),
    Configuration("生成核心配置"),
    Plugin("初始化协议插件"),
    CoreConfig("Go 核心读取配置"),
    CoreStart("启动 Go 核心"),
    Tun("建立 Android VPN 隧道"),
    WakeLock("配置唤醒锁"),
    Reload("重载连接"),
    Cleanup("清理服务资源"),
    State("服务状态"),
}

internal data class ServiceDiagnostic(
    val timestamp: Long,
    val level: String,
    val source: String,
    val summary: String,
    val details: String = "",
)

internal object ServiceDiagnostics {
    private const val MaxBytes = 128 * 1024
    private const val MaxEntries = 90
    private val guard = Any()
    private val qualifiedSymbol = Regex("""[\p{L}\p{N}_.$<>]+""")
    private val sourceFile = Regex("""[\p{L}\p{N}_.$-]+\.(kt|java|go)""")
    private val configIndex = Regex("""\b(?:inbounds|outbounds|endpoints|route\.rules|dns\.servers|dns\.rules)\[\d{1,5}]""")
    private val causePatterns = listOf(
        "decode config" to "decode config",
        "create service" to "create service",
        "address already in use" to "bind: address already in use",
        "eaddrinuse" to "EADDRINUSE",
        "invalid argument" to "invalid argument",
        "permission denied" to "permission denied",
        "operation not permitted" to "operation not permitted",
        "not allowed to start" to "startForegroundService: not allowed",
        "foregroundservicetypenotallowed" to "ForegroundServiceTypeNotAllowedException",
        "vpnservice.builder.establish() returned null" to "VpnService.Builder.establish() returned null",
        "android vpn tun setup failed" to "Android VPN TUN setup failed",
        "intfbox.opentun" to "intfBox.OpenTun",
        "syscall.dup" to "syscall.Dup",
        "missing tun" to "missing TUN inbound",
        "unknown outbound" to "unknown outbound",
        "unknown inbound" to "unknown inbound",
        "unknown field" to "unknown JSON field",
        "invalid character" to "invalid JSON character",
        "no such file" to "no such file",
        "no such host" to "no such host",
        "network is unreachable" to "network is unreachable",
        "connection refused" to "connection refused",
        "deadline exceeded" to "context deadline exceeded",
        "timeout" to "timeout",
        "already started" to "already started",
        "unsupported" to "unsupported option or operation",
    )
    private val exitCode = Regex("""\bexit code:\s*(-?\d{1,6})\b""", RegexOption.IGNORE_CASE)

    fun event(context: Context, stage: ServiceStage, summary: String) {
        append(context, ServiceDiagnostic(System.currentTimeMillis(), "INFO", stage.label, summary))
    }

    fun failure(context: Context, stage: ServiceStage, error: Throwable): String {
        val type = symbol(error.javaClass.name).substringAfterLast('.')
        val message = scrubbedMessage(error.message.orEmpty())
        val summary = if (message.isEmpty()) {
            "${stage.label}失败 · $type"
        } else {
            "${stage.label}失败 · $type: $message"
        }
        append(context, ServiceDiagnostic(System.currentTimeMillis(), "ERROR", stage.label, summary, safeTrace(error)))
        return when (error) {
            is EmptyProxyChainException -> context.getString(R.string.empty_proxy_chain)
            is PluginManager.PluginNotFoundException -> "当前配置所需的协议插件未安装。请查看运行日志。"
            is UnknownHostException -> "${stage.label}失败，未能解析服务器。请查看运行日志。"
            else -> "$summary。请查看运行日志。"
        }
    }

    /** Only built-in diagnostic phrases and known structural indices pass through the export boundary. */
    fun safeCoreDetails(message: String): String {
        val lower = message.lowercase(java.util.Locale.ROOT)
        val phrases = causePatterns.mapNotNull { (key, safe) -> safe.takeIf { key in lower } }
        val indices = configIndex.findAll(lower).take(5).map { it.value }.distinct().toList()
        val exit = exitCode.find(lower)?.groupValues?.get(1)?.let { listOf("exit code: $it") }.orEmpty()
        return (phrases + indices + exit).distinct().joinToString(" • ")
    }

    // The full error message, with anything that could identify a server
    // or credential scrubbed out. The old whitelist-only approach dropped
    // the actual cause entirely (e.g. a gomobile proxyerror whose message
    // matched no known phrase), leaving nothing to diagnose from.
    private val scrubPatterns = listOf(
        Regex("""[a-zA-Z][a-zA-Z0-9+.-]*://\S+""") to "<url>",
        Regex("""\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b""") to "<uuid>",
        Regex("""\b(?:\d{1,3}\.){3}\d{1,3}(?::\d{1,5})?\b""") to "<ip>",
        Regex("""\[[0-9a-fA-F:]{2,}\](?::\d{1,5})?""") to "<ip>",
        Regex("""\b(?:[a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}(?::\d{1,5})?\b""") to "<host>",
        Regex("""[A-Za-z0-9+/=_-]{24,}""") to "<token>",
    )

    private fun scrubbedMessage(message: String): String {
        var result = message.replace(Regex("""\s+"""), " ").trim()
        for ((pattern, replacement) in scrubPatterns) {
            result = pattern.replace(result, replacement)
        }
        return result.take(400)
    }

    private fun safeTrace(error: Throwable): String = buildString {
        val seen = HashSet<Throwable>()
        var cause: Throwable? = error
        repeat(4) { index ->
            val current = cause ?: return@buildString
            if (!seen.add(current)) return@buildString
            if (index > 0) append("Caused by: ")
            appendLine(symbol(current.javaClass.name))
            val message = scrubbedMessage(current.message.orEmpty())
            if (message.isNotEmpty()) appendLine(message)
            val context = safeCoreDetails(current.message.orEmpty())
            if (context.isNotEmpty()) appendLine(context)
            current.stackTrace.take(15).forEach { frame ->
                append("  at ${symbol(frame.className)}.${symbol(frame.methodName)}")
                val file = frame.fileName?.takeIf { it.length <= 100 && sourceFile.matches(it) }
                if (file != null) append("($file:${frame.lineNumber})")
                else if (frame.isNativeMethod) append("(Native Method)")
                appendLine()
            }
            cause = current.cause
        }
    }.take(9_000).trimEnd()

    private fun symbol(value: String) =
        value.takeIf { it.length <= 220 && qualifiedSymbol.matches(it) } ?: "unknown"

    private fun append(context: Context, item: ServiceDiagnostic) {
        withJournal(context) { journal ->
            val json = JSONObject()
                .put("time", item.timestamp)
                .put("level", item.level)
                .put("stage", item.source)
                .put("summary", item.summary.take(240))
                .put("details", item.details)
                .put("pid", Process.myPid())
            val line = ("$json\n").encodeToByteArray()
            if (journal.length() + line.size > MaxBytes) {
                var remaining = MaxBytes / 2
                val keep = mutableListOf<ByteArray>()
                for (entry in tail(journal).asReversed().take(MaxEntries / 2)) {
                    val bytes = ("$entry\n").encodeToByteArray()
                    if (bytes.size > remaining) break
                    keep.add(bytes)
                    remaining -= bytes.size
                }
                journal.setLength(0)
                journal.seek(0)
                keep.asReversed().forEach { journal.write(it) }
            }
            journal.seek(journal.length())
            journal.write(line)
        }
    }

    fun snapshot(context: Context): List<ServiceDiagnostic> = withJournal(context) { file ->
        tail(file).mapNotNull { line ->
            runCatching {
                val record = JSONObject(line)
                val pid = record.optInt("pid")
                ServiceDiagnostic(record.getLong("time"), record.getString("level"), record.getString("stage"),
                    record.getString("summary"), "[PID $pid]\n" + record.optString("details"))
            }.getOrNull()
        }
    }.orEmpty()

    fun clear(context: Context): Boolean = withJournal(context) { file ->
        file.setLength(0)
        true
    } ?: false

    private fun tail(file: RandomAccessFile): List<String> {
        val offset = (file.length() - MaxBytes).coerceAtLeast(0)
        file.seek(offset)
        val bytes = ByteArray((file.length() - offset).toInt().coerceIn(0, MaxBytes))
        if (bytes.isEmpty()) return emptyList()
        file.readFully(bytes)
        return bytes.decodeToString().lineSequence().drop(if (offset == 0L) 0 else 1)
            .filter(String::isNotBlank).toList().takeLast(MaxEntries)
    }

    private fun <T> withJournal(context: Context, action: (RandomAccessFile) -> T): T? = synchronized(guard) {
        try {
            RandomAccessFile(File(context.noBackupFilesDir, "service-diagnostics.jsonl"), "rw").use { file ->
                file.channel.lock().use { action(file) }
            }
        } catch (error: Exception) {
            android.util.Log.w("XenoService", "Diagnostic journal unavailable (${error.javaClass.simpleName})")
            null
        }
    }
}
