package io.xenobox.android.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.ConfigurationCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ConfigurationCheckPage(model: XenoViewModel, opacity: Float) {
    val selected by model.selected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ConfigurationCheck?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun check(action: suspend () -> ConfigurationCheck) {
        busy = true
        result = null
        scope.launch {
            try {
                result = withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                result = ConfigurationCheck("无法判断", "无法读取配置。")
            } finally {
                busy = false
            }
        }
    }

    Panel(opacity) {
        OutlinedTextField(
            text, { text = it.take(512_000); result = null }, Modifier.fillMaxWidth(),
            label = { Text("节点链接或配置文本") }, minLines = 3, maxLines = 8, enabled = !busy,
        )
        FlowRow {
            TextButton(enabled = text.isNotBlank() && !busy, onClick = {
                val input = text
                check { model.checkConfigurationText(input) }
            }) { Text("检查文本") }
            TextButton(enabled = selected > 0 && !busy, onClick = {
                val id = selected
                check { model.checkSavedConfiguration(id) }
            }) { Text("检查当前节点") }
        }
        Supporting("使用现有导入器与 sing-box 配置解析器。本地检查不会连接订阅或启动网络服务。")
        if (busy) Supporting("正在检查…")
    }
    result?.let {
        Panel(opacity) {
            Text(it.status, style = MaterialTheme.typography.titleMedium)
            Supporting(it.message)
        }
    }
}
