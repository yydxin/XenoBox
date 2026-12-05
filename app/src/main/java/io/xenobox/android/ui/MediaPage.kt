package io.xenobox.android.ui

import android.app.DownloadManager
import android.os.Build
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.DiagnosticLog
import io.xenobox.android.data.MediaDownloads
import io.xenobox.android.data.MediaInspectionException
import io.xenobox.android.data.MediaSource
import io.xenobox.android.data.MediaTask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MediaPage(model: XenoViewModel, opacity: Float, settings: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val store = remember(context.applicationContext) { MediaDownloads(context.applicationContext) }
    val shared by model.sharedMedia.collectAsStateWithLifecycle()
    var link by remember { mutableStateOf(shared.orEmpty()) }
    var source by remember { mutableStateOf<MediaSource?>(null) }
    var filename by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var tasks by remember { mutableStateOf<List<MediaTask>>(emptyList()) }
    var leaving by remember { mutableStateOf<MediaTask?>(null) }
    var exporting by remember { mutableStateOf<Long?>(null) }
    var savingToLibrary by remember { mutableStateOf<Long?>(null) }
    val failed = remember { mutableSetOf<Long>() }
    val previous = remember { mutableMapOf<Long, Pair<Long, Long>>() }
    var rate by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }

    LaunchedEffect(shared) {
        if (shared != null) {
            val text = shared.orEmpty()
            link = Regex("""https://[^\s<>]+""", RegexOption.IGNORE_CASE).find(text)?.value ?: text
            source = null
            model.dismissSharedMedia()
        }
    }
    LaunchedEffect(owner, revision) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val snapshot = withContext(Dispatchers.IO) {
                    try {
                        store.rows()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                } ?: break
                val now = android.os.SystemClock.elapsedRealtime()
                rate = snapshot.associate { task ->
                    val old = previous.put(task.id, task.bytes to now)
                    val observed = if (old == null) 0L else
                        ((task.bytes - old.first).coerceAtLeast(0L) * 1000 / (now - old.second).coerceAtLeast(1L))
                    task.id to observed
                }
                previous.keys.retainAll(snapshot.mapTo(hashSetOf(), MediaTask::id))
                snapshot.filter { it.failed && failed.add(it.id) }.forEach {
                    DiagnosticLog.warn("媒体下载", "系统下载失败（状态 ${it.reason}）")
                }
                tasks = snapshot
                if (snapshot.none { !it.finished && !it.failed }) break
                delay(1_000)
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val id = exporting
        exporting = null
        if (uri != null && id != null) scope.launch {
            val success = withContext(Dispatchers.IO) { runCatching { store.export(id, uri) }.isSuccess }
            model.notify(if (success) "已导出媒体文件" else "导出失败")
        }
    }
    Panel(opacity) {
        OutlinedTextField(link, { link = it.take(4_096); source = null; error = null }, Modifier.fillMaxWidth(),
            label = { Text("HTTPS 媒体直链") }, maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ContinuousButton(onClick = {
                val target = link
                busy = true
                error = null
                scope.launch {
                    try {
                        val inspected = store.inspect(target)
                        if (target == link) {
                            source = inspected
                            filename = inspected.proposedName
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: MediaInspectionException) {
                        if (target == link) error = failure.message
                    } catch (_: Exception) {
                        if (target == link) error = "无法连接文件服务器或读取响应。"
                        DiagnosticLog.warn("媒体下载", "媒体链接解析失败")
                    } finally {
                        busy = false
                    }
                }
            }, enabled = link.isNotBlank() && !busy) { Text(if (busy) "正在解析…" else "解析") }
            TextButton(onClick = {
                link = context.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)
                    ?.coerceToText(context)?.toString()?.take(4096).orEmpty()
                source = null
                error = null
            }) { Text("粘贴") }
            TextButton(onClick = settings) { Text("下载设置") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Supporting("仅下载你有权保存的媒体。解析会连接原文件服务器。")
    }
    source?.let { media ->
        Panel(opacity) {
            Text("已解析媒体", style = MaterialTheme.typography.titleMedium)
            ToolResult("文件格式", media.mime)
            ToolResult("文件大小", media.bytes?.let(::formatBytes) ?: "服务器未提供")
            if (media.mime.startsWith("image/")) {
                val request = remember(media.url) { coil.request.ImageRequest.Builder(context)
                    .data(media.url).size(640, 360).build() }
                coil.compose.AsyncImage(model = request, contentDescription = "图片预览",
                    modifier = Modifier.fillMaxWidth().height(110.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            }
            OutlinedTextField(filename, { filename = it.take(100) }, Modifier.fillMaxWidth(),
                label = { Text("文件名称") }, singleLine = true)
            ContinuousButton(onClick = {
                scope.launch {
                    val added = withContext(Dispatchers.IO) { runCatching { store.queue(media, filename) }.isSuccess }
                    if (added) {
                        source = null
                        revision++
                        model.notify("已加入系统下载队列")
                    } else {
                        DiagnosticLog.warn("媒体下载", "无法创建系统下载任务")
                        model.notify("无法加入下载队列")
                    }
                }
            }, enabled = filename.isNotBlank()) { Text("加入下载") }
        }
    }
    listOf("下载中" to tasks.filter { !it.finished && !it.failed },
        "下载历史" to tasks.filter { it.finished }, "下载失败" to tasks.filter { it.failed }).forEach { (heading, list) ->
        Panel(opacity) {
            Text("$heading · ${list.size}", style = MaterialTheme.typography.titleMedium)
            if (list.isEmpty()) Supporting("暂无任务")
            list.forEach { task ->
                HorizontalDivider()
                Text(task.name, style = MaterialTheme.typography.bodyMedium)
                when {
                    task.finished -> FlowRow {
                        TextButton(onClick = { exporting = task.id; export.launch(task.name) }) { Text("另存文件") }
                        if (Build.VERSION.SDK_INT >= 29) TextButton(enabled = savingToLibrary == null, onClick = {
                            savingToLibrary = task.id
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { store.saveToMediaLibrary(task) }
                                    model.notify("已保存到 Android 媒体库")
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    model.notify("无法保存到媒体库")
                                } finally {
                                    savingToLibrary = null
                                }
                            }
                        }) { Text("保存到媒体库") }
                        TextButton(onClick = { leaving = task }, enabled = savingToLibrary != task.id) { Text("删除") }
                    }
                    task.failed -> {
                        Supporting("系统错误 ${task.reason}")
                        Row {
                            TextButton(onClick = {
                                scope.launch {
                                    val original = withContext(Dispatchers.IO) { runCatching { store.retryLink(task.id) }.getOrNull() }
                                    if (original == null) model.notify("请重新粘贴文件链接")
                                    else { link = original; source = null; model.notify("已填入原链接，请重新解析") }
                                }
                            }) { Text("重新解析") }
                            TextButton(onClick = { leaving = task }) { Text("移除") }
                        }
                    }
                    else -> {
                        val status = when (task.state) {
                            DownloadManager.STATUS_RUNNING -> formatRate(rate[task.id] ?: 0L)
                            DownloadManager.STATUS_PAUSED -> "等待网络或系统重试"
                            else -> "排队中"
                        }
                        Supporting("${formatBytes(task.bytes)} · $status")
                        if (task.total > 0) {
                            val progress by animateFloatAsState((task.bytes.toFloat() / task.total).coerceIn(0f, 1f), label = "下载进度")
                            LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                        } else LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton(onClick = { leaving = task }) { Text("取消") }
                    }
                }
            }
        }
    }
    leaving?.let { task ->
        Confirm(if (task.finished) "删除下载文件" else "移除下载任务",
            "${task.name} 将从 XenoBox 的下载记录中移除。", { leaving = null }) {
            scope.launch {
                val removed = withContext(Dispatchers.IO) { runCatching { store.cancel(task.id) }.isSuccess }
                if (removed) {
                    tasks = tasks.filter { it.id != task.id }
                    revision++
                } else model.notify("无法移除下载任务")
            }
        }
    }
}

@Composable
internal fun MediaSettingsPage(opacity: Float, allowNotifications: () -> Unit) {
    Panel(opacity) {
        Text("保存与通知", style = MaterialTheme.typography.titleMedium)
        Supporting("任务交给 Android 下载管理器。文件先保存到 XenoBox 的专属下载目录，可从下载历史另存。")
        TextButton(onClick = allowNotifications) { Text("管理通知权限") }
    }
}
