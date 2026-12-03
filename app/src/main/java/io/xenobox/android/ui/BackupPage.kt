package io.xenobox.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.BackupSelection
import io.xenobox.android.data.LocalBackupRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun BackupPage(model: XenoViewModel, opacity: Float) {
    val resolver = LocalContext.current.contentResolver
    val status by model.network.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf(BackupSelection()) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    var confirmExport by remember { mutableStateOf(false) }
    var selectedExport by remember { mutableStateOf<BackupSelection?>(null) }

    fun run(success: String?, work: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                work()
                success?.let(model::notify)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                model.notify("备份操作失败，请检查文件格式与可用空间。")
            } finally {
                busy = false
            }
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { file ->
        val selected = selectedExport
        selectedExport = null
        if (file != null && selected != null) run("已导出备份。") {
            withContext(Dispatchers.IO) {
                val backup = LocalBackupRepository.export(selected)
                requireNotNull(resolver.openOutputStream(file, "wt")).bufferedWriter().use { it.write(backup) }
            }
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) run(null) {
            pending = withContext(Dispatchers.IO) {
                val bytes = requireNotNull(resolver.openInputStream(file)).use { stream ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var size = 0
                    while (true) {
                        val count = stream.read(buffer)
                        if (count == -1) break
                        size += count
                        require(size <= LocalBackupRepository.MaxFile)
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                JSONObject(bytes.decodeToString()).also { LocalBackupRepository.sections(it) }
            }
        }
    }

    Panel(opacity) {
        Text("本地备份", style = MaterialTheme.typography.titleMedium)
        Supporting("支持原版 NekoBox 的 JSON 备份格式。文件可能含有私人订阅和凭据。")
        SettingSwitch("配置与分组", null, options.configurations, enabled = !busy) { options = options.copy(configurations = it) }
        SettingSwitch("路由规则", null, options.rules, enabled = !busy) { options = options.copy(rules = it) }
        SettingSwitch("原版网络设置", null, options.settings, enabled = !busy) { options = options.copy(settings = it) }
        Row {
            TextButton(shape = ContinuousCorners(18.dp), onClick = { confirmExport = true }, enabled = options.any && !busy) { Text("导出文件") }
            TextButton(shape = ContinuousCorners(18.dp), onClick = { load.launch(arrayOf("*/*")) }, enabled = options.any && !busy && !status.state.canStop) {
                Text("导入文件")
            }
        }
        if (status.state.canStop) Supporting("断开网络服务后可恢复备份。")
        if (busy) Supporting("正在处理备份…")
        Supporting("备份范围仅包括上面选择的数据。恢复配置会重置所恢复节点的自定义名称。")
    }

    if (confirmExport) Confirm("导出本地备份", "请将文件保存到可信的位置。备份可能包含私人凭据。",
        { confirmExport = false }) {
        selectedExport = options
        save.launch("XenoBox-backup.json")
    }
    pending?.let { json ->
        val available = LocalBackupRepository.sections(json)
        val selected = BackupSelection(options.configurations && available.configurations,
            options.rules && available.rules, options.settings && available.settings)
        val names = listOfNotNull("配置与分组".takeIf { selected.configurations }, "路由规则".takeIf { selected.rules },
            "网络设置".takeIf { selected.settings })
        if (!selected.any) {
            Confirm("备份中没有所选数据", "请返回后调整选择。", { pending = null }) {}
        } else Confirm("确认恢复备份", "将替换本机的${names.joinToString("、")}。请确认文件来源可信。",
            { pending = null }) {
            run("已恢复备份。") {
                check(!model.network.status.value.state.canStop)
                withContext(Dispatchers.IO) {
                    LocalBackupRepository.restore(json, selected)
                    if (selected.configurations) model.v2Preferences.clearAliases()
                }
                model.reloadAfterRestore()
            }
        }
    }
}
