package io.xenobox.android.ui

import android.os.Build
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import io.xenobox.android.data.ApplicationRepository
import io.nekohasekai.sagernet.database.SagerDatabase
import io.xenobox.android.data.BackupEncryption
import io.xenobox.android.data.LocalBackupRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
internal fun BackupPage(model: XenoViewModel, opacity: Float) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val applications = remember(context.applicationContext) { ApplicationRepository(context.applicationContext) }
    val status by model.network.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf(BackupSelection(visuals = true)) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    var confirmExport by remember { mutableStateOf(false) }
    var selectedExport by remember { mutableStateOf<BackupSelection?>(null) }
    val supportsEncryption = Build.VERSION.SDK_INT >= 26
    var encryptedExport by remember { mutableStateOf(supportsEncryption) }
    var encryptionRequest by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf<CharArray?>(null) }
    var encryptedInput by remember { mutableStateOf<ByteArray?>(null) }

    fun run(success: String?, failure: String = "备份操作失败，请检查文件格式与可用空间。", work: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                work()
                success?.let(model::notify)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                model.notify(failure)
            } finally {
                busy = false
            }
        }
    }

    fun parseBackup(bytes: ByteArray): JSONObject =
        JSONObject(bytes.decodeToString()).also { LocalBackupRepository.sections(it) }

    fun readFile(file: Uri): ByteArray = requireNotNull(resolver.openInputStream(file)).use { stream ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var size = 0
        while (true) {
            val count = stream.read(buffer)
            if (count == -1) break
            size += count
            require(size <= LocalBackupRepository.MaxFile + BackupEncryption.Overhead)
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { file ->
        val selected = selectedExport
        val password = exportPassword
        selectedExport = null
        exportPassword = null
        if (file == null || selected == null) {
            password?.fill('\u0000')
        } else run("已导出备份。") {
            try {
                withContext(Dispatchers.IO) {
                    val document = LocalBackupRepository.exportDocument(selected)
                    if (selected.configurations) document.put("xenoProfiles", model.v2Preferences.exportProfilePreferences())
                    if (selected.visuals) {
                        document.put("xenoVisuals", JSONObject()
                            .put("appearance", model.appearance.exportSettings())
                            .put("blurAndNavigation", model.v2Preferences.exportVisualSettings())
                            .put("categories", applications.exportCategories()))
                    }
                    val backup = document.toString(2).encodeToByteArray()
                    try {
                        require(backup.size <= LocalBackupRepository.MaxFile)
                        val output = if (password == null) backup else BackupEncryption.encrypt(backup, password)
                        requireNotNull(resolver.openOutputStream(file, "wt")).use { it.write(output) }
                    } finally {
                        backup.fill(0)
                    }
                }
            } finally {
                password?.fill('\u0000')
            }
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) run(null) {
            val bytes = withContext(Dispatchers.IO) { readFile(file) }
            if (BackupEncryption.recognizes(bytes)) {
                if (supportsEncryption) encryptedInput = bytes else model.notify("此版本的 Android 无法打开加密备份。")
            } else {
                pending = withContext(Dispatchers.IO) { parseBackup(bytes) }
            }
        }
    }

    Panel(opacity) {
        Text("本地备份", style = MaterialTheme.typography.titleMedium)
        Supporting("支持原版 NekoBox 的 JSON 备份格式。文件可能含有私人订阅和凭据。")
        SettingSwitch("配置与分组", null, options.configurations, enabled = !busy) { options = options.copy(configurations = it) }
        SettingSwitch("路由规则", null, options.rules, enabled = !busy) { options = options.copy(rules = it) }
        SettingSwitch("原版网络设置", null, options.settings, enabled = !busy) { options = options.copy(settings = it) }
        SettingSwitch("外观与应用分类", "包括主题、模糊和导航偏好。", options.visuals, enabled = !busy) { options = options.copy(visuals = it) }
        SettingSwitch("密码加密", "敏感数据可使用 AES-GCM 加密备份。", encryptedExport, supportsEncryption && !busy) { encryptedExport = it }
        Row {
            TextButton(shape = ContinuousCorners(18.dp), onClick = { if (encryptedExport) encryptionRequest = true else confirmExport = true }, enabled = options.any && !busy) { Text("导出文件") }
            TextButton(shape = ContinuousCorners(18.dp), onClick = { load.launch(arrayOf("*/*")) }, enabled = !busy && !status.state.canStop) {
                Text("导入文件")
            }
        }
        if (status.state.canStop) Supporting("断开网络服务后可恢复备份。")
        if (busy) Supporting("正在处理备份…")
        Supporting("备份范围为所选数据。壁纸图片和会话 API 密钥留在本机。")
    }

    if (encryptionRequest) BackupPasswordDialog("设置备份密码", creating = true, dismiss = { encryptionRequest = false }) { password ->
        encryptionRequest = false
        selectedExport = options
        exportPassword = password
        save.launch("XenoBox-backup.xeno")
    }
    if (!busy) encryptedInput?.let { encrypted ->
        BackupPasswordDialog("输入备份密码", creating = false, dismiss = { encryptedInput = null }) { password ->
            run(null, "无法解密。请核对备份密码及文件完整性。") {
                try {
                    pending = withContext(Dispatchers.IO) {
                        val payload = BackupEncryption.decrypt(encrypted, password)
                        try { parseBackup(payload) } finally { payload.fill(0) }
                    }
                    encryptedInput = null
                } finally {
                    password.fill('\u0000')
                }
            }
        }
    }
    if (confirmExport) Confirm("导出本地备份", "请将文件保存到可信的位置。备份可能包含私人凭据。",
        { confirmExport = false }) {
        selectedExport = options
        save.launch("XenoBox-backup.json")
    }
    pending?.let { json ->
        val available = LocalBackupRepository.sections(json)
        val selected = BackupSelection(options.configurations && available.configurations,
            options.rules && available.rules, options.settings && available.settings, options.visuals && available.visuals)
        val names = listOfNotNull("配置与分组".takeIf { selected.configurations }, "路由规则".takeIf { selected.rules },
            "网络设置".takeIf { selected.settings }, "外观与应用分类".takeIf { selected.visuals })
        if (!selected.any) {
            Confirm("备份中没有所选数据", "请返回后调整选择。", { pending = null }) {}
        } else {
            val date = json.optLong("createdAt").takeIf { it > 0 }?.let { millis ->
                java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString()
            } ?: "旧格式未记录"
            Confirm("确认恢复备份", "版本 ${json.getInt("version")} · 创建时间 $date。将替换本机的${names.joinToString("、")}。",
                { pending = null }) {
                run("已恢复备份。") {
                    check(!model.network.status.value.state.canStop)
                    withContext(Dispatchers.IO) {
                        val visuals = json.optJSONObject("xenoVisuals").takeIf { selected.visuals }
                        val visualAppearance = visuals?.getJSONObject("appearance")
                        val visualOptions = visuals?.getJSONObject("blurAndNavigation")
                        val categories = visuals?.getJSONObject("categories")?.let(applications::validateCategories)
                        LocalBackupRepository.restore(json, selected)
                        if (selected.configurations) {
                            val ids = SagerDatabase.proxyDao.getAll().mapTo(HashSet()) { it.id }
                            model.v2Preferences.restoreProfilePreferences(json.optJSONObject("xenoProfiles"), ids)
                        }
                        if (visualAppearance != null && visualOptions != null && categories != null) {
                            applications.restoreCategories(categories)
                            model.v2Preferences.restoreVisualSettings(visualOptions)
                            model.appearance.restoreSettings(visualAppearance)
                        }
                    }
                    model.reloadAfterRestore()
                }
            }
        }
    }
}

@Composable
private fun BackupPasswordDialog(title: String, creating: Boolean, dismiss: () -> Unit, accept: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(password, { password = it.take(128) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), label = { Text("备份密码") })
                if (creating) {
                    OutlinedTextField(confirmation, { confirmation = it.take(128) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), label = { Text("再次输入密码") })
                    Supporting("至少 10 个字符。恢复时需要此密码。")
                }
            }
        },
        confirmButton = {
            val valid = if (creating) password.length >= 10 && password == confirmation else password.isNotEmpty()
            TextButton(enabled = valid, onClick = { accept(password.toCharArray()) }) { Text("继续") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}
