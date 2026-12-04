package io.xenobox.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.DiagnosticLog
import io.xenobox.android.data.LogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServiceLogPage(model: XenoViewModel, opacity: Float) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState()
    val pad = LocalPagePadding.current
    var entries by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var level by remember { mutableStateOf("全部") }
    var filter by remember { mutableStateOf("") }
    var autoScroll by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<LogEntry?>(null) }
    var stagedExport by remember { mutableStateOf("") }
    val visible = remember(entries, level, filter) {
        entries.filter { (level == "全部" || it.level == level) && (it.line().contains(filter, true) || it.details.contains(filter, true)) }
    }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                entries = withContext(Dispatchers.IO) { DiagnosticLog.snapshot(context) }
                delay(2_000)
            }
        }
    }
    LaunchedEffect(visible.lastOrNull(), autoScroll) {
        if (autoScroll && visible.isNotEmpty()) state.animateScrollToItem(visible.size)
    }
    fun copy(value: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("XenoBox 日志", value))
        model.notify("已复制脱敏日志")
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && stagedExport.isNotEmpty()) scope.launch {
            val snapshot = stagedExport
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(snapshot) }
                }.isSuccess
            }
            model.notify(if (saved) "已导出脱敏日志" else "无法保存日志")
        }
    }

    LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(
        start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 10.dp, bottom = pad.calculateBottomPadding() + 10.dp)) {
        item {
            Panel(opacity) {
                OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), label = { Text("搜索日志") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("全部", "DEBUG", "INFO", "WARN", "ERROR").forEach { option ->
                        FilterChip(selected = option == level, onClick = { level = option },
                            label = { Text(option) }, shape = ContinuousCorners(12.dp))
                    }
                }
                FlowRow {
                    TextButton(onClick = { autoScroll = !autoScroll }) { Text(if (autoScroll) "暂停滚动" else "自动滚动") }
                    TextButton(onClick = { copy(visible.joinToString("\n\n", transform = LogEntry::export)) },
                        enabled = visible.isNotEmpty()) { Text("复制结果") }
                    TextButton(onClick = { copy(entries.joinToString("\n\n", transform = LogEntry::export)) },
                        enabled = entries.isNotEmpty() && visible.size != entries.size) { Text("复制全部") }
                    TextButton(onClick = {
                        stagedExport = visible.joinToString("\n\n", transform = LogEntry::export)
                        export.launch("XenoBox-logs.txt")
                    }, enabled = visible.isNotEmpty()) { Text("导出") }
                    TextButton(onClick = { confirmClear = true }, enabled = entries.isNotEmpty()) { Text("清空") }
                }
                if (entries.isEmpty()) Supporting("暂无日志。启动服务后，这里会记录各阶段和失败详情。")
            }
        }
        items(visible) { entry ->
            Column(Modifier.fillMaxWidth().clickable { detail = entry }.padding(horizontal = 8.dp, vertical = 8.dp)) {
                Text("${entry.time}  ${entry.level}  ${entry.source}",
                    color = if (entry.level == "ERROR") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium)
                Text(entry.message, style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider()
        }
    }
    detail?.let { entry ->
        AlertDialog(onDismissRequest = { detail = null }, shape = ContinuousCorners(24.dp),
            title = { Text(entry.source) },
            text = {
                SelectionContainer {
                    Text(entry.export(), Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { copy(entry.export()); detail = null }) { Text("复制") } },
            dismissButton = { TextButton(onClick = { detail = null }) { Text("关闭") } })
    }
    if (confirmClear) Confirm("清空日志", "清空 XenoBox 核心及本次运行的诊断记录？", { confirmClear = false }) {
        scope.launch {
            val cleared = withContext(Dispatchers.IO) { runCatching { DiagnosticLog.clear(context) }.isSuccess }
            if (cleared) entries = emptyList()
            model.notify(if (cleared) "日志已清空" else "无法清空核心日志")
        }
    }
}
