package io.xenobox.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.RuleAsset
import io.xenobox.android.data.RuleAssetsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun RuleAssetsPage(model: XenoViewModel, opacity: Float, back: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { RuleAssetsRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var updating by remember { mutableStateOf<RuleAsset?>(null) }
    var deletion by remember { mutableStateOf<RuleAsset?>(null) }
    val assets by produceState(emptyList<RuleAsset>(), revision) {
        value = withContext(Dispatchers.IO) { repository.list() }
    }

    fun perform(work: suspend () -> String) {
        busy = true
        scope.launch {
            try {
                model.notify(withContext(Dispatchers.IO) { work() })
                revision++
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                model.notify("资产操作失败。请检查文件、网络和可用空间。")
            } finally {
                busy = false
            }
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform {
            repository.import(uri)
            "已导入资产。"
        }
    }
    ActionRow("规则资产", "返回路由规则", opacity, action = back)
    Panel(opacity) {
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open.launch(arrayOf("*/*")) }, enabled = !busy) { Text("导入 .db 文件") }
        Supporting("同名文件会被替换。请仅选择信任来源提供的规则资产。")
        if (busy) Supporting("正在处理资产…")
    }
    assets.forEach { asset ->
        Panel(opacity) {
            Text(asset.name)
            Supporting(if (asset.installed) asset.version ?: "已安装 · 版本未知" else "未安装")
            if (asset.builtIn) {
                TextButton(shape = ContinuousCorners(18.dp), onClick = { updating = asset }, enabled = !busy) { Text("检查更新") }
            } else TextButton(shape = ContinuousCorners(18.dp), onClick = { deletion = asset }, enabled = !busy) { Text("删除") }
        }
    }
    updating?.let { asset -> Confirm("更新规则资产", "将连接 GitHub 获取当前设置的规则提供方发布的文件。",
        { updating = null }) {
        perform { if (repository.update(asset.name)) "资产已更新。" else "已使用最新版本。" }
    } }
    deletion?.let { asset -> Confirm("删除规则资产", "删除 ${asset.name}？", { deletion = null }) {
        perform { repository.remove(asset.name); "资产已删除。" }
    } }
}
