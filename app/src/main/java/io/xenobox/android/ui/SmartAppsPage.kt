@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.xenobox.android.ui

import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.AppCategory
import io.xenobox.android.data.AppFilter
import io.xenobox.android.data.AppRouting
import io.xenobox.android.data.AppSort
import io.xenobox.android.data.ManagedApp
import io.xenobox.android.data.filterManagedApps
import java.text.NumberFormat

internal val AppManagementWidth = 1440.dp
private val AppManagementTwoPaneThreshold = 720.dp

@Composable
internal fun AppsPage(
    model: XenoViewModel,
    vpnConnected: Boolean,
    modifier: Modifier,
    opacity: Float,
    onOpenApp: (String) -> Unit,
) {
    val apps by model.applications.collectAsStateWithLifecycle()
    val routing by model.routing.collectAsStateWithLifecycle()
    val categories by model.appCategories.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppFilter.All) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(AppSort.Name) }
    var batchMode by rememberSaveable { mutableStateOf(false) }
    var selectedPackages by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var batchTargets by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var showVpn by rememberSaveable { mutableStateOf(false) }
    var showRouting by rememberSaveable { mutableStateOf(false) }
    val padding = LocalPagePadding.current

    LaunchedEffect(model) { model.loadApplications() }
    val results = remember(apps, query, filter, categoryId, sort) {
        filterManagedApps(apps.orEmpty(), query, filter, categoryId, sort)
    }
    val classifiedCount = remember(apps) { apps.orEmpty().count { it.category != null } }
    val visiblePackages = remember(results) { results.map { it.packageName }.toSet() }
    val installedPackages = remember(apps) { apps.orEmpty().map { it.packageName }.toSet() }
    val selected = remember(selectedPackages, installedPackages) { selectedPackages.intersect(installedPackages) }

    fun finishBatch() {
        selectedPackages = emptyList()
        batchMode = false
    }
    BackHandler(enabled = batchMode && !showPicker && !showCreate && !showVpn, onBack = ::finishBatch)

    val toolbar: @Composable () -> Unit = {
        AppListToolbar(
            query = query,
            onQuery = { query = it },
            filter = filter,
            onFilter = {
                filter = it
                if (it == AppFilter.All || it == AppFilter.Unclassified) categoryId = null
            },
            categoryId = categoryId,
            onCategory = { id ->
                if (filter == AppFilter.Unclassified) filter = AppFilter.All
                categoryId = id.takeUnless { it == categoryId }
            },
            categories = categories,
            sort = sort,
            onSort = { sort = it },
            onCreateCategory = { showCreate = true },
            loading = apps == null,
            resultCount = results.size,
            batchMode = batchMode,
            selectionCount = selected.size,
            allVisibleSelected = visiblePackages.isNotEmpty() && selected.containsAll(visiblePackages),
            onBatchToggle = { if (batchMode) finishBatch() else batchMode = true },
            onSelectVisible = {
                selectedPackages = if (selected.containsAll(visiblePackages)) (selected - visiblePackages).toList()
                else (selected + visiblePackages).toList()
            },
            onCategorize = {
                batchTargets = selected.toList()
                showPicker = true
            },
            onVpn = {
                batchTargets = selected.toList()
                showVpn = true
            },
            vpnEnabled = routing.enabled,
            opacity = opacity,
        )
    }
    val sections: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppOverview(apps?.size, classifiedCount, opacity)
            AppVpnSettings(routing, vpnConnected, showRouting, { showRouting = !showRouting }, opacity, model)
        }
    }
    val appItems: LazyListScope.() -> Unit = {
        if (results.isEmpty()) item(key = "empty") {
            val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            AnimatedContent(apps == null, Modifier.animateItem(), transitionSpec = {
                fadeIn(effects) togetherWith fadeOut(effects)
            }, label = "应用搜索反馈") { loading ->
                Panel(opacity) {
                    Supporting(if (loading) "正在读取应用…" else "找不到匹配的应用。")
                }
            }
        }
        itemsIndexed(results, key = { _, app -> "app-${app.packageName}" }) { index, app ->
            val motion = MaterialTheme.motionScheme
            AppListRow(
                app = app,
                batch = batchMode,
                checked = app.packageName in selected,
                first = index == 0,
                last = index == results.lastIndex,
                opacity = opacity,
                modifier = Modifier.animateItem(
                    fadeInSpec = motion.fastEffectsSpec(),
                    placementSpec = motion.defaultSpatialSpec(),
                    fadeOutSpec = motion.fastEffectsSpec(),
                ),
                onClick = {
                    if (batchMode) {
                        selectedPackages = if (app.packageName in selected) (selected - app.packageName).toList()
                        else (selected + app.packageName).toList()
                    } else onOpenApp(app.packageName)
                },
            )
        }
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        if (maxWidth >= AppManagementTwoPaneThreshold) {
            Row(
                Modifier.widthIn(max = AppManagementWidth).fillMaxSize().padding(horizontal = 16.dp).testTag("smart-app-layout-wide"),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.weight(.43f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding() + 10.dp, bottom = padding.calculateBottomPadding() + 10.dp)) {
                    sections()
                }
                LazyColumn(
                    Modifier.weight(.57f).fillMaxHeight(),
                    state = rememberLazyListState(),
                    contentPadding = PaddingValues(top = padding.calculateTopPadding() + 10.dp, bottom = padding.calculateBottomPadding() + 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    item(key = "controls") { toolbar() }
                    appItems()
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().testTag("smart-app-layout-single"),
                state = rememberLazyListState(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 10.dp,
                    bottom = padding.calculateBottomPadding() + 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                item(key = "sections") { Box(Modifier.padding(bottom = 9.dp)) { sections() } }
                item(key = "controls") { toolbar() }
                appItems()
            }
        }
    }

    AppCategoryPicker(showPicker, "批量分类", "将分类应用到 ${batchTargets.size} 个已选应用。", categories, null,
        requireSelection = true,
        onDismiss = { showPicker = false },
        onConfirm = { category ->
            model.categorize(batchTargets.intersect(installedPackages), category)
            showPicker = false
            finishBatch()
        },
    )
    CreateAppCategoryDialog(showCreate, { showCreate = false }) {
        model.createAppCategory(it)
        showCreate = false
    }
    AppVpnListDialog(showVpn, batchTargets.size, { showVpn = false }) { add ->
        val targets = batchTargets.intersect(installedPackages)
        model.changeRouting {
            it.copy(packages = if (add) it.packages + targets else it.packages - targets)
        }
        showVpn = false
        finishBatch()
    }
}

@Composable
private fun AppOverview(count: Int?, classified: Int, opacity: Float) {
    val colors = MaterialTheme.colorScheme
    val percentage = (classified.toFloat() / (count ?: 0).coerceAtLeast(1)).coerceIn(0f, 1f)
    val progress by animateFloatAsState(
        percentage,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "应用分类进度",
    )
    val number = remember { NumberFormat.getIntegerInstance() }
    val percent = remember { NumberFormat.getPercentInstance() }
    Surface(
        Modifier.fillMaxWidth().testTag("smart-app-overview"),
        shape = ContinuousCorners(29.dp),
        color = colors.primaryContainer.copy(alpha = opacity),
        contentColor = colors.onPrimaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("应用概览", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text(count?.let { percent.format(percentage) } ?: "—", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppMetric("已安装", count?.let { number.format(it) }, Modifier.weight(1f))
                AppMetric("已分类", count?.let { number.format(classified) }, Modifier.weight(1f))
                AppMetric("未分类", count?.let { number.format(it - classified) }, Modifier.weight(1f))
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                    .semantics { contentDescription = "分类完成比例" },
                color = colors.onPrimaryContainer,
                trackColor = colors.onPrimaryContainer.copy(alpha = .16f),
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text("统计系统已公开的可见应用", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun AppMetric(label: String, value: String?, modifier: Modifier) {
    Column(modifier) {
        Text(value ?: "—", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

private val AppFilter.title: String get() = when (this) {
    AppFilter.All -> "全部"
    AppFilter.Classified -> "已分类"
    AppFilter.Unclassified -> "未分类"
    AppFilter.System -> "系统应用"
    AppFilter.ThirdParty -> "第三方应用"
}

private val AppSort.title: String get() = when (this) {
    AppSort.Name -> "应用名称"
    AppSort.PackageName -> "应用包名"
    AppSort.Category -> "应用分类"
}

@Composable
private fun AppListToolbar(
    query: String,
    onQuery: (String) -> Unit,
    filter: AppFilter,
    onFilter: (AppFilter) -> Unit,
    categoryId: String?,
    onCategory: (String) -> Unit,
    categories: List<AppCategory>,
    sort: AppSort,
    onSort: (AppSort) -> Unit,
    onCreateCategory: () -> Unit,
    loading: Boolean,
    resultCount: Int,
    batchMode: Boolean,
    selectionCount: Int,
    allVisibleSelected: Boolean,
    onBatchToggle: () -> Unit,
    onSelectVisible: () -> Unit,
    onCategorize: () -> Unit,
    onVpn: () -> Unit,
    vpnEnabled: Boolean,
    opacity: Float,
) {
    var showOptions by remember { mutableStateOf(false) }
    var showBatchActions by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        TextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().testTag("smart-app-search"),
            placeholder = { Text("搜索应用名称或包名", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, "清除搜索") } }
            } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceContainer.copy(alpha = opacity),
                unfocusedContainerColor = colors.surface.copy(alpha = opacity),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        Row(
            Modifier.fillMaxWidth().testTag("smart-app-filters").horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppFilter.entries.forEach { option ->
                AppFilterChip(option.title, filter == option, opacity) { onFilter(option) }
            }
            Spacer(Modifier.size(2.dp))
            categories.forEach { category ->
                AppFilterChip(category.title, categoryId == category.id, opacity) { onCategory(category.id) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val caption = when {
                batchMode -> "已选 ${selectionCount} 项"
                loading -> "正在读取应用…"
                else -> "${resultCount} 个应用"
            }
            AnimatedContent(caption, Modifier.weight(1f).padding(start = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }, transitionSpec = {
                fadeIn(effects) togetherWith fadeOut(effects)
            }, label = "应用结果数量") {
                Text(it, style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onBatchToggle, modifier = Modifier.testTag("smart-app-batch-toggle"),
                enabled = batchMode || resultCount > 0) {
                Text(if (batchMode) "结束批量" else "批量管理")
            }
            Box {
                IconButton(onClick = { showOptions = true }) { Icon(Icons.Default.MoreVert, "排序及分类设置") }
                DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                    AppSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text("按${option.title}排序") },
                            modifier = Modifier.semantics { selected = sort == option },
                            onClick = { onSort(option); showOptions = false },
                        )
                    }
                    DropdownMenuItem(text = { Text("新建自定义分类") }, onClick = {
                        showOptions = false
                        onCreateCategory()
                    })
                }
            }
        }
        AnimatedVisibility(batchMode, enter = fadeIn(effects), exit = fadeOut(effects)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onSelectVisible, enabled = resultCount > 0) {
                    Text(if (allVisibleSelected) "取消选择当前结果" else "全选当前结果")
                }
                Box {
                    FilledTonalButton(onClick = { showBatchActions = true }, enabled = selectionCount > 0) {
                        Text("批量操作")
                        Icon(Icons.Default.ArrowDropDown, null)
                    }
                    DropdownMenu(expanded = showBatchActions, onDismissRequest = { showBatchActions = false }) {
                        DropdownMenuItem(text = { Text("批量分类") }, onClick = {
                            showBatchActions = false
                            onCategorize()
                        })
                        DropdownMenuItem(text = { Text("修改 VPN 应用名单") }, enabled = vpnEnabled, onClick = {
                            showBatchActions = false
                            onVpn()
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun AppFilterChip(label: String, active: Boolean, opacity: Float, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val color by animateColorAsState(
        (if (active) colors.primary else colors.surface).copy(alpha = if (active) 1f else opacity),
        motion.fastEffectsSpec(),
        label = "应用筛选标签背景",
    )
    val contentColor by animateColorAsState(
        if (active) colors.onPrimary else colors.onSurface,
        motion.fastEffectsSpec(),
        label = "应用筛选标签文字",
    )
    Box(
        Modifier.clip(CircleShape).background(color).selectable(active, role = Role.Tab, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = contentColor, maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun AppListRow(
    app: ManagedApp,
    batch: Boolean,
    checked: Boolean,
    first: Boolean,
    last: Boolean,
    opacity: Float,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val effects = motion.fastEffectsSpec<Float>()
    val top = CornerSize(if (first) 23.dp else 5.dp)
    val bottom = CornerSize(if (last) 23.dp else 5.dp)
    val color by animateColorAsState(
        (if (checked) colors.secondaryContainer else colors.surface).copy(alpha = opacity),
        motion.fastEffectsSpec(),
        label = "已选应用背景",
    )
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().then(if (batch) Modifier.semantics { selected = checked } else Modifier),
        color = color,
        contentColor = if (checked) colors.onSecondaryContainer else colors.onSurface,
        shape = ContinuousCorners(5.dp).copy(top, top, bottom, bottom),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, Modifier.size(36.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                AnimatedContent(app.category?.title, transitionSpec = {
                    fadeIn(effects) togetherWith fadeOut(effects)
                }, label = "应用当前分类") { label ->
                    val chipColor = if (label == null) colors.surfaceContainer else colors.secondaryContainer
                    Text(
                        label ?: "未分类",
                        Modifier.background(chipColor, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (label == null) colors.onSurfaceVariant else colors.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AnimatedContent(batch, transitionSpec = { fadeIn(effects) togetherWith fadeOut(effects) },
                label = "应用列表选择控件") { selecting ->
                Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                    if (selecting) Checkbox(checked, onCheckedChange = null)
                    else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
internal fun AppIcon(app: ManagedApp, modifier: Modifier) {
    val resources = LocalResources.current
    val theme = LocalContext.current.theme
    val icon = remember(app.icon, resources, theme) {
        app.icon.constantState?.newDrawable(resources, theme)?.mutate() ?: app.icon
    }
    AndroidView(factory = { ImageView(it) }, modifier = modifier, update = { it.setImageDrawable(icon) })
}

@Composable
private fun AppVpnSettings(
    routing: AppRouting,
    vpnConnected: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    opacity: Float,
    model: XenoViewModel,
) {
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val cardShape = ContinuousCorners(24.dp)
    val cardContent: @Composable () -> Unit = {
        Column {
            Surface(onClick = onToggle, color = Color.Transparent, shape = ContinuousCorners(24.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("应用级 VPN 路由", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(if (routing.enabled) "已启用" else "已关闭", style = MaterialTheme.typography.labelMedium)
                    Icon(if (expanded) Icons.Default.Close else Icons.Default.ArrowDropDown,
                        if (expanded) "收起路由设置" else "展开路由设置")
                }
            }
            AnimatedVisibility(expanded, enter = fadeIn(effects), exit = fadeOut(effects)) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                    SettingSwitch("启用应用级 VPN 路由", null, routing.enabled) { enabled ->
                        model.changeRouting { it.copy(enabled = enabled) }
                    }
                    SettingSwitch(
                        "排除名单内应用",
                        if (routing.exclude) "名单内应用使用系统网络。" else "仅名单内应用及 XenoBox 使用 VPN。",
                        routing.exclude,
                        routing.enabled,
                    ) { exclude -> model.changeRouting { it.copy(exclude = exclude) } }
                    val timing = if (vpnConnected) "当前会话沿用建连时规则" else "下次建立 VPN 时应用"
                    Supporting("名单内 ${routing.packages.size} 项 · ${timing}")
                }
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    if (LocalUiStyle.current.isGlass) {
        io.github.neoruaa.glasmio.glass.GlassSurface(
            Modifier.fillMaxWidth(), shape = cardShape, contentAlignment = Alignment.TopStart,
        ) { cardContent() }
    } else {
        Surface(shape = cardShape, color = Color.Transparent,
            modifier = Modifier.fillMaxWidth().clip(cardShape)
                .frostedSurface(LocalBackdrop.current, LocalCardBlurTarget.current,
                    colors.background, colors.surface, opacity)) {
            cardContent()
        }
    }
}
