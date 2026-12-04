package io.xenobox.android.ui

import android.os.Build
import android.widget.ImageView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.BaseService
import io.xenobox.android.XenoViewModel
import io.xenobox.android.Latency
import io.xenobox.android.data.*
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private enum class Tab(val title: String, val icon: ImageVector) {
    Home("主页", Icons.Default.Home), Config("配置", Icons.AutoMirrored.Filled.List),
    Tools("工具", Icons.Default.Build), Settings("设置", Icons.Default.Settings)
}

private enum class Detail(val title: String) {
    Ip("IP 纯净度检测"), Wallpaper("自定义壁纸"), Appearance("外观与主题"), Capsule("灵动胶囊"),
    Apps("智能应用管理"), IpSettings("IP 检测设置"), Privacy("数据与隐私"), Diagnostics("日志与诊断"),
    NetworkSettings("网络检测设置"), Media("媒体下载"), MediaSettings("下载设置"),
    About("关于 XenoBox"), Licenses("开源许可证"), Advanced("高级配置"), Data("数据管理"),
    Network("网络诊断"), Speed("网络测速"), Logs("运行日志"), Backup("本地备份"), Connections("活动连接")
}

@Composable
fun XenoApp(
    model: XenoViewModel,
    toggleConnection: () -> Unit,
    setCapsule: (Boolean) -> Unit,
    allowNotifications: () -> Unit,
    pickPhoto: () -> Unit,
    scanQr: () -> Unit,
    importFile: () -> Unit,
    exportFile: (io.xenobox.android.ConfigExport) -> Unit,
    openLink: (String) -> Unit,
    onBarsChanged: (Boolean) -> Unit,
) {
    val prefs by model.appearance.state.collectAsStateWithLifecycle()
    val blur by model.v2Preferences.blur.collectAsStateWithLifecycle(BlurSettings())
    val stunAddress by model.v2Preferences.stunAddress.collectAsStateWithLifecycle("")
    val manualColor by model.v2Preferences.manualColor.collectAsStateWithLifecycle(null)
    val status by model.network.status.collectAsStateWithLifecycle()
    val groups by model.groups.collectAsStateWithLifecycle()
    val selected by model.selected.collectAsStateWithLifecycle()
    val usage by model.usage.collectAsStateWithLifecycle()
    val device by model.device.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val latency by model.latency.collectAsStateWithLifecycle()
    val pendingImport by model.pendingImport.collectAsStateWithLifecycle()
    val sharedMedia by model.sharedMedia.collectAsStateWithLifecycle()
    val openConfigs by model.openConfigs.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val detail = Detail.entries.firstOrNull { it.name == route }
    var lastTab by rememberSaveable { mutableStateOf(Tab.Home) }
    val snackbar = remember { SnackbarHostState() }
    val configMenu = rememberSaveable { mutableStateOf<ConfigMenu?>(null) }

    fun switchTab(tab: Tab) {
        nav.navigate(tab.name) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun open(detail: Detail) { nav.navigate(detail.name) { launchSingleTop = true } }

    LaunchedEffect(route) {
        Tab.entries.find { it.name == route }?.let { lastTab = it }
        if (route != Detail.Ip.name) model.cancelLookup()
    }
    LaunchedEffect(sharedMedia) {
        if (sharedMedia != null && route != Detail.Media.name) open(Detail.Media)
    }
    LaunchedEffect(openConfigs) {
        if (openConfigs) {
            switchTab(Tab.Config)
            model.dismissConfigurationRequest()
        }
    }
    LaunchedEffect(pendingImport) {
        if (pendingImport != null && route != Tab.Config.name) switchTab(Tab.Config)
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            model.dismissMessage()
        }
    }

    XenoTheme(prefs, onBarsChanged, manualColor) {
        val colors = MaterialTheme.colorScheme
        val dark = LocalContentColor.current.luminance() > .5f
        val switchTheme = {
            model.appearance.update { it.copy(theme = if (dark) ThemeMode.Light else ThemeMode.Dark) }
        }
        val density = LocalDensity.current
        val topInset = WindowInsets.safeDrawing.getTop(density)
        val bottomInset = WindowInsets.safeDrawing.getBottom(density)
        val pagePadding = PaddingValues(top = with(density) { topInset.toDp() } + 61.dp,
            bottom = with(density) { bottomInset.toDp() } + 94.dp)
        val backdrop = rememberGraphicsLayer()
        val canBlur = Build.VERSION.SDK_INT >= 31 && viewIsHardwareAccelerated()
        var scrolled by remember(route) { mutableFloatStateOf(0f) }
        val scroll = remember(route) {
            object : NestedScrollConnection {
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    scrolled = (scrolled - consumed.y).coerceIn(0f, 120f)
                    return Offset.Zero
                }
            }
        }
        Box(Modifier.fillMaxSize().background(colors.background)) {
            Box(Modifier.matchParentSize().then(if (canBlur) Modifier.recordBackdrop(backdrop) else Modifier)) {
                Wallpaper(model.appearance, prefs, colors.background, Modifier.matchParentSize(), blur.wallpaper)
                if (prefs.wallpaper != null) Box(Modifier.matchParentSize().background(colors.background.copy(alpha = .25f)))
                val opacity = if (prefs.wallpaper != null) prefs.opacity.coerceIn(.78f, 1f) else 1f
                CompositionLocalProvider(LocalPagePadding provides pagePadding) {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .nestedScroll(scroll), contentAlignment = Alignment.TopCenter) {
                        NavHost(
                            navController = nav,
                            startDestination = Tab.Home.name,
                            modifier = Modifier.widthIn(max = 460.dp).fillMaxSize(),
                            enterTransition = { fadeIn(tween(250)) + slideInHorizontally(tween(280)) { it / 18 } },
                            exitTransition = { fadeOut(tween(200)) },
                            popEnterTransition = { fadeIn(tween(250)) + slideInHorizontally(tween(280)) { -it / 18 } },
                            popExitTransition = { fadeOut(tween(200)) + slideOutHorizontally(tween(260)) { it / 14 } },
                        ) {
                        composable(Tab.Home.name) {
                            ScrollPage {
                                HomePage(status, groups.firstOrNull { g -> g.nodes.any { it.id == selected } },
                                    selected, usage, device, latency, opacity, toggleConnection,
                                    model::testConnection, { switchTab(Tab.Config) }, { open(Detail.Apps) })
                            }
                        }
                        composable(Tab.Config.name) {
                            ConfigurationPage(model, status, opacity, scanQr, importFile, exportFile, configMenu)
                        }
                        composable(Tab.Tools.name) {
                            ScrollPage {
                                ActionRow("媒体下载", "视频、音频与图片直链", opacity,
                                    icon = R.drawable.ic_device_data_usage) { open(Detail.Media) }
                                val sections = listOf(
                                    Detail.Ip to R.drawable.baseline_public_24,
                                    Detail.Speed to R.drawable.ic_baseline_speed_24,
                                    Detail.Network to R.drawable.ic_action_dns,
                                    Detail.Apps to R.drawable.ic_navigation_apps,
                                )
                                sections.chunked(2).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        row.forEach { (item, icon) ->
                                            Box(Modifier.weight(1f)) {
                                                ActionRow(item.title, null, opacity, icon = icon) { open(item) }
                                            }
                                        }
                                    }
                                }
                                ActionRow("运行日志", null, opacity, icon = R.drawable.ic_baseline_bug_report_24) { open(Detail.Logs) }
                            }
                        }
                        composable(Tab.Settings.name) {
                            ScrollPage {
                                SettingsPage({ open(it) }, opacity)
                            }
                        }
                        Detail.entries.forEach { screen ->
                            composable(screen.name) {
                                if (screen == Detail.Apps) {
                                    AppsPage(model, device, status, Modifier.fillMaxSize(), opacity)
                                } else if (screen == Detail.Logs) {
                                    ServiceLogPage(model, opacity)
                                } else ScrollPage {
                                    when (screen) {
                                        Detail.Ip -> IpPage(model, opacity) { open(Detail.IpSettings) }
                                        Detail.Wallpaper -> WallpaperPage(model, prefs, opacity, pickPhoto, blur.wallpaper)
                                        Detail.Appearance -> {
                                            AppearancePage(model, prefs, opacity)
                                            BlurOptions(model, prefs, blur, canBlur, opacity)
                                            ManualPalette(manualColor, model::setManualColor, opacity)
                                        }
                                        Detail.Capsule -> CapsulePage(prefs, setCapsule, allowNotifications, opacity)
                                        Detail.IpSettings -> IpSettings(model, prefs, openLink, opacity)
                                        Detail.Privacy -> {
                                            PrivacyPage(opacity)
                                            ActionRow("IP 检测设置", null, opacity) { open(Detail.IpSettings) }
                                            ActionRow("通知权限", null, opacity, action = allowNotifications)
                                        }
                                        Detail.Diagnostics -> DiagnosticsPage(model, status, device, groups.sumOf { it.nodes.size }, opacity)
                                        Detail.About -> AboutPage({ open(Detail.Licenses) }, openLink, opacity)
                                        Detail.Licenses -> LicensesPage(openLink, opacity)
                                        Detail.Advanced -> AdvancedSettingsPage(model, opacity, { open(Detail.Apps) })
                                        Detail.Data -> {
                                            ActionRow("本地备份", "导出或恢复配置、规则及网络设置", opacity) { open(Detail.Backup) }
                                            ActionRow("活动连接", "读取本机 Clash API 的连接快照", opacity) { open(Detail.Connections) }
                                            StatsPage(status, usage, { model.clearHistory() }, opacity)
                                        }
                                        Detail.Backup -> BackupPage(model, opacity)
                                        Detail.Connections -> ActiveConnectionsPage(status, opacity)
                                        Detail.Network -> NetworkDiagnosticsPage(model, device, latency, stunAddress, { open(Detail.NetworkSettings) }, opacity)
                                        Detail.NetworkSettings -> NetworkProbeSettings(model, stunAddress, opacity)
                                        Detail.Media -> MediaPage(model, opacity) { open(Detail.MediaSettings) }
                                        Detail.MediaSettings -> MediaSettingsPage(opacity, allowNotifications)
                                        Detail.Speed -> SpeedTestPage(opacity)
                                        Detail.Apps, Detail.Logs -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
            val tab = Tab.entries.firstOrNull { it.name == route } ?: lastTab
            val title = detail?.title ?: if (tab == Tab.Home) "XenoBox" else tab.title
            val barAlpha by animateFloatAsState(if (scrolled > 4f) .87f else .64f, tween(220), label = "标题栏滚动")
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                Backdrop(backdrop.takeIf { canBlur }, blur.toolbar, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(colors.background.copy(alpha = barAlpha)))
                Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal)), contentAlignment = Alignment.Center) {
                    Header(title, switchTheme, brand = detail == null && tab == Tab.Home,
                        modifier = Modifier.widthIn(max = 460.dp).padding(horizontal = 16.dp),
                        back = if (detail != null) ({ nav.popBackStack(); Unit }) else null,
                        actions = if (detail == null && tab == Tab.Config) ({ ConfigurationActions(configMenu) }) else null)
                }
            }
            FloatingNavigation(lastTab, ::switchTab, backdrop.takeIf { canBlur }, blur.navigation,
                Modifier.align(Alignment.BottomCenter))
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = pagePadding.calculateBottomPadding()))
        }
    }
}

@Composable
internal fun ScrollPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            .padding(LocalPagePadding.current).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun Header(title: String, onTheme: () -> Unit, brand: Boolean = false,
    modifier: Modifier = Modifier, back: (() -> Unit)? = null, actions: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 61.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(shape = ContinuousCorners(18.dp), onClick = back) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
        }
        if (brand) {
            Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.size(42.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onBackground,
            style = if (brand) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (actions == null) ThemeButton(onTheme) else actions()
    }
}

@Composable
private fun ThemeButton(onTheme: () -> Unit) {
    IconButton(shape = ContinuousCorners(18.dp), onClick = onTheme) {
        if (MaterialTheme.colorScheme.background.luminance() < .5f) {
            Icon(painterResource(R.drawable.ic_baseline_wb_sunny_24), "切换深浅主题")
        } else {
            Text("☾", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { contentDescription = "切换深浅主题" })
        }
    }
}

@Composable
private fun viewIsHardwareAccelerated() = androidx.compose.ui.platform.LocalView.current.isHardwareAccelerated

@Composable
private fun FloatingNavigation(selected: Tab, onSelect: (Tab) -> Unit,
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer?, blur: Boolean, modifier: Modifier = Modifier) {
    val shape = ContinuousCorners(33.dp)
    val colors = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        .padding(horizontal = 16.dp).padding(bottom = 13.dp), contentAlignment = Alignment.Center) {
        Surface(Modifier.widthIn(max = 414.dp).fillMaxWidth(), shape = shape,
            color = Color.Transparent, shadowElevation = 6.dp) {
            BoxWithConstraints(Modifier.fillMaxWidth().clip(shape)) {
                Backdrop(backdrop, blur, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(colors.surfaceContainer.copy(alpha = .79f)))
                val slot = (maxWidth - 16.dp) / Tab.entries.size
                val selection by animateFloatAsState(selected.ordinal.toFloat(), tween(340), label = "导航选中位置")
                Box(Modifier.offset(x = 8.dp + slot * selection + (slot - 48.dp) / 2, y = 9.dp)
                    .size(48.dp, 28.dp).background(colors.primary, ContinuousCorners(17.dp)))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp)) {
                    Tab.entries.forEach { tab ->
                        val current = tab == selected
                        val icon by animateColorAsState(if (current) colors.onPrimary else colors.onSurfaceVariant,
                            tween(280), label = "导航图标")
                        val caption by animateColorAsState(if (current) colors.onSurface else colors.onSurfaceVariant,
                            tween(280), label = "导航文字")
                        Column(Modifier.weight(1f).heightIn(min = 49.dp).clip(ContinuousCorners(20.dp))
                            .selectable(current, role = Role.Tab, onClick = { onSelect(tab) }).padding(top = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                                Icon(tab.icon, null, Modifier.size(20.dp), tint = icon)
                            }
                            Text(tab.title, color = caption, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Title(value: String) {
    Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
}

@Composable
internal fun Panel(
    opacity: Float,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth(),
        shape = ContinuousCorners(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun Supporting(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HomePage(
    status: ConnectionStatus, group: ConfigurationGroup?, selected: Long, usage: UsageSummary?,
    device: DeviceNetwork, latency: Latency, opacity: Float, toggle: () -> Unit,
    test: () -> Unit, configure: () -> Unit, manageApps: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Panel(opacity) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Supporting("◉ ${device.label}")

        }
        AnimatedContent(status.label, label = "连接状态") { label ->
            Text(label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        status.issue?.let { issue ->
            Text(issue, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.error, style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ConnectionButton(status, large = true, onClick = toggle)
        }
    }
    Surface(onClick = test, enabled = latency != Latency.Running, modifier = Modifier.fillMaxWidth(),
        shape = ContinuousCorners(28.dp), color = colors.surface.copy(alpha = opacity), contentColor = colors.onSurface) {
        Row(Modifier.padding(16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_baseline_speed_24), null, tint = colors.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("连接测试", fontWeight = FontWeight.SemiBold)
                Supporting("点击检测连接延迟")
            }
            AnimatedContent(latency, label = "延迟结果", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { result ->
                Text(when (result) {
                    Latency.NotTested -> "— ms"
                    Latency.Running -> "正在测试"
                    is Latency.Measured -> "${result.millis} ms"
                    is Latency.Failed -> result.title
                }, color = colors.primary)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel(opacity, Modifier.weight(1f)) {
            Supporting("↓ 下载速率")
            AnimatedContent(rate(status.downloadRate, status), label = "下载速率") { Text(it, style = MaterialTheme.typography.titleLarge) }
        }
        Panel(opacity, Modifier.weight(1f)) {
            Supporting("↑ 上传速率")
            AnimatedContent(rate(status.uploadRate, status), label = "上传速率") { Text(it, style = MaterialTheme.typography.titleLarge) }
        }
    }
    val profile = group?.nodes?.firstOrNull { it.id == selected }
    ActionRow("当前配置", if (profile == null) "尚未选择配置" else "${group?.name.orEmpty()} · ${profile.name}", opacity, action = configure)
    ActionRow("智能应用管理", "应用识别与网络状态", opacity, action = manageApps)
    Panel(opacity) {
        Text("今日流量", fontWeight = FontWeight.SemiBold)
        MetricPair("下载流量", "上传流量", usage?.today?.downloaded?.let(::formatBytes) ?: "—",
            usage?.today?.uploaded?.let(::formatBytes) ?: "—")
    }
}

@Composable
internal fun ActionRow(title: String, summary: String?, opacity: Float, icon: Int? = null, action: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
        shape = ContinuousCorners(28.dp),
        contentColor = MaterialTheme.colorScheme.onSurface,
        onClick = action,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                summary?.let { Supporting(it) }
            }
            Text("›", style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun MetricPair(a: String, b: String, av: String, bv: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Supporting(a)
            Text(av, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        }
        Column(Modifier.weight(1f)) {
            Supporting(b)
            Text(bv, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun StatsPage(status: ConnectionStatus, usage: UsageSummary?, clear: () -> Unit, opacity: Float) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Panel(opacity) {
        Text("实时速率", style = MaterialTheme.typography.titleMedium)
        MetricPair("上传", "下载", rate(status.uploadRate, status), rate(status.downloadRate, status))
        Supporting("来源为 sing-box 核心标签计数，范围为核心报告的代理流量。")
    }
    Panel(opacity) {
        Text("今日流量", style = MaterialTheme.typography.titleMedium)
        MetricPair("上传", "下载", usage?.today?.uploaded?.let(::formatBytes) ?: "—", usage?.today?.downloaded?.let(::formatBytes) ?: "—")
        HorizontalDivider()
        Text("累计流量", style = MaterialTheme.typography.titleMedium)
        MetricPair("上传", "下载", usage?.total?.uploaded?.let(::formatBytes) ?: "—", usage?.total?.downloaded?.let(::formatBytes) ?: "—")
    }
    Text("历史统计", style = MaterialTheme.typography.titleLarge)
    if (usage?.days.isNullOrEmpty()) {
        Supporting(if (usage == null) "正在读取历史…" else "没有流量记录")
    } else Panel(opacity) {
        usage?.days?.take(90)?.forEach { day ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(day.date.toString(), Modifier.weight(1f))
                Text("↑ ${formatBytes(day.usage.uploaded)}  ↓ ${formatBytes(day.usage.downloaded)}")
            }
        }
        if ((usage?.days?.size ?: 0) > 90) Supporting("已显示最近 90 个有记录的日期。")
    }
    OutlinedButton(onClick = { confirm = true }, enabled = usage?.days?.isNotEmpty() == true) { Text("清除统计") }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("清除今日与历史统计？") },
        text = { Text("将删除 XenoBox 本地流量历史，累计流量从新记录开始。") },
        confirmButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = { confirm = false; clear() }) { Text("清除") } },
        dismissButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = { confirm = false }) { Text("取消") } },
    )
}

@Composable
private fun SettingsPage(open: (Detail) -> Unit, opacity: Float) {
    listOf(
        "个性化" to listOf(Detail.Appearance, Detail.Wallpaper, Detail.Capsule),
        "功能管理" to listOf(Detail.Apps, Detail.IpSettings, Detail.MediaSettings, Detail.NetworkSettings, Detail.Advanced, Detail.Data),
        "系统与隐私" to listOf(Detail.Privacy, Detail.Diagnostics),
        "关于" to listOf(Detail.About, Detail.Licenses),
    ).forEach { (title, entries) ->
        Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        Panel(opacity) {
            entries.forEachIndexed { index, entry ->
                if (index != 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open(entry) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.title, Modifier.weight(1f))
                    Text("›")
                }
            }
        }
    }
}

private fun rate(value: Long, status: ConnectionStatus) = if (status.state.connected) formatRate(value) else "—"

fun formatRate(value: Long): String = "${formatBytes(value)}/s"

internal fun formatBytes(value: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var scaled = value.coerceAtLeast(0).toDouble()
    var index = 0
    while (scaled >= 1024 && index < units.lastIndex) {
        scaled /= 1024
        index++
    }
    val formatter = NumberFormat.getNumberInstance().apply { maximumFractionDigits = if (index == 0) 0 else 1 }
    return "${formatter.format(scaled)} ${units[index]}"
}

@Composable
private fun AppearancePage(model: XenoViewModel, prefs: Preferences, opacity: Float) {
    Panel(opacity) {
        Text("主题模式", style = MaterialTheme.typography.titleMedium)
        ThemeMode.entries.forEach { theme ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = prefs.theme == theme, role = Role.RadioButton) {
                    model.appearance.update { it.copy(theme = theme) }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(prefs.theme == theme, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(theme.title)
            }
        }
        HorizontalDivider()
        SettingSwitch("系统动态取色", "适用于 Android 12 及以上版本。", prefs.dynamicColor, Build.VERSION.SDK_INT >= 31) { enabled ->
            model.appearance.update { it.copy(dynamicColor = enabled) }
        }
        SettingSwitch("使用壁纸配色", "启用后，壁纸颜色优先用于主题强调色。", prefs.wallpaperColor, prefs.wallpaper != null) { enabled ->
            model.appearance.update { it.copy(wallpaperColor = enabled) }
        }
    }
}

@Composable
private fun BlurOptions(model: XenoViewModel, prefs: Preferences, settings: BlurSettings, supported: Boolean, opacity: Float) {
    val scope = rememberCoroutineScope()
    Panel(opacity) {
        Text("背景与模糊效果", style = MaterialTheme.typography.titleMedium)
        listOf(BlurTarget.Wallpaper to settings.wallpaper, BlurTarget.Navigation to settings.navigation,
            BlurTarget.Toolbar to settings.toolbar).forEach { (target, enabled) ->
            SettingSwitch(target.label, null, enabled, supported) {
                scope.launch { model.v2Preferences.setBlur(target, it) }
            }
        }
        if (!supported) Supporting("此设备使用清晰的半透明背景。实时背景模糊需要 Android 12 和硬件加速。")
        PreferenceSlider("壁纸模糊强度", prefs.blur, 0f..1f, supported && settings.wallpaper && prefs.wallpaper != null) {
            model.appearance.update { current -> current.copy(blur = it) }
        }
        if (prefs.wallpaper != null) Box(Modifier.fillMaxWidth().height(76.dp)) {
            Wallpaper(model.appearance, prefs, MaterialTheme.colorScheme.surfaceContainer,
                Modifier.matchParentSize().clip(ContinuousCorners(14.dp)), settings.wallpaper)
        }
    }
}

@Composable
private fun WallpaperPage(model: XenoViewModel, prefs: Preferences, opacity: Float, pick: () -> Unit, blurEnabled: Boolean) {
    val busy by model.wallpaperBusy.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Panel(opacity) {
        Box(Modifier.fillMaxWidth().height(148.dp)) {
            Wallpaper(model.appearance, prefs, colors.surfaceContainer, Modifier.matchParentSize().clip(ContinuousCorners(18.dp)), blurEnabled)
            Surface(
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                color = colors.surface.copy(alpha = opacity),
                shape = ContinuousCorners(14.dp),
            ) {
                Text("实时预览", Modifier.padding(12.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ContinuousButton(onClick = pick, enabled = !busy) { Text(if (busy) "正在读取" else "选择图片") }
            OutlinedButton(onClick = model::resetWallpaper, enabled = prefs.wallpaper != null && !busy) { Text("恢复默认") }
        }
        Supporting("支持静态图片与 GIF。选中的图片仅保存到应用内部。")
    }
    Panel(opacity) {
        PreferenceSlider("壁纸模糊", prefs.blur, 0f..1f, prefs.wallpaper != null && blurEnabled && Build.VERSION.SDK_INT >= 31) { value ->
            model.appearance.update { it.copy(blur = value) }
        }
        if (Build.VERSION.SDK_INT < 31) Supporting("壁纸实时模糊需要 Android 12 及以上版本。")
        PreferenceSlider("壁纸亮度", prefs.brightness, 0.2f..1f, prefs.wallpaper != null) { value ->
            model.appearance.update { it.copy(brightness = value) }
        }
        PreferenceSlider("组件不透明度", prefs.opacity, 0.78f..1f, prefs.wallpaper != null) { value ->
            model.appearance.update { it.copy(opacity = value) }
        }
        SettingSwitch("使用壁纸配色", null, prefs.wallpaperColor, prefs.wallpaper != null) { enabled ->
            model.appearance.update { it.copy(wallpaperColor = enabled) }
        }
    }
}

@Composable
private fun PreferenceSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean, update: (Float) -> Unit) {
    Text("$label  ${(value * 100).roundToInt()}%")
    Slider(value, update, Modifier.semantics { contentDescription = label }, enabled = enabled, valueRange = range)
}

@Composable
internal fun SettingSwitch(
    title: String,
    summary: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            summary?.let { Supporting(it) }
        }
        Switch(checked, onChange, enabled = enabled, modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = title })
    }
}

@Composable
private fun CapsulePage(prefs: Preferences, setCapsule: (Boolean) -> Unit, allowNotifications: () -> Unit, opacity: Float) {
    Panel(opacity) {
        SettingSwitch("显示桌面胶囊", "离开 XenoBox 时，在悬浮窗中显示连接状态、速率和运行时长。", prefs.capsule, onChange = setCapsule)
        Supporting("首次开启需要 Android 悬浮窗授权。点击胶囊可回到 XenoBox。系统安全页面可能临时隐藏悬浮窗。")
        TextButton(shape = ContinuousCorners(18.dp), onClick = allowNotifications) { Text("通知权限") }
    }
}

@Composable
private fun AppsPage(model: XenoViewModel, device: DeviceNetwork, status: ConnectionStatus, modifier: Modifier, opacity: Float) {
    val apps by model.applications.collectAsStateWithLifecycle()
    val routing by model.routing.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<ManagedApp?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<AppCategory?>(null) }
    var chooseCategory by remember { mutableStateOf(false) }
    val padding = LocalPagePadding.current
    LaunchedEffect(Unit) { model.loadApplications() }
    val results = remember(apps, query, categoryFilter) {
        apps.orEmpty().filter {
            (categoryFilter == null || it.category == categoryFilter) &&
                (it.name.contains(query, true) || it.packageName.contains(query, true))
        }
    }
    val classified = apps.orEmpty().count { it.category != AppCategory.Unknown }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 10.dp,
            bottom = padding.calculateBottomPadding() + 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item {
            Panel(opacity) {
                val count = apps?.size ?: 0
                Text("$count 个应用", style = MaterialTheme.typography.titleLarge)
                Supporting("已分类 $classified · 未分类 ${count - classified} · ${device.label}")
                SettingSwitch("启用应用级 VPN 路由", "更改将在下次建立 VPN 时生效。", routing.enabled) { enabled ->
                    model.changeRouting { it.copy(enabled = enabled) }
                }
                SettingSwitch(
                    "排除选中的应用",
                    if (routing.exclude) "所选应用直接使用系统网络。" else "仅所选应用及 XenoBox 使用 VPN。",
                    routing.exclude, routing.enabled,
                ) { exclude -> model.changeRouting { it.copy(exclude = exclude) } }
                Supporting("已保存 ${routing.packages.size} 项 · ${if (status.state.connected) "当前会话沿用建连时规则" else "下次连接生效"}")
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("搜索应用或包名") }, singleLine = true)
            Row {
                TextButton(onClick = { chooseCategory = true }) { Text(categoryFilter?.title ?: "全部分类") }
                TextButton(enabled = routing.enabled && results.isNotEmpty(), onClick = {
                    val visible = results.mapTo(hashSetOf()) { it.packageName }
                    model.changeRouting { config ->
                        config.copy(packages = if (config.packages.containsAll(visible)) config.packages - visible
                            else config.packages + visible)
                    }
                }) { Text("批量选择当前列表") }
            }
        }
        if (results.isEmpty()) item { Supporting(if (apps == null) "正在读取应用…" else "找不到匹配的可见应用。") }
        items(results, key = { it.packageName }) { entry ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
                shape = ContinuousCorners(11.dp),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    AndroidView(
                        factory = { ImageView(it) },
                        modifier = Modifier.size(30.dp),
                        update = { it.setImageDrawable(entry.icon) },
                    )
                    Column(
                        Modifier.weight(1f).clickable { editing = entry }.padding(horizontal = 12.dp),
                    ) {
                        Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Supporting(when {
                            entry.customCategory -> "${entry.category.title} · 已确认"
                            entry.category == AppCategory.Unknown -> "未分类"
                            else -> "${entry.category.title} · Android 建议"
                        })
                    }
                    Checkbox(
                        checked = entry.packageName in routing.packages,
                        enabled = routing.enabled,
                        onCheckedChange = { selected ->
                            model.changeRouting {
                                val packages = if (selected) it.packages + entry.packageName else it.packages - entry.packageName
                                it.copy(packages = packages)
                            }
                        },
                    )
                }
            }
        }
    }
    if (chooseCategory) AlertDialog(onDismissRequest = { chooseCategory = false },
        shape = ContinuousCorners(24.dp), title = { Text("筛选应用") },
        text = {
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                TextButton(onClick = { categoryFilter = null; chooseCategory = false }) { Text("全部分类") }
                AppCategory.entries.forEach { option -> TextButton(onClick = {
                    categoryFilter = option
                    chooseCategory = false
                }) { Text(option.title) } }
            }
        }, confirmButton = { TextButton(onClick = { chooseCategory = false }) { Text("关闭") } })
    val current = editing
    if (current != null) AlertDialog(
        onDismissRequest = { editing = null },
        title = { Text(current.name) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Supporting(current.packageName)
                AppCategory.entries.forEach { category ->
                    TextButton(shape = ContinuousCorners(18.dp), onClick = { model.categorize(current.packageName, category); editing = null }) {
                        Text(category.title)
                    }
                }
                TextButton(shape = ContinuousCorners(18.dp), onClick = { model.categorize(current.packageName, null); editing = null }) { Text("恢复系统分类") }
            }
        },
        confirmButton = { TextButton(shape = ContinuousCorners(18.dp), onClick = { editing = null }) { Text("关闭") } },
    )
}

@Composable
private fun IpPage(model: XenoViewModel, opacity: Float, advanced: () -> Unit) {
    val running by model.ipRunning.collectAsStateWithLifecycle()
    val report by model.report.collectAsStateWithLifecycle()
    Panel(opacity) {
        Box(Modifier.fillMaxWidth().height(152.dp), contentAlignment = Alignment.Center) {
            val colors = MaterialTheme.colorScheme
            Surface(Modifier.size(120.dp), shape = androidx.compose.foundation.shape.CircleShape,
                color = colors.primaryContainer) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.baseline_public_24), null, Modifier.size(44.dp),
                        tint = colors.onPrimaryContainer)
                }
            }
            if (running) CircularProgressIndicator(Modifier.size(132.dp), strokeWidth = 4.dp)
        }
        AnimatedContent(when {
            running -> "正在检测"
            report == null -> "等待检测"
            report?.ipv4 is Lookup.Failed && report?.ipv6 is Lookup.Failed -> "未获得公网地址"
            else -> "检测完成"
        }, modifier = Modifier.align(Alignment.CenterHorizontally), label = "IP 检测状态") {
            Text(it, style = MaterialTheme.typography.titleLarge)
        }
        ContinuousButton(onClick = { if (running) model.cancelLookup() else model.lookupIp() },
            modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (running) "取消检测" else if (report == null) "开始检测" else "重新检测")
        }
        Supporting("查询会向 ipify 和 IPWhois 发送公网地址。")
        TextButton(onClick = advanced) { Text("高级检测服务") }
    }
    report?.let { result ->
        Panel(opacity) {
            Text("公网地址 · ipify", style = MaterialTheme.typography.titleMedium)
            Datum("IPv4", result.ipv4.asLabel())
            Datum("IPv6", result.ipv6.asLabel())
            Datum("设备网络类型", result.transport)
            Datum("检测时间", DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")
                .withZone(ZoneId.systemDefault()).format(result.time))
        }
        Panel(opacity) {
            Text("地区与网络归属 · IPWhois", style = MaterialTheme.typography.titleMedium)
            Datum("查询地址", result.metadataAddress ?: "—")
            when (val metadata = result.metadata) {
                is Lookup.Found -> {
                    Datum("国家与地区", listOfNotNull(metadata.value.country, metadata.value.region).joinToString(" / ").ifBlank { "未提供" })
                    Datum("ASN", metadata.value.asn ?: "未提供")
                    Datum("网络运营商", metadata.value.isp ?: "未提供")
                }
                is Lookup.Failed -> Supporting(metadata.reason.label)
                null -> Supporting("获得公网地址后可查询归属。")
            }
        }
        Panel(opacity) {
            Text("信誉风险 · AbuseIPDB", style = MaterialTheme.typography.titleMedium)
            when (val reputation = result.reputation) {
                is Lookup.Found -> {
                    Datum("查询地址", reputation.value.address)
                    Datum("滥用置信度", "${reputation.value.confidence}/100")
                    Datum("最近 30 天报告数", reputation.value.reports.toString())
                    Supporting("置信度由 AbuseIPDB 根据提交的滥用报告估算。报告覆盖范围会影响结果。")
                }
                is Lookup.Failed -> Supporting(reputation.reason.label)
                null -> Supporting("信誉数据不可用。可在高级检测服务中启用 AbuseIPDB。")
            }
        }
    }
}

private fun Lookup<String>.asLabel(): String = when (this) {
    is Lookup.Found -> value
    is Lookup.Failed -> reason.label
}

@Composable
private fun Datum(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Supporting(label)
        Text(value)
    }
}

@Composable
private fun IpSettings(model: XenoViewModel, prefs: Preferences, open: (String) -> Unit, opacity: Float) {
    var key by remember { mutableStateOf("") }
    Panel(opacity) {
        SettingSwitch("可选信誉查询", "默认通过 ipify 和 IPWhois 查询。开启后，可使用自己的 AbuseIPDB 密钥。", prefs.reputation) { enabled ->
            model.appearance.update { it.copy(reputation = enabled) }
            if (!enabled) model.setReputationKey(null)
        }
        if (prefs.reputation) {
            OutlinedTextField(key, { key = it.trim().take(128) }, Modifier.fillMaxWidth(),
                label = { Text("AbuseIPDB API 密钥") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Row {
                TextButton(enabled = key.isNotBlank(), onClick = {
                    model.setReputationKey(key)
                    key = ""
                }) { Text("应用到本次会话") }
                TextButton(onClick = { model.setReputationKey(null); key = "" }) { Text("清除") }
            }
            Supporting("查询时 AbuseIPDB 会收到该密钥和查询地址。退出进程后须重新输入。")
        }
        Supporting("IP 纯净度没有统一评分。信誉结果按提供方原样展示。")
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://www.ipify.org/") }) { Text("ipify 数据接口") }
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://ipwhois.io/terms") }) { Text("IPWhois 使用条款") }
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://www.abuseipdb.com/legal") }) { Text("AbuseIPDB 使用条款") }
    }
}

@Composable
private fun PrivacyPage(opacity: Float) {
    Panel(opacity) {
        Text("本地数据", style = MaterialTheme.typography.titleMedium)
        Supporting("网络配置、壁纸、应用分类及流量历史保存在设备内。可在统计页清除流量历史。")
        Text("联网请求", style = MaterialTheme.typography.titleMedium)
        Supporting("点击开始检测才会向检测服务发送请求。订阅更新只访问所选配置指定的来源。")
        Text("诊断", style = MaterialTheme.typography.titleMedium)
        Supporting("诊断页面显示连接状态、网络类型和本地记录数量。XenoBox 未集成广告和分析追踪 SDK。")
    }
}

@Composable
private fun DiagnosticsPage(model: XenoViewModel, status: ConnectionStatus, device: DeviceNetwork, profiles: Int?, opacity: Float) {
    Panel(opacity) {
        Datum("服务状态", status.label)
        Datum("Android 网络", device.label)
        Datum("系统 API", Build.VERSION.SDK_INT.toString())
        Datum("应用版本", BuildConfig.VERSION_NAME)
        Datum("本地配置数", profiles?.toString() ?: "—")
        Datum("已确认应用分类数", model.categoryCount().toString())
        status.issue?.let { Datum("最近服务提示", it) }
        Supporting("诊断信息保留在本页，省略配置、密钥、IP 地址和应用包名。")
    }
}

@Composable
private fun AboutPage(licenses: () -> Unit, open: (String) -> Unit, opacity: Float) {
    Panel(opacity) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.size(46.dp))
            Text("XenoBox ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineSmall)
        }
        Supporting("免费、开源的 Android 网络管理工具。XenoBox 是基于 NekoBox for Android 和 SagerNet 的独立项目。")
        ActionRow("上游源码", "MatsuriDayo/NekoBoxForAndroid", opacity) { open("https://github.com/MatsuriDayo/NekoBoxForAndroid") }
        ActionRow("开源许可证", "GPL-3.0-or-later", opacity, action = licenses)
    }
}

@Composable
private fun LicensesPage(open: (String) -> Unit, opacity: Float) {
    Panel(opacity) {
        Text("GPL-3.0-or-later", style = MaterialTheme.typography.titleMedium)
        Supporting("原 SagerNet 项目版权 © 2021 nekohasekai。NekoBox for Android、sing-box 与 libneko 保留各自的作者署名与授权。")
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://www.gnu.org/licenses/gpl-3.0.html") }) { Text("GNU GPL v3 全文") }
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://github.com/SagerNet/SagerNet/graphs/contributors") }) { Text("SagerNet 贡献者") }
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://github.com/MatsuriDayo/NekoBoxForAndroid/graphs/contributors") }) { Text("NekoBox 贡献者") }
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://github.com/MatsuriDayo/sing-box") }) { Text("sing-box 源码及许可证") }
        TextButton(shape = ContinuousCorners(18.dp), onClick = { open("https://github.com/MatsuriDayo/libneko") }) { Text("libneko 源码及许可证") }
    }
}
