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
import androidx.compose.ui.unit.dp
import io.xenobox.android.Latency
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.DeviceNetwork
import io.xenobox.android.data.NetworkMeasurements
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

private data class CheckResult(val name: String, val info: String, val okay: Boolean?)

@Composable
internal fun NetworkDiagnosticsPage(model: XenoViewModel, device: DeviceNetwork, latency: Latency,
    stunAddress: String, advanced: () -> Unit, opacity: Float) {
    val scope = rememberCoroutineScope()
    var task by remember { mutableStateOf<Job?>(null) }
    var results by remember { mutableStateOf<List<CheckResult>>(emptyList()) }
    var consent by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    val checks: List<Pair<String, suspend () -> String?>> = listOf(
        "网络连接" to { check(device.online); device.label },
        "DNS 解析" to NetworkMeasurements::dns,
        "TCP 连接" to NetworkMeasurements::tcp,
        "HTTPS 请求" to NetworkMeasurements::https,
        "NAT 检测" to { if (stunAddress.isBlank()) null else NetworkMeasurements.nat(stunAddress) },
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
        checks.forEachIndexed { index, (name, _) ->
            val item = results.getOrNull(index)
            if (index > 0) HorizontalDivider()
            ToolResult(name, item?.info ?: "待检查", item?.okay == false)
        }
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
    if (consent) Confirm("开始网络诊断", "Cloudflare 与配置的 STUN 服务会看到连接的出口地址。", { consent = false }) {
        active = true
        results = emptyList()
        task = scope.launch {
            try {
                for ((index, check) in checks.withIndex()) {
                    val (name, operation) = check
                    val item = try {
                        if (index > 0 && !device.online) CheckResult(name, "离线，未检查", null)
                        else withTimeout(15_000) { operation() }.let {
                            CheckResult(name, it ?: "未设置 STUN 服务器", if (it == null) null else true)
                        }
                    } catch (_: TimeoutCancellationException) {
                        CheckResult(name, "请求超时", false)
                    } catch (error: Exception) {
                        CheckResult(name, if (index == 0) "设备离线" else NetworkMeasurements.failure(error), false)
                    }
                    results = results + item
                    if (item.okay == false) io.xenobox.android.data.DiagnosticLog.warn("网络诊断", "${item.name}：${item.info}")
                }
            } finally {
                active = false
            }
        }
    }
}

@Composable
internal fun SpeedTestPage(opacity: Float) {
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
    val reading by readings.collectAsState()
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
