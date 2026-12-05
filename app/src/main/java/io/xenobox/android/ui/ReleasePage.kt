package io.xenobox.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import io.nekohasekai.sagernet.BuildConfig
import io.xenobox.android.data.GitHubRelease
import io.xenobox.android.data.GitHubReleaseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ReleasePage(open: (String) -> Unit, opacity: Float) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var release by remember { mutableStateOf<GitHubRelease?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun run(action: suspend () -> Unit) {
        busy = true
        feedback = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IOException) {
                val message = failure.message.orEmpty()
                feedback = if (Regex("GitHub HTTP \\d{3}").matches(message)) message else "网络或文件读取失败。"
            } catch (_: Exception) {
                feedback = "无法读取发布或校验文件。"
            } finally {
                busy = false
            }
        }
    }

    val verify = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = release
        if (uri != null && target != null) run { feedback = GitHubReleaseRepository.verify(context, uri, target) }
    }
    Panel(opacity) {
        ToolResult("当前版本", BuildConfig.VERSION_NAME)
        TextButton(enabled = !busy, onClick = {
            run {
                release = GitHubReleaseRepository.latest()
                if (release == null) feedback = "GitHub 暂无可用的 APK 发布。"
            }
        }) { Text(if (busy) "处理中…" else "检查 GitHub 更新") }
        feedback?.let { Supporting(it) }
    }
    release?.let { item ->
        Panel(opacity) {
            ToolResult("最新发布", item.tag + if (item.preview) " · 预发布" else "")
            val date = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()).format(item.date)
            ToolResult("发布日期", date)
            when (GitHubReleaseRepository.isNewer(item.tag, BuildConfig.VERSION_NAME)) {
                true -> Supporting("有更新可用。")
                false -> Supporting("当前版本已达到最新发布版本。")
                null -> Supporting("无法比较版本号。")
            }
            TextButton(onClick = { open(item.url) }, enabled = !busy) { Text("打开 APK 下载页面") }
            TextButton(onClick = { verify.launch(arrayOf("*/*")) }, enabled = !busy && item.apks.any { it.sha256 != null }) {
                Text("校验已下载 APK")
            }
            if (item.apks.none { it.sha256 != null }) Supporting("该发布未提供 SHA-256 校验值。")
            if (item.notes.isNotBlank()) {
                Text("更新日志", style = MaterialTheme.typography.titleMedium)
                Text(item.notes, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
