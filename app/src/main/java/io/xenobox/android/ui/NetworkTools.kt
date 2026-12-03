package io.xenobox.android.ui

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import io.xenobox.android.Latency
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.ConnectionStatus
import io.xenobox.android.data.DeviceNetwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import libcore.Libcore
import java.net.HttpURLConnection
import java.net.URL

@Composable
internal fun ManualPalette(color: Int?, change: (Int?) -> Unit, opacity: Float) {
    val colors = listOf("系统或壁纸" to null, "蓝色" to 0xff455e9a.toInt(),
        "青色" to 0xff006b60.toInt(), "紫色" to 0xff7253a0.toInt(), "琥珀色" to 0xff855217.toInt())
    Panel(opacity) {
        Text("主题配色", style = MaterialTheme.typography.titleMedium)
        InlineMenu(colors.map { (name, seed) -> (if (seed == color) "✓ $name" else name) to { change(seed) } })
    }
}

@Composable
internal fun NetworkDiagnosticsPage(model: XenoViewModel, device: DeviceNetwork, latency: Latency, opacity: Float) {
    val scope = rememberCoroutineScope()
    var stun by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    Panel(opacity) {
        Text("当前网络 · ${device.label}")
        Supporting(when (latency) {
            Latency.NotTested -> "尚未进行连接测试"
            Latency.Running -> "正在测试连接"
            is Latency.Measured -> "当前配置延迟 · ${latency.millis} ms"
            is Latency.Failed -> latency.title
        })
        Button(onClick = model::testConnection, enabled = latency != Latency.Running) { Text("连接测试") }
    }
    Panel(opacity) {
        Text("NAT 检测", style = MaterialTheme.typography.titleMedium)
        Supporting("手动输入可信的 STUN 服务器后，服务器会收到用于检测的出口地址。")
        Button(onClick = { stun = true }, enabled = !busy && device.online) {
            Text(if (busy) "检测中…" else "输入服务器")
        }
        result?.let { Text(it) }
    }
    if (stun) TextEntry("STUN 服务器（域名:端口）", "", { stun = false }) { server ->
        result = null
        busy = true
        scope.launch {
            try {
                result = withContext(Dispatchers.IO) {
                    val response = checkNotNull(Libcore.stunTest(server.trim()))
                    check(response.success)
                    response.text.orEmpty().ifBlank { "服务器未返回检测信息。" }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                result = "NAT 检测未完成，请检查服务器地址和网络。"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun SpeedTestPage(opacity: Float) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    Panel(opacity) {
        Text("网络测速", style = MaterialTheme.typography.titleMedium)
        Supporting("通过 Cloudflare 测量约 2 MB 下载和 256 KiB 上传的传输速率。结果受网络、VPN 分流和样本大小影响。")
        Button(onClick = { confirm = true }, enabled = !busy) { Text(if (busy) "正在测速…" else "开始测速") }
        result?.let { Text(it) }
    }
    if (confirm) Confirm("开始测速", "测速服务将看到设备的网络出口 IP 地址。测试可能消耗移动数据。",
        { confirm = false }) {
        busy = true
        result = null
        scope.launch {
            try {
                val rates = withContext(Dispatchers.IO) {
                    val down = cloudflareRate("https://speed.cloudflare.com/__down?bytes=2000000", 2_000_000)
                    val up = cloudflareRate("https://speed.cloudflare.com/__up", 262_144, upload = true)
                    down to up
                }
                result = "下载 ${formatRate(rates.first)}\n上传 ${formatRate(rates.second)}"
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                result = "测速未完成。请检查网络后重新测试。"
            } finally {
                busy = false
            }
        }
    }
}

private fun cloudflareRate(url: String, limit: Int, upload: Boolean = false): Long {
    val connection = URL(url).openConnection() as HttpURLConnection
    return try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 6_000
        connection.readTimeout = 6_000
        connection.useCaches = false
        val started = System.nanoTime()
        val bytes = if (upload) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(limit)
            connection.outputStream.use { output ->
                val chunk = ByteArray(8192)
                repeat(limit / chunk.size) { output.write(chunk) }
            }
            check(connection.responseCode in 200..299)
            limit
        } else {
            check(connection.responseCode in 200..299)
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0
                while (total < limit && System.nanoTime() - started < 12_000_000_000L) {
                    val read = input.read(buffer, 0, minOf(buffer.size, limit - total))
                    if (read < 0) break
                    total += read
                }
                check(total == limit)
                total
            }
        }
        bytes * 1_000_000_000L / (System.nanoTime() - started).coerceAtLeast(1L)
    } finally {
        connection.disconnect()
    }
}

@Composable
internal fun ServiceLogPage(status: ConnectionStatus, device: DeviceNetwork, events: List<String>, opacity: Float) {
    Panel(opacity) {
        Text("网络服务 · ${status.label}")
        Supporting("Android 网络 · ${device.label}")
        Supporting("仅显示本次进程的服务状态事件。")
    }
    if (events.isEmpty()) Panel(opacity) { Supporting("本次尚无服务状态事件。") }
    events.asReversed().forEach { event ->
        Panel(opacity) { Text(event) }
    }
}
