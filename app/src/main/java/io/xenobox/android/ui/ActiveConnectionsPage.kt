package io.xenobox.android.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.xenobox.android.data.ActiveConnection
import io.xenobox.android.data.ActiveConnectionsRepository
import io.xenobox.android.data.ConnectionSnapshot
import io.xenobox.android.data.ConnectionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ActiveConnectionsPage(status: ConnectionStatus, opacity: Float) {
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<ConnectionSnapshot?>(null) }
    var error by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<ActiveConnection?>(null) }
    var closeAll by remember { mutableStateOf(false) }

    fun refresh(close: Boolean = false, target: ActiveConnection? = null) {
        loading = true
        error = false
        scope.launch {
            try {
                snapshot = withContext(Dispatchers.IO) {
                    if (close) ActiveConnectionsRepository.close(target?.id)
                    ActiveConnectionsRepository.read()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snapshot = null
                error = true
            } finally {
                loading = false
            }
        }
    }

    val connected = status.state.connected
    Panel(opacity) {
        Supporting("从本机 Clash API 获取当前核心的连接。请先在高级配置开启 Clash API 并重新连接。")
        when {
            !connected -> Supporting("网络服务未连接。")
            loading -> Supporting("正在读取本机连接…")
            error -> Supporting("本机接口不可用。请检查 Clash API 设置并重新连接。")
            snapshot != null -> Supporting("活动连接数 · ${snapshot?.count}")
        }
        Row {
            TextButton(shape = ContinuousCorners(18.dp), onClick = { refresh() }, enabled = connected && !loading) { Text("读取连接") }
            if (connected && (snapshot?.count ?: 0) > 0) {
                TextButton(shape = ContinuousCorners(18.dp), onClick = { closeAll = true }, enabled = !loading) { Text("断开全部") }
            }
        }
    }
    if (connected) snapshot?.let { results ->
        results.entries.forEach { item ->
            Panel(opacity) {
                Text(item.destination)
                Supporting("${item.network.ifBlank { "连接" }} · ↓ ${formatBytes(item.downloaded)} · ↑ ${formatBytes(item.uploaded)}")
                TextButton(shape = ContinuousCorners(18.dp), onClick = { selected = item }, enabled = !loading) { Text("断开连接") }
            }
        }
        if (results.count > results.entries.size) Supporting("显示最近一次快照的前 ${results.entries.size} 个连接。")
    }

    selected?.let { entry -> Confirm("断开连接", "断开与「${entry.destination}」的连接？", { selected = null }) {
        refresh(close = true, target = entry)
    } }
    if (closeAll) Confirm("断开全部连接", "将关闭当前核心跟踪的全部连接。", { closeAll = false }) {
        refresh(close = true)
    }
}
