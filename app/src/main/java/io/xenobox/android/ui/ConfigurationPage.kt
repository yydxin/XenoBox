package io.xenobox.android.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.animation.expandIn
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.nekohasekai.sagernet.GroupOrder
import io.nekohasekai.sagernet.SagerNet
import io.xenobox.android.ConfigExport
import io.xenobox.android.ExportFormat
import io.xenobox.android.XenoViewModel
import io.xenobox.android.blocksSubscriptionDeletion
import io.xenobox.android.data.*
import io.xenobox.android.ui.form.FormSchemas
import io.xenobox.android.ui.form.SchemaFormDialog
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ConfigMenu { Add, More, Search, Manual, Order, Group, Share, Export, History }

@Composable
internal fun ConfigurationPage(
    model: XenoViewModel, status: ConnectionStatus, opacity: Float, scanQr: () -> Unit,
    importFile: () -> Unit, exportFile: (ConfigExport) -> Unit, topMenu: MutableState<ConfigMenu?>,
) {
    val groups by model.groups.collectAsStateWithLifecycle()
    val groupId by model.group.collectAsStateWithLifecycle()
    val selected by model.selected.collectAsStateWithLifecycle()
    val busy by model.configurationBusy.collectAsStateWithLifecycle()
    val imported by model.pendingImport.collectAsStateWithLifecycle()
    val exported by model.export.collectAsStateWithLifecycle()
    val removal by model.pendingRemoval.collectAsStateWithLifecycle()
    val subscriptionDeletion by model.pendingSubscriptionDeletion.collectAsStateWithLifecycle()
    val favorites by model.v2Preferences.favorites.collectAsStateWithLifecycle(emptySet())
    val history by model.v2Preferences.subscriptionHistory.collectAsStateWithLifecycle(emptyList())
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var top by topMenu
    var groupMenu by rememberSaveable(groupId) { mutableStateOf<ConfigMenu?>(null) }
    var query by rememberSaveable(groupId) { mutableStateOf("") }
    var nodeMenu by rememberSaveable(groupId) { mutableStateOf<Long?>(null) }
    // 菜单浮层的锚点（触发按钮右下角，相对组合根的坐标）与宿主范围
    var groupAnchor by remember { mutableStateOf(Offset.Zero) }
    var nodeAnchor by remember { mutableStateOf(Offset.Zero) }
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var manual by rememberSaveable { mutableStateOf<ManualProtocol?>(null) }
    var renameGroup by rememberSaveable { mutableStateOf(false) }
    var rename by remember { mutableStateOf<ConfigurationNode?>(null) }
    var deletion by remember { mutableStateOf<ConfigurationNode?>(null) }
    var clearTraffic by rememberSaveable { mutableStateOf(false) }
    var confirmUpdate by rememberSaveable { mutableStateOf(false) }
    var qr by remember { mutableStateOf<String?>(null) }
    val current = groups.firstOrNull { it.id == groupId }
    val nodes = remember(current, query, favoritesOnly, favorites) {
        current?.nodes.orEmpty().filter {
            it.id !in current?.subscriptionInfoIds.orEmpty() &&
                (!favoritesOnly || it.id in favorites) && (it.name.contains(query, true) || it.type.contains(query, true))
        }
    }
    val buttonEnabled = busy == null

    fun launchUpdate() {
        if (current?.quota == null) model.notify("当前分组未设置订阅。")
        else if (!status.state.connected) confirmUpdate = true
        else model.refreshSubscription(current.id, false)
    }

    val padding = LocalPagePadding.current
    val state = rememberLazyListState()
    LaunchedEffect(top) {
        if (top == ConfigMenu.Search && state.firstVisibleItemIndex > 0) state.animateScrollToItem(0)
    }
    LaunchedEffect(state.isScrollInProgress) {
        if (state.isScrollInProgress) {
            groupMenu = null
            nodeMenu = null
            if (top != null && top != ConfigMenu.Search) top = null
        }
    }
    // 顶部菜单（＋ / ⋮）的条目，渲染在页首右上角的小浮层里
    val topEntries: List<Pair<String, () -> Unit>>? = when (top) {
        ConfigMenu.Add -> listOf(
            "扫描二维码" to { top = null; scanQr() },
            "从剪切板导入" to { top = null; model.parseConfiguration(SagerNet.getClipboardText()) },
            "从文件中导入" to { top = null; importFile() },
            "手动输入 ›" to { top = ConfigMenu.Manual },
        )
        ConfigMenu.More -> listOf(
            "更新当前组订阅" to { top = null; launchUpdate() },
            "清空流量统计数据" to { top = null; clearTraffic = true },
            "删除重复的服务器" to { top = null; current?.let { model.prepareRemoval(it.id, Removal.Duplicate) }; Unit },
            "TCPing" to { top = null; current?.let { model.testGroup(it.id, false) }; Unit },
            "URL Test" to { top = null; current?.let { model.testGroup(it.id, true) }; Unit },
            "清理测试结果" to { top = null; current?.let { model.clearGroupTests(it.id) }; Unit },
            "清理不可用配置" to { top = null; current?.let { model.prepareRemoval(it.id, Removal.Failed) }; Unit },
            (if (favoritesOnly) "显示所有配置" else "只显示收藏") to {
                favoritesOnly = !favoritesOnly
                top = null
            },
            "排序 ›" to { top = ConfigMenu.Order },
        )
        ConfigMenu.Order -> listOf(
            "原始顺序" to GroupOrder.ORIGIN, "按名称" to GroupOrder.BY_NAME, "按延迟" to GroupOrder.BY_DELAY
        ).map { (name, order) ->
            (if (current?.order == order) "✓ $name" else name) to {
                current?.let { model.orderGroup(it.id, order) }; top = null
            }
        }
        ConfigMenu.Manual -> ManualProtocol.entries.map { protocol ->
            protocol.title to { manual = protocol; top = null }
        }
        else -> null
    }
    // 分组菜单（订阅卡片 ⋮）的条目，锚定在按钮下方的小浮层里
    val groupEntries: List<Pair<String, () -> Unit>>? = when (groupMenu) {
        ConfigMenu.Group -> buildList {
            if (current?.quota != null) {
                add("分享订阅 ›" to { groupMenu = ConfigMenu.Share })
                add("更新记录" to { groupMenu = ConfigMenu.History })
            }
            add("导出 ›" to { groupMenu = ConfigMenu.Export })
            add("清空" to {
                groupMenu = null
                current?.let { model.prepareRemoval(it.id, Removal.Clear) }
            })
            if (current?.quota != null && !current.defaultGroup) add("删除订阅" to {
                groupMenu = null
                current?.let { model.prepareSubscriptionDeletion(it.id) }
            })
        }
        ConfigMenu.Share, ConfigMenu.Export -> {
            val share = groupMenu == ConfigMenu.Share
            listOf(
                "‹ 返回" to { groupMenu = ConfigMenu.Group },
                "导出到剪切板" to { groupMenu = null; current?.let { model.prepareExport(it.id, share, ExportFormat.Clipboard) } },
                (if (share) "二维码" else "导出到文件") to {
                    groupMenu = null
                    current?.let { model.prepareExport(it.id, share, if (share) ExportFormat.QR else ExportFormat.File) }
                },
            )
        }
        else -> null
    }
    val nodeMenuNode = nodes.firstOrNull { it.id == nodeMenu }
    val nodeEntries: List<Pair<String, () -> Unit>>? = nodeMenuNode?.let { node ->
        listOf(
            (if (node.id in favorites) "取消收藏" else "收藏") to { model.toggleFavorite(node.id); nodeMenu = null },
            "自定义名称" to { rename = node; nodeMenu = null },
            "删除" to { deletion = node; nodeMenu = null },
        )
    }
    val density = LocalDensity.current
    fun menuOffset(anchorBottomRight: Offset, panelWidth: Dp, panelHeight: Dp): IntOffset {
        val local = anchorBottomRight - hostOrigin
        val widthPx = with(density) { panelWidth.roundToPx() }
        val heightPx = with(density) { panelHeight.roundToPx() }
        val gap = with(density) { 4.dp.roundToPx() }
        val margin = with(density) { 8.dp.roundToPx() }
        val x = (local.x - widthPx).coerceIn(margin.toFloat(),
            (hostSize.width - widthPx - margin).toFloat().coerceAtLeast(margin.toFloat()))
        val y = (local.y + gap).coerceAtMost(
            (hostSize.height - heightPx - margin).toFloat().coerceAtLeast(0f))
        return IntOffset(x.roundToInt(), y.roundToInt())
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        hostOrigin = it.positionInRoot()
        hostSize = it.size
    }) {
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(start = 16.dp, end = 16.dp,
        top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (top == ConfigMenu.Search) item(key = "topmenu") {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("搜索当前分组") })
        }
        item(key = "groups") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it.id }) { item ->
                    val colors = MaterialTheme.colorScheme
                    val active = item.id == current?.id
                    val chipShape = ContinuousCorners(18.dp)
                    val chipLabel: @Composable (Color) -> Unit = { textColor ->
                        Box(Modifier.widthIn(max = 150.dp).heightIn(min = 48.dp).padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center) {
                            androidx.compose.animation.Crossfade(item.name, label = "分组名称") {
                                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, color = textColor)
                            }
                        }
                    }
                    if (LocalUiStyle.current.isGlass) {
                        io.github.neoruaa.glasmio.glass.GlassSurface(
                            Modifier.animateItem(), shape = chipShape,
                            onClick = { model.selectGroup(item.id) },
                            contentAlignment = Alignment.TopStart,
                        ) {
                            if (active) Box(Modifier.matchParentSize()
                                .background(colors.primary.copy(alpha = .88f), chipShape))
                            chipLabel(if (active) colors.onPrimary else colors.onSurface)
                        }
                    } else if (active) {
                        Surface(onClick = { model.selectGroup(item.id) }, modifier = Modifier.animateItem(),
                            shape = chipShape, color = colors.primary, contentColor = colors.onPrimary) {
                            chipLabel(colors.onPrimary)
                        }
                    } else {
                        Surface(onClick = { model.selectGroup(item.id) },
                            modifier = Modifier.animateItem().clip(chipShape)
                                .frostedSurface(LocalBackdrop.current, LocalCardBlurTarget.current,
                                    colors.background, colors.surface, opacity),
                            shape = chipShape, color = Color.Transparent, contentColor = colors.onSurface) {
                            chipLabel(colors.onSurface)
                        }
                    }
                }
            }
        }
        busy?.let { label ->
            item(key = "busy") {
                Panel(opacity) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        if (label.startsWith("TCPing") || label.startsWith("URL Test")) {
                            TextButton(shape = ContinuousCorners(18.dp), onClick = model::cancelConfigurationTask) { Text("取消") }
                        }
                    }
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        if (current != null) {
            item(key = "subscription-${current.id}") {
                Panel(opacity, Modifier.animateItem()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (current.quota == null) "≡" else "☁", color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(current.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Supporting("${current.nodes.count { it.id !in current.subscriptionInfoIds }} 个配置")
                        }
                        IconButton(shape = ContinuousCorners(18.dp), onClick = { renameGroup = true }, enabled = buttonEnabled) { Icon(Icons.Default.Edit, "重命名分组") }
                        if (current.quota != null) {
                            IconButton(shape = ContinuousCorners(18.dp), onClick = ::launchUpdate, enabled = buttonEnabled) { Icon(Icons.Default.Refresh, "刷新订阅") }
                        }
                        IconButton(shape = ContinuousCorners(18.dp),
                            modifier = Modifier.onGloballyPositioned {
                                groupAnchor = it.positionInRoot() +
                                    Offset(it.size.width.toFloat(), it.size.height.toFloat())
                            },
                            onClick = { groupMenu = if (groupMenu == null) ConfigMenu.Group else null }) {
                            Icon(Icons.Default.MoreVert, "分组更多菜单")
                        }
                    }
                    current.quota?.let { QuotaRow(it) }
                }
            }
            item(key = "nodes") {
                Text(if (favoritesOnly) "收藏（${nodes.size}）" else "配置列表（${nodes.size}）", style = MaterialTheme.typography.titleMedium)
                if (nodes.isEmpty()) Supporting(if (query.isBlank()) "当前分组暂无配置" else "没有匹配的配置")
            }
            items(nodes, key = { it.id }) { node ->
                Panel(opacity, Modifier.animateItem()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).heightIn(min = 48.dp).selectable(node.id == selected,
                            enabled = !status.state.started || status.state.connected, role = Role.RadioButton, onClick = { model.selectProfile(node.id) }),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(node.id == selected, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                androidx.compose.animation.Crossfade(node.name, label = "节点名称") { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                                Supporting(listOfNotNull(node.type, when {
                                    node.delay != null -> "${node.delay} ms"
                                    node.status > 1 -> "测试失败"
                                    node.id == selected -> "当前选中"
                                    else -> null
                                }).joinToString(" · "))
                            }
                        }
                        if (node.id in favorites) Icon(Icons.Default.Star, "已收藏", tint = MaterialTheme.colorScheme.primary)
                        IconButton(shape = ContinuousCorners(18.dp),
                            modifier = Modifier.onGloballyPositioned {
                                if (nodeMenu == node.id) nodeAnchor = it.positionInRoot() +
                                    Offset(it.size.width.toFloat(), it.size.height.toFloat())
                            },
                            onClick = { nodeMenu = if (nodeMenu == node.id) null else node.id }) {
                            Icon(Icons.Default.MoreVert, "配置选项")
                        }
                    }
                }
            }
        }
    }

        // ── 菜单浮层：真悬浮 Popup 窗口里的小块锚定面板，点空白处关闭 ──
        val anyMenuOpen = topEntries != null || groupEntries != null ||
            groupMenu == ConfigMenu.History || nodeEntries != null
        FloatingMenuHost(anyMenuOpen, onDismiss = {
            top = null; groupMenu = null; nodeMenu = null
        }) {
        Box(Modifier.fillMaxSize().clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
        ) {
            top = null; groupMenu = null; nodeMenu = null
        })
        MenuOverlayPanel(visible = topEntries != null,
            modifier = Modifier.align(Alignment.TopEnd)
                .padding(top = padding.calculateTopPadding() + 6.dp, end = 16.dp)) {
            topEntries?.let { MenuPanel(it, buttonEnabled) }
        }
        MenuOverlayPanel(visible = groupEntries != null,
            modifier = Modifier.offset {
                menuOffset(groupAnchor, MenuPanelWidth, 44.dp * (groupEntries?.size ?: 0) + 12.dp)
            }) {
            groupEntries?.let { MenuPanel(it, buttonEnabled) }
        }
        MenuOverlayPanel(visible = groupMenu == ConfigMenu.History,
            modifier = Modifier.offset {
                menuOffset(groupAnchor, MenuPanelWidth, 280.dp)
            }) {
            MenuPanelShell {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("订阅更新记录", style = MaterialTheme.typography.titleMedium)
                    val records = history.filter { it.groupId == current?.id }
                    if (records.isEmpty()) Supporting("暂无本地更新记录")
                    for (record in records) {
                        val date = DateTimeFormatter.ofPattern("MM-dd HH:mm")
                            .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(record.time))
                        Supporting(if (record.failure == null)
                            "$date · 新增 ${record.added} · 删除 ${record.removed} · 修改 ${record.modified}"
                        else "$date · 失败 · ${record.failure}")
                    }
                    TextButton(onClick = { groupMenu = ConfigMenu.Group }) { Text("返回菜单") }
                }
            }
        }
        MenuOverlayPanel(visible = nodeEntries != null,
            modifier = Modifier.offset {
                menuOffset(nodeAnchor, MenuPanelWidth, 44.dp * (nodeEntries?.size ?: 0) + 12.dp)
            }) {
            nodeEntries?.let { MenuPanel(it, buttonEnabled) }
        }
        }
    }

    if (renameGroup && current != null) TextEntry("重命名分组", current.name, { renameGroup = false }) {
        model.renameGroup(current.id, it)
    }
    rename?.let { node -> TextEntry("自定义名称", node.name, { rename = null }, allowEmpty = true) {
        model.renameNode(node.id, it)
    } }
    deletion?.let { node -> Confirm("删除配置", "删除「${node.name}」？", { deletion = null }) { model.deleteNode(node.id) } }
    if (clearTraffic && current != null) Confirm("清空流量统计数据", "清空「${current.name}」内各配置的累计流量？",
        { clearTraffic = false }) { model.clearGroupTraffic(current.id) }
    if (confirmUpdate && current != null) Confirm("更新订阅", "当前连接未启动。继续将从你的设备直接请求订阅服务器。",
        { confirmUpdate = false }) { model.refreshSubscription(current.id, true) }
    removal?.let { plan -> Confirm(
        when (plan.mode) {
            Removal.Clear -> "清空当前分组"
            Removal.Duplicate -> "删除重复的服务器"
            Removal.Failed -> "清理不可用配置"
        }, "将移除该分组中 ${plan.count} 项配置。", model::dismissRemoval, model::applyRemoval,
    ) }
    SubscriptionDeletionDialog(subscriptionDeletion, busy != null, status.blocksSubscriptionDeletion,
        model::dismissSubscriptionDeletion, model::applySubscriptionDeletion)
    imported?.let { parsed -> Confirm("确认导入",
        when (parsed) {
            is ConfigImport.Profiles -> "导入 ${parsed.beans.size} 个配置？"
            is ConfigImport.Subscription -> "保存订阅「${parsed.group.displayName()}」？"
        }, model::dismissImport, model::saveImport,
    ) }
    exported?.let { result -> Confirm("确认导出", "导出内容可能包含私人服务器地址和凭据，请只分享给信任的人。",
        model::dismissExport) {
        when (result.format) {
            ExportFormat.Clipboard -> {
                val clip = ClipData.newPlainText("XenoBox", result.contents)
                if (Build.VERSION.SDK_INT >= 24) clip.description.extras = PersistableBundle().apply {
                    putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else
                        "android.content.extra.IS_SENSITIVE", true)
                }
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                model.notify("已保存到剪切板。")
            }
            ExportFormat.QR -> qr = result.contents
            ExportFormat.File -> exportFile(result)
        }
    } }
    qr?.let { QrDialog(it) { qr = null } }
    manual?.let { protocol ->
        val schema = FormSchemas.forProtocol(protocol)
        if (schema != null) {
            SchemaFormDialog(schema, schema.createValues(), { manual = null }) { values ->
                model.saveManual(protocol, values, emptyList())
            }
        } else {
            ManualDialog(protocol, groups.flatMap { it.nodes }, { manual = null }) { fields, chain ->
                model.saveManual(protocol, fields, chain)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SubscriptionDeletionDialog(
    plan: SubscriptionDeletion?,
    busy: Boolean,
    connected: Boolean,
    dismiss: () -> Unit,
    accept: () -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    var lastPlan by remember { mutableStateOf<SubscriptionDeletion?>(null) }
    SideEffect {
        if (plan != null) lastPlan = plan
        visibility.targetState = plan != null
    }
    val shown = plan ?: lastPlan ?: return
    if (plan == null && visibility.isIdle && !visibility.currentState) return
    val motion = MaterialTheme.motionScheme
    BasicAlertDialog(onDismissRequest = { if (!busy) dismiss() }) {
        AnimatedVisibility(
            visibleState = visibility,
            enter = fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = .96f),
            exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = .96f),
        ) {
            Surface(shape = ContinuousCorners(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("删除订阅", style = MaterialTheme.typography.headlineSmall)
                    Text("将删除「${shown.name}」及其全部配置记录（共 ${shown.profileCount} 项）。")
                    if (shown.linkedGroups > 0) Supporting("将移除 ${shown.linkedGroups} 个分组中的前置或落地代理引用。")
                    if (shown.linkedChains > 0) Supporting("将从 ${shown.linkedChains} 个代理链中移除相关节点。若代理链为空，请重新编辑。")
                    if (shown.linkedRules > 0) Supporting("将停用 ${shown.linkedRules} 条引用相关配置的路由规则。")
                    if (connected) Supporting("请断开当前连接后再删除订阅。")
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = dismiss, enabled = plan != null && !busy,
                            shape = ContinuousCorners(18.dp)) { Text("取消") }
                        TextButton(onClick = accept, enabled = plan != null && !busy && !connected,
                            shape = ContinuousCorners(18.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("删除订阅")
                        }
                    }
                }
            }
        }
    }
}

private val MenuPanelWidth = 248.dp

/** 菜单浮层的开合动画容器：用「尺寸展开」动画（真实布局尺寸逐帧变化，采样面
 * 每帧按真实边界重新采样，不会错位）；缩放/位移等变换动画会让采样错位画出
 * 重影（0.2.21 实测），禁用。动画风格按主题区分：
 * 默认=Material 强调曲线展开；MIUI=带轻微回弹的弹簧；液态+MIUI=回弹更强；
 * iOS=更快更脆的弹簧弹出。统一从右上角（锚点角）展开/收起。 */
@Composable
private fun MenuOverlayPanel(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val enter = when (LocalUiStyle.current) {
        UiStyle.Material -> fadeIn(tween(130)) + expandIn(
            animationSpec = tween(210, easing = FastOutSlowInEasing),
            expandFrom = Alignment.TopEnd,
        ) { IntSize(it.width / 3, it.height / 3) }
        UiStyle.Miuix -> fadeIn(tween(130)) + expandIn(
            animationSpec = spring(dampingRatio = .72f, stiffness = Spring.StiffnessMediumLow),
            expandFrom = Alignment.TopEnd,
        ) { IntSize(it.width / 3, it.height / 3) }
        UiStyle.LiquidMiuix -> fadeIn(tween(130)) + expandIn(
            animationSpec = spring(dampingRatio = .55f, stiffness = Spring.StiffnessMediumLow),
            expandFrom = Alignment.TopEnd,
        ) { IntSize(it.width / 4, it.height / 4) }
        UiStyle.Glasmio -> fadeIn(tween(110)) + expandIn(
            animationSpec = spring(dampingRatio = .66f, stiffness = Spring.StiffnessMedium),
            expandFrom = Alignment.TopEnd,
        ) { IntSize(it.width / 4, it.height / 4) }
    }
    val exit = fadeOut(tween(100)) + shrinkOut(
        animationSpec = tween(150, easing = FastOutLinearInEasing),
        shrinkTowards = Alignment.TopEnd,
    ) { IntSize(it.width / 3, it.height / 3) }
    Box(modifier) {
        AnimatedVisibility(visible, enter = enter, exit = exit) { content() }
    }
}

/** 真悬浮层宿主：菜单渲染在独立的 Popup 窗口里（全屏窗口、坐标与页面根一致，
 * 采样不错位），浮在页面、顶栏、底栏之上，带真实窗口阴影；返回键走
 * onDismissRequest，点空白处由内容里的透明层处理。全部菜单关闭后延迟
 * 220ms 再卸载窗口，让收起动画播完。 */
@Composable
private fun FloatingMenuHost(
    anyOpen: Boolean,
    onDismiss: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    var mounted by remember { mutableStateOf(false) }
    LaunchedEffect(anyOpen) {
        if (anyOpen) mounted = true
        else if (mounted) { delay(220); mounted = false }
    }
    if (mounted) {
        Popup(onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
            Box(Modifier.fillMaxSize()) { content() }
        }
    }
}

/** 菜单面板外壳：默认/MIUI 走中性磨砂面，玻璃风格走液态玻璃，宽度固定便于锚点计算。 */
@Composable
internal fun MenuPanelShell(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = ContinuousCorners(22.dp)
    // 注意：不要给采样面加 animateContentSize 或阴影——尺寸动画层与采样层
    // 尺寸不一致时会画出大一圈的重影边框（0.2.21 实测，全主题通病）。
    if (LocalUiStyle.current.isGlass) {
        io.github.neoruaa.glasmio.glass.GlassSurface(
            modifier.width(MenuPanelWidth),
            shape = shape, contentAlignment = Alignment.TopStart,
        ) { content() }
        return
    }
    // 平色背景（如 MIUI 的浅灰底）上磨砂面与背景几乎同色，必须有边框+轻阴影
    // 才能读出面板边界，否则菜单项像直接浮在卡片上、位置显得不对（0.2.23 视频实测）。
    Surface(
        modifier = modifier.width(MenuPanelWidth).clip(shape)
            .frostedSurface(LocalBackdrop.current, BlurTarget.Menu, colors.background, colors.surface, 1f),
        shape = shape, color = Color.Transparent, contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .55f)),
        shadowElevation = 6.dp,
    ) { content() }
}

@Composable
internal fun MenuPanel(entries: List<Pair<String, () -> Unit>>, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    MenuPanelShell {
        Column(Modifier.padding(6.dp)) {
            entries.forEach { (title, action) ->
                Surface(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousCorners(14.dp), color = Color.Transparent) {
                    Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart) {
                        Text(title, color = colors.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
internal fun InlineMenu(entries: List<Pair<String, () -> Unit>>, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val shape = ContinuousCorners(22.dp)
    Surface(Modifier.fillMaxWidth().clip(shape)
        .frostedSurface(LocalBackdrop.current, BlurTarget.Menu, colors.background, colors.surfaceContainerHigh, 1f),
        shape = shape, color = Color.Transparent, contentColor = colors.onSurface) {
        Column(Modifier.padding(8.dp)) {
            entries.forEach { (title, action) ->
                Surface(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth(),
                    shape = ContinuousCorners(14.dp), color = androidx.compose.ui.graphics.Color.Transparent) {
                    Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                        Text(title)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaRow(quota: SubscriptionQuota) {
    // The progress value is the *used* fraction (used / total). The slot keeps
    // a fixed height so refreshed values never resize the card, and when the
    // fraction cannot be computed from reliable data it says so instead of
    // drawing a fabricated bar.
    Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.CenterStart) {
        val progress = quota.progress
        if (progress != null) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                Supporting("已使用 ${formatUsedPercent(progress)} · 进度条为已使用比例")
            }
        } else {
            Supporting("已使用比例：未提供")
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("剩余流量" to (quota.remaining?.let(::formatSubscriptionBytes) ?: "未提供"),
            "下次重置" to formatReset(quota), "套餐到期" to formatDate(quota.expiresAt)
        ).forEach { (title, value) ->
            Column(Modifier.weight(1f)) {
                Supporting(title)
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun formatUsedPercent(usedFraction: Float): String {
    val percent = usedFraction.coerceIn(0f, 1f) * 100
    return when {
        percent <= 0f -> "0%"
        percent < 0.1f -> "<0.1%"
        else -> "${NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(percent)}%"
    }
}

// An absolute reset date wins; a provider-reported relative day count is
// shown as-is. The two are never converted into each other, and the expiry
// date is never used to guess a reset.
private fun formatReset(quota: SubscriptionQuota): String = when {
    quota.resetsAt != null -> formatDate(quota.resetsAt)
    quota.resetInDays != null -> "剩余 ${quota.resetInDays} 天"
    else -> "未提供"
}

private fun formatDate(seconds: Long?): String = seconds?.let {
    DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(it))
} ?: "未提供"

@Composable
internal fun Confirm(title: String, message: String, dismiss: () -> Unit, accept: () -> Unit) {
    val shape = ContinuousCorners(24.dp)
    val colors = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { Text(message) },
        modifier = Modifier.clip(shape).frostedSurface(
            LocalBackdrop.current, BlurTarget.Menu, colors.background, colors.surfaceContainerHigh, 1f,
        ),
        shape = shape, containerColor = Color.Transparent,
        dismissButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = dismiss) { Text("取消") } },
        confirmButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = { accept(); dismiss() }) { Text("确认") } })
}

@Composable
internal fun TextEntry(title: String, initial: String, dismiss: () -> Unit, allowEmpty: Boolean = false,
    save: (String) -> Unit) {
    var text by remember(initial) { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, shape = ContinuousCorners(24.dp),
        text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true) },
        dismissButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = dismiss) { Text("取消") } },
        confirmButton = { TextButton(shape = ContinuousCorners(18.dp), enabled = allowEmpty || text.isNotBlank(), onClick = { save(text); dismiss() }) { Text("保存") } })
}

@Composable
private fun QrDialog(text: String, dismiss: () -> Unit) {
    val image by produceState<Bitmap?>(null, text) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512)
                val pixels = IntArray(512 * 512) { if (code[it % 512, it / 512]) 0xFF000000.toInt() else -1 }
                Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
            }.getOrNull()
        }
    }
    AlertDialog(dismiss, title = { Text("分享订阅二维码") }, shape = ContinuousCorners(24.dp),
        text = {
            val bmp = image
            if (bmp == null) Text("二维码不可用时，请使用剪切板导出。")
            else Image(bmp.asImageBitmap(), "订阅二维码", Modifier.fillMaxWidth())
        }, confirmButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = dismiss) { Text("关闭") } })
}

@Composable
internal fun ManualDialog(protocol: ManualProtocol, nodes: List<ConfigurationNode>, dismiss: () -> Unit,
    existingFields: List<ManualField>? = null, existingChain: List<Long> = emptyList(),
    save: (Map<String, String>, List<Long>) -> Unit) {
    val fields = remember(protocol, existingFields) { existingFields ?: protocol.form() }
    val values = remember(fields) { mutableStateMapOf<String, String>().apply { putAll(fields.associate { it.id to it.initial }) } }
    val links = remember(existingChain) { mutableStateListOf<Long>().apply { addAll(existingChain) } }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(protocol.title) }, shape = ContinuousCorners(24.dp),
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields.forEach { field ->
                    val value = values[field.id].orEmpty()
                    if (field.toggle) {
                        SettingSwitch(field.label, null, value == "true") { values[field.id] = it.toString() }
                    } else {
                        OutlinedTextField(value, { values[field.id] = it }, Modifier.fillMaxWidth(), label = { Text(field.label) },
                            visualTransformation = if (field.sensitive) PasswordVisualTransformation() else VisualTransformation.None)
                    }
                }
                if (protocol == ManualProtocol.Chain) {
                    Text("按顺序选择链路节点")
                    nodes.forEach { node ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(node.id in links,
                                { checked -> if (checked) links.add(node.id) else links.remove(node.id) })
                            Text(node.name)
                        }
                    }
                }
                if (invalid) Text("请检查地址、端口和必填项。", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(shape = ContinuousCorners(18.dp), onClick = {
                val submitted = values.toMap()
                val chain = links.toList()
                if (runCatching { protocol.make(submitted, chain) }.isSuccess) { save(submitted, chain); dismiss() }
                else invalid = true
            }) { Text("保存") }
        }, dismissButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = dismiss) { Text("取消") } })
}

@Composable
internal fun ConfigurationActions(menu: MutableState<ConfigMenu?>) {
    for ((icon, label, target) in listOf(
        Triple(Icons.Default.Search, "搜索当前分组", ConfigMenu.Search),
        Triple(Icons.Default.Add, "添加配置", ConfigMenu.Add),
        Triple(Icons.Default.MoreVert, "配置更多菜单", ConfigMenu.More),
    )) {
        ChromeIconButton(label, onClick = {
            menu.value = if (menu.value == target) null else target
        }) { Icon(icon, null) }
    }
}
