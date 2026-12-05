package io.xenobox.android.ui

import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun rememberThermalStatus(active: Boolean): Int? {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var status by remember { mutableStateOf<Int?>(null) }
    if (Build.VERSION.SDK_INT >= 29 && active && power != null) {
        DisposableEffect(power) {
            val listener = PowerManager.OnThermalStatusChangedListener { status = it }
            status = power.currentThermalStatus
            power.addThermalStatusListener(context.mainExecutor, listener)
            onDispose { power.removeThermalStatusListener(listener) }
        }
    }
    return status
}

private data class ProcessSample(val cpuPercent: Double, val memoryBytes: Long)

@Composable
internal fun PowerPage(thermalStatus: Int?, blurReduced: Boolean, opacity: Float) {
    val scope = rememberCoroutineScope()
    var sample by remember { mutableStateOf<ProcessSample?>(null) }
    var busy by remember { mutableStateOf(false) }
    Panel(opacity) {
        Text("本应用资源", style = MaterialTheme.typography.titleMedium)
        ToolResult("系统热状态", thermalLabel(thermalStatus))
        ToolResult("非必要渲染", if (blurReduced) "系统过热 · 暂停模糊" else "后台暂停壁纸与模糊")
        ToolResult("界面进程 CPU", sample?.let { String.format(Locale.ROOT, "%.1f%%", it.cpuPercent) } ?: "未采样")
        ToolResult("界面进程内存 · PSS", sample?.let { formatBytes(it.memoryBytes) } ?: "未采样")
        Supporting("CPU 为一秒内该进程占用的单核比例，可超过 100%。网络服务在独立进程运行。")
        TextButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                try {
                    sample = withContext(Dispatchers.Default) {
                        val startTime = SystemClock.elapsedRealtime()
                        val startCpu = Process.getElapsedCpuTime()
                        delay(1_000)
                        val elapsed = (SystemClock.elapsedRealtime() - startTime).coerceAtLeast(1)
                        val percent = (Process.getElapsedCpuTime() - startCpu) * 100.0 / elapsed
                        ProcessSample(percent, Debug.getPss() * 1024)
                    }
                } finally {
                    busy = false
                }
            }
        }) { Text(if (busy) "正在采样" else "采样 CPU 与内存") }
    }
}

private fun thermalLabel(status: Int?) = when (status) {
    PowerManager.THERMAL_STATUS_NONE -> "正常"
    PowerManager.THERMAL_STATUS_LIGHT -> "轻度"
    PowerManager.THERMAL_STATUS_MODERATE -> "中度"
    PowerManager.THERMAL_STATUS_SEVERE -> "严重"
    PowerManager.THERMAL_STATUS_CRITICAL -> "危急"
    PowerManager.THERMAL_STATUS_EMERGENCY -> "紧急"
    PowerManager.THERMAL_STATUS_SHUTDOWN -> "关机级"
    else -> "系统未提供"
}
