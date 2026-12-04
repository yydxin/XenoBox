package io.xenobox.android.data

import android.content.Context
import io.nekohasekai.sagernet.bg.ServiceDiagnostics
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import libcore.Libcore
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal data class LogEntry(
    val time: String,
    val level: String,
    val source: String,
    val message: String,
    val details: String = "",
    val epochMillis: Long = 0L,
) {
    fun line() = "$time  $level  $source  $message"
    fun export() = if (details.isBlank()) line() else "${line()}\n$details"
}

internal object DiagnosticLog {
    private val events = MutableStateFlow<List<LogEntry>>(emptyList())
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val level = Regex("""^[^\p{L}\[]*(?:\[)?(DEBUG|TRACE|INFO|WARN(?:ING)?|ERROR|FATAL|PANIC)(?=\W)""", RegexOption.IGNORE_CASE)
    private val time = Regex("""\b\d{2}:\d{2}:\d{2}\b""")

    fun info(source: String, message: String) = append("INFO", source, message)
    fun warn(source: String, message: String) = append("WARN", source, message)

    private fun append(level: String, source: String, message: String) {
        val now = System.currentTimeMillis()
        val entry = LogEntry(LocalTime.now().format(clock), level, source, message, epochMillis = now)
        events.update { list ->
            val previous = list.lastOrNull()
            if (previous?.source == source && previous.message == message) list else (list + entry).takeLast(100)
        }
    }

    fun snapshot(context: Context): List<LogEntry> {
        val input = File(context.cacheDir, "neko.log")
        val core = if (!input.isFile) emptyList() else runCatching {
            RandomAccessFile(input, "r").use { file ->
                val skip = (file.length() - 64 * 1024).coerceAtLeast(0)
                file.seek(skip)
                val buffer = ByteArray((file.length() - skip).toInt().coerceIn(0, 64 * 1024))
                val read = file.read(buffer)
                if (read <= 0) emptyList()
                else buffer.decodeToString(endIndex = read).lineSequence().drop(if (skip > 0L) 1 else 0)
                    .mapNotNull(::projectCoreMessage).toList().takeLast(250)
            }
        }.getOrDefault(emptyList())
        val journal = ServiceDiagnostics.snapshot(context).map { item ->
            val stamp = Instant.ofEpochMilli(item.timestamp).atZone(ZoneId.systemDefault()).format(clock)
            LogEntry(stamp, item.level, item.source, item.summary, item.details, item.timestamp)
        }
        return (core + (journal + events.value).sortedBy(LogEntry::epochMillis)).takeLast(350)
    }

    // Only print fixed descriptions classified from core records. Original text can contain addresses and credentials.
    private fun projectCoreMessage(line: String): LogEntry? {
        val rawLevel = level.find(line)?.groupValues?.get(1)?.uppercase() ?: return null
        val severity = when (rawLevel) {
            "DEBUG", "TRACE" -> "DEBUG"
            "ERROR", "FATAL", "PANIC" -> "ERROR"
            "WARN", "WARNING" -> "WARN"
            else -> "INFO"
        }
        val raw = line.lowercase()
        val description = when {
            "timeout" in raw || "deadline exceeded" in raw -> "连接或请求超时"
            "refused" in raw -> "远端拒绝连接"
            "reset" in raw -> "连接被重置"
            "certificate" in raw || "handshake" in raw || "tls" in raw -> "TLS 事件"
            "dns" in raw || "resolve" in raw -> "DNS 解析事件"
            "parse" in raw || "decode" in raw || "unmarshal" in raw -> "数据解析事件"
            "config" in raw -> "配置加载事件"
            "started" in raw -> "核心启动"
            "stopped" in raw || "shutdown" in raw -> "核心停止"
            "inbound" in raw -> "入站连接事件"
            "outbound" in raw || "connection" in raw -> "出站连接事件"
            severity == "ERROR" || severity == "WARN" -> "核心报告异常"
            else -> "核心运行事件"
        }
        return LogEntry(time.find(line)?.value ?: "—", severity, "Go 核心", description,
            ServiceDiagnostics.safeCoreDetails(line))
    }

    fun clear(context: Context) {
        check(ServiceDiagnostics.clear(context)) { "Diagnostic journal unavailable" }
        events.value = emptyList()
        Libcore.nekoLogClear()
    }
}
