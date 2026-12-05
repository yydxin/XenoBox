package io.xenobox.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import io.xenobox.android.Latency
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.DeviceNetwork
import io.xenobox.android.data.NetworkMeasurements
import io.xenobox.android.data.NetworkCheckSummary
import io.xenobox.android.data.SpeedResult
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import io.xenobox.android.data.IpRepository
import io.xenobox.android.data.Lookup
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
internal fun ManualPalette(color: Int?, change: (Int?) -> Unit, opacity: Float) {
    val colors = listOf("系统或壁纸" to null, "蓝色" to 0xff455e9a.toInt(),
        "青色" to 0xff006b60.toInt(), "紫色" to 0xff7253a0.toInt(), "琥珀色" to 0xff855217.toInt())
    Panel(opacity) {
        Text("主题配色", style = MaterialTheme.typography.titleMedium)
        InlineMenu(colors.map { (name, seed) -> (if (seed == color) "✓ $name" else name) to { change(seed) } })
    }
}

private data class NetworkCheck(val label: String, val source: String, val run: suspend () -> String?)
private data class CheckResult(val info: String, val elapsed: Long, val okay: Boolean?)

@Composable
internal fun NetworkDiagnosticsPage(model: XenoViewModel, device: DeviceNetwork, latency: Latency,
    stunAddress: String, advanced: () -> Unit, opacity: Float) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val ipRepository = remember { IpRepository() }
    val networkHistory by model.v2Preferences.networkHistory.collectAsStateWithLifecycle(emptyList())
    var task by remember { mutableStateOf<Job?>(null) }
    var results by remember { mutableStateOf<List<CheckResult>>(emptyList()) }
    var consent by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    val checks = listOf(
        NetworkCheck("网络连接", "Android ConnectivityManager") { check(device.online); device.label },
        NetworkCheck("DNS 解析", NetworkMeasurements.Host, NetworkMeasurements::dns),
        NetworkCheck("TCP 连接", NetworkMeasurements.Host, NetworkMeasurements::tcp),
        NetworkCheck("HTTPS 请求", NetworkMeasurements.Host, NetworkMeasurements::https),
        NetworkCheck("DNS 隐私", "Android LinkProperties") { NetworkMeasurements.privateDns(context) },
        NetworkCheck("IPv6 连通性", "api6.ipify.org") {
            when (val ipv6 = ipRepository.ipv6()) {
                is Lookup.Found -> "已获得公网 IPv6 地址"
                is Lookup.Failed -> throw java.io.IOException(ipv6.reason.label)
            }
        },
        NetworkCheck("NAT 检测", "用户配置的 STUN 服务") {
            stunAddress.takeIf(String::isNotBlank)?.let { NetworkMeasurements.nat(it) }
        },
    )
    Panel(opacity) {
        Text(device.label, style = MaterialTheme.typography.headlineSmall)
        Supporting(when {
            active -> "正在检查 · ${results.size}/${checks.size}"
            results.isEmpty() -> "等待诊断"
            results.any { it.okay == false } -> "发现连接问题"
            else -> "已完成网络检查"
        })
        if (active) LinearProgressIndicator(progress = { results.size.toFloat() / checks.size }, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ContinuousButton(onClick = { if (active) task?.cancel() else consent = true }) {
                Text(if (active) "取消诊断" else if (results.isEmpty()) "开始诊断" else "重新诊断")
            }
            TextButton(onClick = advanced) { Text("高级设置") }
        }
    }
    Panel(opacity) {
        checks.forEachIndexed { index, check ->
            val item = results.getOrNull(index)
            if (index > 0) HorizontalDivider()
            ToolResult(check.label, item?.info ?: if (active && index == results.size) "检查中…" else "待检查", item?.okay == false)
            Supporting(if (item == null || item.okay == null) check.source else "${check.source} · ${item.elapsed} ms")
        }
        Supporting("DNS 隐私显示 Android 为当前应用网络报告的私有 DNS 状态。VPN 自行处理的 DNS 和泄漏情况需要另行验证。")
    }
    Panel(opacity) {
        ToolResult("当前配置延迟", when (latency) {
            Latency.NotTested -> "待检查"
            Latency.Running -> "检查中…"
            is Latency.Measured -> "${latency.millis} ms"
            is Latency.Failed -> latency.title
        })
        TextButton(onClick = model::testConnection, enabled = latency != Latency.Running) { Text("测试当前配置") }
    }
    if (networkHistory.isNotEmpty()) Panel(opacity) {
        Text("最近网络诊断", style = MaterialTheme.typography.titleMedium)
        networkHistory.take(5).forEach { summary ->
            Supporting("${measurementTime(summary.time)} · 通过 ${summary.passed} · 失败 ${summary.failed} · 未检查 ${summary.skipped}")
        }
    }
    if (consent) Confirm("开始网络诊断", "Cloudflare、ipify 与配置的 STUN 服务会看到连接的出口地址。", { consent = false }) {
        active = true
        results = emptyList()
        task = scope.launch {
            try {
                for ((index, check) in checks.withIndex()) {
                    val start = SystemClock.elapsedRealtime()
                    val item = try {
                        val result = when {
                            index > 0 && !device.online -> null
                            else -> withTimeout(15_000) { check.run() }
                        }
                        val skipped = when {
                            !device.online -> "离线，未检查"
                            index == checks.lastIndex -> "未设置 STUN 服务器"
                            else -> "Android 未提供此网络的状态"
                        }
                        CheckResult(result ?: skipped, SystemClock.elapsedRealtime() - start, result?.let { true })
                    } catch (_: TimeoutCancellationException) {
                        CheckResult("请求超时", SystemClock.elapsedRealtime() - start, false)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        val message = when (index) {
                            0 -> "设备离线"
                            5 -> error.message ?: "IPv6 检测失败"
                            else -> NetworkMeasurements.failure(error)
                        }
                        CheckResult(message, SystemClock.elapsedRealtime() - start, false)
                    }
                    results = results + item
                    // STUN responses can contain endpoint information. Keep those details on this screen.
                    if (item.okay == false) io.xenobox.android.data.DiagnosticLog.warn("网络诊断", "${check.label}失败 · ${item.elapsed} ms")
                }
                try {
                    model.v2Preferences.recordNetworkCheck(NetworkCheckSummary(System.currentTimeMillis(),
                        results.count { it.okay == true }, results.count { it.okay == false }, results.count { it.okay == null }))
                } catch (_: java.io.IOException) {
                    model.notify("无法保存诊断历史。")
                }
            } finally {
                active = false
            }
        }
    }
}

@Composable
internal fun SpeedTestPage(model: XenoViewModel, opacity: Float) {
    val history by model.v2Preferences.speedHistory.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var task by remember { mutableStateOf<Job?>(null) }
    var stage by remember { mutableStateOf("等待测速") }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf<Long?>(null) }
    var upload by remember { mutableStateOf<Long?>(null) }
    var latency by remember { mutableStateOf<Long?>(null) }
    var jitter by remember { mutableStateOf<Long?>(null) }
    // Updates originate from OkHttp threads and are collected in the composition.
    val readings = remember { kotlinx.coroutines.flow.MutableStateFlow(Triple(0L, 1L, 0L)) }
    val reading by readings.collectAsStateWithLifecycle()
    val samples = remember { mutableStateListOf<Long>() }
    LaunchedEffect(reading) {
        if (busy && reading.first > 0) {
            if (samples.size == 45) samples.removeAt(0)
            samples.add(reading.third)
        }
    }
    Panel(opacity) {
        Text(stage, style = MaterialTheme.typography.titleMedium)
        SpeedGauge(reading.third)
        SpeedChart(samples)
        if (busy) LinearProgressIndicator(progress = { (reading.first.toFloat() / reading.second).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ContinuousButton(onClick = { if (busy) task?.cancel() else confirm = true }) {
                Text(if (busy) "取消测速" else if (download == null) "开始测速" else "重新测速")
            }
            Supporting("约 16 MB")
        }
    }
    Panel(opacity) {
        ToolResult("下载", download?.let(::speedText) ?: "—")
        HorizontalDivider()
        ToolResult("上传", upload?.let(::speedText) ?: "—")
        HorizontalDivider()
        ToolResult("延迟 / 抖动", if (latency == null) "—" else "$latency ms / $jitter ms")
        Supporting("Cloudflare 单连接采样，受链路、VPN、服务器及样本大小影响。")
    }
    if (history.isNotEmpty()) Panel(opacity) {
        Text("最近测速", style = MaterialTheme.typography.titleMedium)
        history.take(5).forEach { result ->
            Supporting("${measurementTime(result.time)} · ↓ ${speedText(result.download)} · ↑ ${speedText(result.upload)} · ${result.latency} ms")
        }
    }
    if (confirm) Confirm("开始测速", "Cloudflare 会收到连接的出口地址。预计消耗约 16 MB 数据。", { confirm = false }) {
        download = null
        upload = null
        latency = null
        jitter = null
        readings.value = Triple(0L, 1L, 0L)
        samples.clear()
        busy = true
        task = scope.launch {
            try {
                stage = "测量 HTTPS 延迟"
                val delays = NetworkMeasurements.delaySamples()
                latency = delays.sorted()[delays.size / 2]
                jitter = delays.zipWithNext { a, b -> abs(a - b).toDouble() }.average().roundToLong()
                stage = "测量下载速度"
                download = NetworkMeasurements.transfer(false) { done, total, rate -> readings.value = Triple(done, total, rate) }
                stage = "测量上传速度"
                readings.value = Triple(0L, 1L, 0L)
                upload = NetworkMeasurements.transfer(true) { done, total, rate -> readings.value = Triple(done, total, rate) }
                stage = "测速完成"
                try {
                    model.v2Preferences.recordSpeed(SpeedResult(System.currentTimeMillis(), checkNotNull(download),
                        checkNotNull(upload), checkNotNull(latency), checkNotNull(jitter)))
                } catch (_: java.io.IOException) {
                    model.notify("无法保存测速历史。")
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                stage = "测速已取消"
                throw error
            } catch (error: Exception) {
                stage = NetworkMeasurements.failure(error)
                io.xenobox.android.data.DiagnosticLog.warn("网络测速", stage)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun SpeedGauge(speed: Long) {
    val colors = MaterialTheme.colorScheme
    val fraction by animateFloatAsState((kotlin.math.ln(1.0 + speed * 8.0 / 1_000_000) /
        kotlin.math.ln(1001.0)).coerceIn(0.0, 1.0).toFloat(), label = "测速仪表")
    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(148.dp)) {
            val inset = 8.dp.toPx()
            val arc = Size(size.width - inset * 2, size.height - inset * 2)
            val stroke = Stroke(9.dp.toPx(), cap = StrokeCap.Round)
            drawArc(colors.surfaceVariant, 150f, 240f, false, Offset(inset, inset), arc, style = stroke)
            drawArc(colors.primary, 150f, 240f * fraction, false, Offset(inset, inset), arc, style = stroke)
        }
        Text(if (speed == 0L) "—" else speedText(speed), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun SpeedChart(values: List<Long>) {
    val stroke = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(48.dp)) {
        val cap = (values.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
        val step = size.width / (values.size - 1).coerceAtLeast(1)
        for (index in 1 until values.size) {
            drawLine(stroke, Offset(step * (index - 1), size.height * (1f - values[index - 1] / cap)),
                Offset(step * index, size.height * (1f - values[index] / cap)), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
internal fun ToolResult(label: String, value: String, error: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        AnimatedContent(value, label = "检测结果", modifier = Modifier.weight(1.3f)) {
            Text(it, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val measurementDate = DateTimeFormatter.ofPattern("MM-dd HH:mm")

private fun measurementTime(millis: Long) = measurementDate.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))

private fun speedText(rate: Long) = "%,.1f Mbps".format(rate * 8.0 / 1_000_000.0)

@Composable
internal fun NetworkProbeSettings(model: XenoViewModel, address: String, opacity: Float) {
    val scope = rememberCoroutineScope()
    var value by remember(address) { mutableStateOf(address) }
    val host = value.trim()
    val valid = host.isEmpty() || host.matches(Regex("""(?:[A-Za-z0-9.-]+|\[[0-9a-fA-F:]+\]):\d{1,5}""")) &&
        (host.substringAfterLast(':').toIntOrNull() ?: 0) in 1..65535
    Panel(opacity) {
        OutlinedTextField(value, { value = it.take(255) }, Modifier.fillMaxWidth(),
            label = { Text("STUN 服务器") }, placeholder = { Text("域名:端口") }, singleLine = true, isError = !valid)
        Supporting("留空会跳过 NAT 检测。只填你信任的服务器。")
        ContinuousButton(enabled = valid, onClick = {
            scope.launch {
                model.v2Preferences.setStunAddress(host)
                model.notify("已保存 STUN 设置")
            }
        }) { Text("保存") }
    }
}
