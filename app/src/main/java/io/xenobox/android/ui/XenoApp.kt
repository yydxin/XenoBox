@file:OptIn(
    androidx.compose.animation.ExperimentalSharedTransitionApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package io.xenobox.android.ui

import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import dev.chrisbanes.haze.rememberHazeState
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.BaseService
import io.xenobox.android.XenoViewModel
import io.xenobox.android.CrashReportDialog
import io.xenobox.android.Latency
import io.xenobox.android.data.*
import java.text.NumberFormat
import kotlinx.coroutines.flow.StateFlow
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal enum class Tab(val title: String, val icon: ImageVector) {
    Home("主页", Icons.Default.Home), Config("配置", Icons.AutoMirrored.Filled.List),
    Tools("工具", Icons.Default.Build), Settings("设置", Icons.Default.Settings)
}

private enum class Detail(val title: String) {
    Ip("IP 纯净度检测"), Wallpaper("自定义壁纸"), Appearance("外观与主题"), Capsule("灵动胶囊"),
    Blur("背景与模糊"), Navigation("导航栏个性化"), Permissions("权限设置"),
    Apps("智能应用管理"), AppDetails("应用详情"), IpSettings("IP 检测设置"), Privacy("数据与隐私"), Diagnostics("日志与诊断"),
    NetworkSettings("网络检测设置"), Media("媒体下载"), MediaSettings("下载设置"),
    About("关于 XenoBox"), Licenses("开源许可证"), Advanced("高级配置"), Data("数据管理"),
    Network("网络诊断"), Speed("网络测速"), Logs("运行日志"), Backup("本地备份"), Connections("活动连接"),
    Update("软件更新"), ConfigCheck("配置完整性检查"), Power("自身资源与功耗"), Groups("分组管理"), Nodes("节点参数编辑"), Rules("路由规则"), Assets("规则资产")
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
    openSystemPermissions: () -> Unit,
    onBarsChanged: (Boolean) -> Unit,
) {
    val prefs by model.appearance.state.collectAsStateWithLifecycle()
    val blur by model.v2Preferences.blur.collectAsStateWithLifecycle(BlurSettings())
    val hideLabels by model.v2Preferences.hideNavigationLabels.collectAsStateWithLifecycle(false)
    val stunAddress by model.v2Preferences.stunAddress.collectAsStateWithLifecycle("")
    val manualColor by model.v2Preferences.manualColor.collectAsStateWithLifecycle(null)
    // Deliberately NOT collected here: connection status, groups, usage,
    // device network and latency change while connected (usage/device poll
    // every 5 s). Collecting them at the root recomposed the entire tree —
    // NavHost, chrome and every glass surface — on each tick. Each
    // destination below collects only what it shows.
    val message by model.message.collectAsStateWithLifecycle()
    val pendingImport by model.pendingImport.collectAsStateWithLifecycle()
    val sharedMedia by model.sharedMedia.collectAsStateWithLifecycle()
    val openConfigs by model.openConfigs.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val detail = Detail.entries.firstOrNull { it.name == route?.substringBefore('/') }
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

    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val visualsActive = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val thermalStatus = rememberThermalStatus(visualsActive)
    val reduceBlur = Build.VERSION.SDK_INT >= 29 &&
        thermalStatus != null && thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    XenoTheme(prefs, onBarsChanged, manualColor, visualsActive) {
        val colors = MaterialTheme.colorScheme
        val dark = LocalContentColor.current.luminance() > .5f
        val switchTheme = {
            model.appearance.update { it.copy(theme = if (dark) ThemeMode.Light else ThemeMode.Dark) }
        }
        val density = LocalDensity.current
        val standardPageWidthPx = with(density) { 460.dp.roundToPx() }
        val safeTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
        val safeBottom = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() }
        val labeledHeight = maxOf(LabeledNavigationHeight, CompactNavigationHeight + with(density) { 16.sp.toDp() })
        val navHeight by animateDpAsState(if (hideLabels) CompactNavigationHeight else labeledHeight,
            MaterialTheme.motionScheme.fastSpatialSpec(), label = "导航栏高度")
        val pagePadding = PaddingValues(top = safeTop + HeaderTopMargin + HeaderHeight + 6.dp,
            bottom = safeBottom + NavigationBottomMargin + navHeight + 7.dp)
        val hardwareLimit = backdropRadius()
        val limit = if (visualsActive && !reduceBlur) hardwareLimit else 0.dp
        val chrome = rememberHazeState()
        val wallpaper = rememberHazeState()
        val glassBackdrop = rememberGlassBackdrop(LocalUiStyle.current.isGlass)
        val chromeGlassBackdrop = rememberGlassBackdrop(LocalUiStyle.current.isGlass)
        val blurEnvironment = BackdropSettings(wallpaper, blur, limit)
        val chromeSource = chrome.takeIf {
            listOf(BlurTarget.Navigation, BlurTarget.Title, BlurTarget.Actions).any { blurEnvironment.radius(it) > 0.dp }
        }
        val wallpaperSource = wallpaper.takeIf {
            listOf(BlurTarget.Card, BlurTarget.Settings, BlurTarget.Menu, BlurTarget.Other).any { blurEnvironment.radius(it) > 0.dp }
        }
        val wall = blur[BlurTarget.Wallpaper]
        val wallpaperBlur = blur.enabled && wall.enabled && limit > 0.dp
        val wallpaperPrefs = prefs.copy(blur = wall.strength ?: prefs.blur)
        // Only the past-threshold boolean is snapshot state. Keeping the raw
        // scroll offset in state recomposed the whole tree on every scroll
        // frame, glass sampling included — a direct scroll-jank source.
        var scrolled by remember(route) { mutableStateOf(false) }
        val scroll = remember(route) {
            object : NestedScrollConnection {
                private var offset = 0f
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    offset = (offset - consumed.y).coerceIn(0f, 120f)
                    val past = offset > 4f
                    if (past != scrolled) scrolled = past
                    return Offset.Zero
                }
            }
        }
        Box(Modifier.fillMaxSize().background(colors.background)) {
            Box(Modifier.matchParentSize()) {
            GlassProvider(glassBackdrop, chromeGlassBackdrop) {
                // Content layer: wallpaper + pages. The floating chrome samples
                // THIS layer (Haze chromeSource / chrome glass backdrop), never
                // the layer that contains the capsules themselves — sampling
                // their own output made the bars muddy gray and static.
                Box(Modifier.matchParentSize().recordBackdrop(chromeSource).glassSource(chromeGlassBackdrop)) {
                Wallpaper(model.appearance, wallpaperPrefs, colors.background,
                    Modifier.matchParentSize().recordBackdrop(wallpaperSource).glassSource(glassBackdrop), wallpaperBlur, wall.opacity)
                val opacity = if (prefs.wallpaper != null) prefs.opacity.coerceIn(.78f, 1f) else 1f
                val cardTarget = if (lastTab == Tab.Settings) BlurTarget.Settings else BlurTarget.Card
                CompositionLocalProvider(
                    LocalPagePadding provides pagePadding,
                    LocalBackdrop provides blurEnvironment.copy(source = wallpaperSource),
                    LocalCardBlurTarget provides cardTarget,
                ) {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .nestedScroll(scroll), contentAlignment = Alignment.TopCenter) {
                        SharedTransitionLayout(Modifier.fillMaxSize()) {
                            CompositionLocalProvider(LocalSharedLayout provides this) {
                                NavHost(
                                    navController = nav,
                                    startDestination = Tab.Home.name,
                                    modifier = Modifier.fillMaxSize(),
                                    enterTransition = { fadeIn(tween(250)) + slideInHorizontally(tween(280)) { it.coerceAtMost(standardPageWidthPx) / 18 } },
                                    exitTransition = { fadeOut(tween(200)) },
                                    popEnterTransition = { fadeIn(tween(250)) + slideInHorizontally(tween(280)) { -it.coerceAtMost(standardPageWidthPx) / 18 } },
                                    popExitTransition = { fadeOut(tween(200)) + slideOutHorizontally(tween(260)) { it.coerceAtMost(standardPageWidthPx) / 14 } },
                                ) {
                                    composable(Tab.Home.name) {
                                        val status by model.network.status.collectAsStateWithLifecycle()
                                        val groups by model.groups.collectAsStateWithLifecycle()
                                        val selected by model.selected.collectAsStateWithLifecycle()
                                        val usage by model.usage.collectAsStateWithLifecycle()
                                        val device by model.device.collectAsStateWithLifecycle()
                                        val latency by model.latency.collectAsStateWithLifecycle()
                                        NarrowPage {
                                            ScrollPage {
                                                HomePage(status, groups.firstOrNull { g -> g.nodes.any { it.id == selected } },
                                                    selected, usage, device, latency, opacity, toggleConnection,
                                                    model::testConnection, { switchTab(Tab.Config) }, { open(Detail.Apps) }, { open(Detail.Logs) },
                                                    model.network.rates)
                                            }
                                        }
                                    }
                                    composable(Tab.Config.name) {
                                        NarrowPage {
                                            ConfigurationPage(model, opacity, scanQr, importFile, exportFile, configMenu)
                                        }
                                    }
                                    composable(Tab.Tools.name) {
                                        CompositionLocalProvider(LocalDestinationVisibility provides this) {
                                            NarrowPage(maxWidth = 900.dp) {
                                                ScrollPage { ToolsPage(::open, opacity) }
                                            }
                                        }
                                    }
                                    composable(Tab.Settings.name) {
                                        CompositionLocalProvider(LocalDestinationVisibility provides this) {
                                            NarrowPage(maxWidth = 720.dp) {
                                                ScrollPage { SettingsPage(::open, openLink, opacity) }
                                            }
                                        }
                                    }
                                    composable(Detail.Apps.name) {
                                        val status by model.network.status.collectAsStateWithLifecycle()
                                        CompositionLocalProvider(LocalDestinationVisibility provides this) {
                                            val container = Modifier.fillMaxSize().destinationBounds(Detail.Apps.name, ContinuousCorners(26.dp))
                                            AppsPage(model, status.state.connected, container, opacity) { packageName ->
                                                nav.navigate("${Detail.AppDetails.name}/${Uri.encode(packageName)}") { launchSingleTop = true }
                                            }
                                        }
                                    }
                                    composable(
                                        "${Detail.AppDetails.name}/{packageName}",
                                        arguments = listOf(navArgument("packageName") { type = NavType.StringType }),
                                    ) { appEntry ->
                                        val status by model.network.status.collectAsStateWithLifecycle()
                                        NarrowPage {
                                            AppDetailsPage(model, appEntry.arguments?.getString("packageName").orEmpty(),
                                                status.state.connected, opacity)
                                        }
                                    }
                                    Detail.entries.filter { it != Detail.Apps && it != Detail.AppDetails }.forEach { screen ->
                                        composable(screen.name) {
                                            val status by model.network.status.collectAsStateWithLifecycle()
                                            val device by model.device.collectAsStateWithLifecycle()
                                            val latency by model.latency.collectAsStateWithLifecycle()
                                            val usage by model.usage.collectAsStateWithLifecycle()
                                            val groups by model.groups.collectAsStateWithLifecycle()
                                            CompositionLocalProvider(LocalDestinationVisibility provides this) {
                                                val container = Modifier.destinationBounds(screen.name, ContinuousCorners(26.dp))
                                                NarrowPage(modifier = container, maxWidth = 720.dp) {
                                                    if (screen == Detail.Logs) {
                                                        ServiceLogPage(model, opacity)
                                                    } else ScrollPage {
                                                        when (screen) {
                                                            Detail.Ip -> IpPage(model, opacity) { open(Detail.IpSettings) }
                                                            Detail.Wallpaper -> WallpaperPage(model, wallpaperPrefs, opacity, pickPhoto, wallpaperBlur, wall.opacity)
                                                            Detail.Appearance -> {
                                                                AppearancePage(model, prefs, opacity)
                                                                SettingsGroup("背景与导航", listOf(
                                                                    SettingsItem("背景与模糊", R.drawable.ic_baseline_texture_24, sharedRoute = Detail.Blur.name) { open(Detail.Blur) },
                                                                    SettingsItem("导航栏个性化", R.drawable.baseline_widgets_24, sharedRoute = Detail.Navigation.name) { open(Detail.Navigation) },
                                                                ), opacity)
                                                                ManualPalette(manualColor, model::setManualColor, opacity)
                                                            }
                                                            Detail.Blur -> BlurOptions(model, wallpaperPrefs, blur, hardwareLimit > 0.dp, wallpaperBlur, opacity)
                                                            Detail.Navigation -> NavigationOptions(model, wallpaperPrefs, hideLabels, blur, wallpaperBlur,
                                                                limit, navHeight, labeledHeight, opacity)
                                                            Detail.Permissions -> PermissionsPage(prefs, allowNotifications, openSystemPermissions,
                                                                { open(Detail.Capsule) }, opacity)
                                                            Detail.Capsule -> CapsulePage(prefs, setCapsule, allowNotifications, opacity)
                                                            Detail.IpSettings -> IpSettings(model, prefs, openLink, opacity)
                                                            Detail.Privacy -> {
                                                                PrivacyPage(opacity)
                                                                ActionRow("IP 检测设置", null, opacity) { open(Detail.IpSettings) }
                                                                ActionRow("通知权限", null, opacity, action = allowNotifications)
                                                            }
                                                            Detail.Diagnostics -> {
                                                                DiagnosticsPage(model, status, device, groups.sumOf { it.nodes.size }, opacity)
                                                                ActionRow("运行日志", "查看 VPN 启动阶段及异常", opacity,
                                                                    icon = R.drawable.ic_baseline_bug_report_24) { open(Detail.Logs) }
                                                            }
                                                            Detail.Update -> ReleasePage(openLink, opacity)
                                                            Detail.ConfigCheck -> ConfigurationCheckPage(model, opacity)
                                                            Detail.Power -> PowerPage(thermalStatus, reduceBlur, opacity)
                                                            Detail.About -> AboutPage({ open(Detail.Licenses) }, openLink, opacity)
                                                            Detail.Licenses -> LicensesPage(openLink, opacity)
                                                            Detail.Advanced -> AdvancedSettingsPage(model, opacity, { open(Detail.Apps) },
                                                                { open(Detail.Groups) }, { open(Detail.Nodes) }, { open(Detail.Rules) })
                                                            Detail.Groups -> GroupSettings(model, opacity)
                                                            Detail.Nodes -> NodeSettings(model, opacity)
                                                            Detail.Rules -> RuleSettings(model, opacity) { open(Detail.Assets) }
                                                            Detail.Assets -> RuleAssetsPage(model, opacity)
                                                            Detail.Data -> {
                                                                ActionRow("本地备份", "导出或恢复配置、规则及网络设置", opacity) { open(Detail.Backup) }
                                                                ActionRow("活动连接", "读取本机 Clash API 的连接快照", opacity) { open(Detail.Connections) }
                                                                StatsPage(status, usage, { model.clearHistory() }, opacity, model.network.rates)
                                                            }
                                                            Detail.Backup -> BackupPage(model, opacity)
                                                            Detail.Connections -> ActiveConnectionsPage(status, opacity)
                                                            Detail.Network -> NetworkDiagnosticsPage(model, device, latency, stunAddress, { open(Detail.NetworkSettings) }, opacity)
                                                            Detail.NetworkSettings -> NetworkProbeSettings(model, stunAddress, opacity)
                                                            Detail.Media -> MediaPage(model, opacity) { open(Detail.MediaSettings) }
                                                            Detail.MediaSettings -> MediaSettingsPage(opacity, allowNotifications)
                                                            Detail.Speed -> SpeedTestPage(model, opacity)
                                                            Detail.Apps, Detail.AppDetails, Detail.Logs -> Unit
                                                        }
                                                    }
                                                }
                                            }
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
            FloatingHeader(
                title = title, brand = detail == null && tab == Tab.Home,
                back = if (detail != null) ({ nav.popBackStack(); Unit }) else null,
                configuration = detail == null && tab == Tab.Config,
                configMenu = configMenu, switchTheme = switchTheme, scrolled = scrolled,
                backdrop = blurEnvironment.copy(source = chromeSource), modifier = Modifier.align(Alignment.TopCenter),
                maxContentWidth = if (detail == Detail.Apps) AppManagementWidth else 460.dp,
            )
            FloatingNavigation(lastTab, hideLabels, navHeight, labeledHeight, ::switchTab, blurEnvironment.copy(source = chromeSource),
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 16.dp).padding(bottom = NavigationBottomMargin))
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = pagePadding.calculateBottomPadding())) { data ->
                val shape = ContinuousCorners(16.dp)
                Snackbar(data,
                    modifier = Modifier.clip(shape).frostedSurface(
                        blurEnvironment.copy(source = wallpaperSource), BlurTarget.Other, colors.background, colors.inverseSurface, 1f,
                    ),
                    shape = shape, containerColor = Color.Transparent,
                )
            }
            }
            }
        }
    }
    CrashReportDialog()
}

@Composable
private fun NarrowPage(
    modifier: Modifier = Modifier,
    maxWidth: androidx.compose.ui.unit.Dp = 460.dp,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxSize().then(modifier)) { content() }
    }
}

@Composable
internal fun ScrollPage(content: @Composable ColumnScope.() -> Unit) {
    // Saveable so tab switches (NavHost saveState/restoreState) keep the
    // scroll position instead of recreating the page at the top.
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    Column(
        Modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 16.dp)
            .padding(LocalPagePadding.current).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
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
    if (LocalUiStyle.current.isGlass) {
        // Real liquid glass panel (Glasmio), same 16.dp padding rhythm.
        io.github.neoruaa.glasmio.glass.GlassSurface(
            modifier.fillMaxWidth(), shape = ContinuousCorners(28.dp),
            contentAlignment = Alignment.TopStart,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
        return
    }
    // One frosted panel for both styles: in Miuix mode the mapped Material
    // palette already carries the Miuix colors, so the panel keeps the app's
    // gaussian-blur surface and 16.dp padding instead of an opaque flat card.
    val shape = ContinuousCorners(28.dp)
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth().clip(shape)
            .frostedSurface(LocalBackdrop.current, LocalCardBlurTarget.current, colors.background, colors.surface, opacity),
        shape = shape,
        color = Color.Transparent,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/**
 * List-row surface: translucent solid fill, zero backdrop sampling.
 * Rows repeat (node list, settings rows, rule/group lists), and in the
 * glass styles every [Panel] row was a full liquid-glass sampling surface
 * re-blurring/refracting the wallpaper each frame while scrolling. The
 * sampled source is only the (already blurred) wallpaper, so a translucent
 * solid over it reads almost identically at no sampling cost. Big cards
 * keep real glass/frosted via [Panel]; chrome and menus keep theirs.
 */
@Composable
internal fun RowPanel(
    opacity: Float,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = ContinuousCorners(28.dp)
    val colors = MaterialTheme.colorScheme
    val alpha = if (LocalUiStyle.current.isGlass) opacity.coerceAtMost(.86f) else opacity
    Surface(
        modifier.fillMaxWidth(),
        shape = shape,
        color = colors.surface.copy(alpha = alpha),
        contentColor = colors.onSurface,
        border = if (alpha < 1f) BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .35f)) else null,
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
    test: () -> Unit, configure: () -> Unit, manageApps: () -> Unit, logs: () -> Unit,
    rates: StateFlow<TrafficRates>,
) {
    val colors = MaterialTheme.colorScheme
    Panel(opacity) {
        Supporting("当前网络 · ${device.label}")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ConnectionButton(status, large = true, onClick = toggle)
        }
        status.issue?.let { issue ->
            Text(issue, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.error, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = logs) { Text("查看运行日志") }
        }
    }
    val testShape = ContinuousCorners(28.dp)
    val testContent: @Composable () -> Unit = {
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
    if (LocalUiStyle.current.isGlass) {
        io.github.neoruaa.glasmio.glass.GlassSurface(
            Modifier.fillMaxWidth().glassElastic(),
            shape = testShape,
            onClick = { if (latency != Latency.Running) test() },
            contentAlignment = Alignment.TopStart,
        ) { testContent() }
    } else {
        Surface(onClick = test, enabled = latency != Latency.Running,
            modifier = Modifier.fillMaxWidth().clip(testShape)
                .frostedSurface(LocalBackdrop.current, LocalCardBlurTarget.current, colors.background, colors.surface, opacity),
            shape = testShape, color = Color.Transparent, contentColor = colors.onSurface) {
            testContent()
        }
    }
    RatePanels(rates, status.state.connected, opacity)
    val profile = group?.nodes?.firstOrNull { it.id == selected }
    ActionRow("当前配置", if (profile == null) "尚未选择配置" else "${group?.name.orEmpty()} · ${profile.name}", opacity, action = configure)
    ActionRow("智能应用管理", "应用识别与网络状态", opacity, action = manageApps)
    Panel(opacity) {
        Text("今日流量", fontWeight = FontWeight.SemiBold)
        MetricPair("下载流量", "上传流量", usage?.today?.downloaded?.let(::formatBytes) ?: "—",
            usage?.today?.uploaded?.let(::formatBytes) ?: "—")
    }
}

/**
 * The only place collecting the 1-2 s traffic-rate flow on the home page,
 * so a rate tick recomposes these two small readouts instead of the whole
 * page (and its glass surfaces).
 */
@Composable
private fun RatePanels(rates: StateFlow<TrafficRates>, connected: Boolean, opacity: Float) {
    val current by rates.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel(opacity, Modifier.weight(1f)) {
            Supporting("↓ 下载速率")
            AnimatedContent(if (connected) formatRate(current.download) else "—", label = "下载速率") {
                Text(it, style = MaterialTheme.typography.titleLarge)
            }
        }
        Panel(opacity, Modifier.weight(1f)) {
            Supporting("↑ 上传速率")
            AnimatedContent(if (connected) formatRate(current.upload) else "—", label = "上传速率") {
                Text(it, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
internal fun ActionRow(
    title: String,
    summary: String?,
    opacity: Float,
    icon: Int? = null,
    sharedRoute: String? = null,
    // List rows pass false: translucent solid, zero backdrop sampling
    // (see RowPanel). Standalone cards keep real glass/frosted.
    sampling: Boolean = true,
    action: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = ContinuousCorners(28.dp)
    val rowContent: @Composable () -> Unit = {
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
    if (sampling && LocalUiStyle.current.isGlass) {
        io.github.neoruaa.glasmio.glass.GlassSurface(
            Modifier.fillMaxWidth().destinationBounds(sharedRoute, shape).glassElastic(),
            shape = shape, onClick = action, contentAlignment = Alignment.TopStart,
        ) { rowContent() }
        return
    }
    val alpha = if (LocalUiStyle.current.isGlass) opacity.coerceAtMost(.86f) else opacity
    Surface(
        modifier = Modifier.fillMaxWidth().destinationBounds(sharedRoute, shape).clip(shape)
            .then(
                if (sampling) Modifier.frostedSurface(
                    LocalBackdrop.current, LocalCardBlurTarget.current, colors.background, colors.surface, opacity,
                ) else Modifier
            ),
        color = if (sampling) Color.Transparent else colors.surface.copy(alpha = alpha),
        shape = shape,
        contentColor = colors.onSurface,
        border = if (!sampling && alpha < 1f) BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .35f)) else null,
        onClick = action,
    ) { rowContent() }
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
private fun StatsPage(status: ConnectionStatus, usage: UsageSummary?, clear: () -> Unit, opacity: Float, rates: StateFlow<TrafficRates>) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Panel(opacity) {
        Text("实时速率", style = MaterialTheme.typography.titleMedium)
        val current by rates.collectAsStateWithLifecycle()
        MetricPair(
            "上传", "下载",
            if (status.state.connected) formatRate(current.upload) else "—",
            if (status.state.connected) formatRate(current.download) else "—",
        )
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
private fun ToolsPage(open: (Detail) -> Unit, opacity: Float) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 620.dp) 3 else 2
        val groups = listOf(
            "网络工具" to listOf(
                Detail.Ip to R.drawable.baseline_public_24,
                Detail.Speed to R.drawable.ic_baseline_speed_24,
                Detail.Network to R.drawable.ic_action_dns,
            ),
            "实用工具" to listOf(
                Detail.Media to R.drawable.ic_device_data_usage,
                Detail.Apps to R.drawable.ic_navigation_apps,
                Detail.Logs to R.drawable.ic_baseline_bug_report_24,
                Detail.ConfigCheck to R.drawable.ic_action_settings,
            ),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            groups.forEach { (title, tools) ->
                Text(title, Modifier.padding(start = 12.dp, top = 4.dp),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                tools.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (item, icon) ->
                            Box(Modifier.weight(1f)) {
                                ActionRow(item.title, null, opacity, icon, sharedRoute = item.name) { open(item) }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(open: (Detail) -> Unit, openLink: (String) -> Unit, opacity: Float) {
    fun item(page: Detail, icon: Int, summary: String? = null) =
        SettingsItem(page.title, icon, summary, sharedRoute = page.name) { open(page) }

    SettingsGroup("个性化", listOf(
        item(Detail.Appearance, R.drawable.ic_baseline_color_lens_24),
        item(Detail.Wallpaper, R.drawable.ic_image_photo),
        item(Detail.Blur, R.drawable.ic_baseline_texture_24),
        item(Detail.Navigation, R.drawable.baseline_widgets_24),
        item(Detail.Capsule, R.drawable.ic_communication_phonelink_ring),
    ), opacity)
    SettingsGroup("功能管理", listOf(
        item(Detail.Apps, R.drawable.ic_navigation_apps),
        item(Detail.IpSettings, R.drawable.baseline_public_24),
        item(Detail.MediaSettings, R.drawable.ic_baseline_download_24),
        item(Detail.NetworkSettings, R.drawable.ic_action_dns),
        item(Detail.Advanced, R.drawable.ic_action_settings),
        item(Detail.Data, R.drawable.ic_device_data_usage),
    ), opacity)
    SettingsGroup("系统与隐私", listOf(
        item(Detail.Privacy, R.drawable.ic_baseline_security_24),
        item(Detail.Diagnostics, R.drawable.ic_baseline_bug_report_24),
        item(Detail.Permissions, R.drawable.ic_baseline_vpn_key_24),
        item(Detail.Power, R.drawable.ic_device_data_usage),
    ), opacity)
    SettingsGroup("关于", listOf(
        item(Detail.About, R.drawable.ic_baseline_info_24, BuildConfig.VERSION_NAME),
        item(Detail.Update, R.drawable.ic_baseline_update_24),
        item(Detail.Licenses, R.drawable.ic_action_copyright),
        SettingsItem("第三方项目声明", R.drawable.ic_action_description) {
            openLink("https://github.com/yydxin/XenoBox/blob/v${BuildConfig.VERSION_NAME}/THIRD_PARTY_NOTICES.md")
        },
        SettingsItem("更新日志", R.drawable.ic_baseline_update_24) {
            openLink("https://github.com/yydxin/XenoBox/blob/v${BuildConfig.VERSION_NAME}/CHANGELOG.md")
        },
    ), opacity)
}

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
        Text("界面风格", style = MaterialTheme.typography.titleMedium)
        UiStyle.entries.forEach { style ->
            val glassLocked = style.isGlass && !glassSupported
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                    selected = prefs.uiStyle == style, role = Role.RadioButton, enabled = !glassLocked,
                ) {
                    model.appearance.update { it.copy(uiStyle = style) }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(prefs.uiStyle == style, onClick = null, enabled = !glassLocked)
                Spacer(Modifier.width(12.dp))
                Text(if (style == UiStyle.Miuix) "MIUI（Miuix）" else style.title)
                if (glassLocked) {
                    Spacer(Modifier.width(8.dp))
                    Text("需 Android 12+", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Supporting(when (prefs.uiStyle) {
            UiStyle.Miuix -> "MIUI 风格基于开源库 Miuix：整体换用 Miuix 配色，开关、滑杆、设置项与主按钮为 Miuix 组件；卡片与底部悬浮栏保留原有的高斯模糊磨砂效果。"
            UiStyle.LiquidMiuix -> "液态玻璃 + MIUI：配色与控件沿用 Miuix，卡片、设置分组与顶部/底部悬浮栏换成 Glasmio 的液态玻璃材质（需 Android 12 及以上）。"
            UiStyle.Glasmio -> "iOS 风格基于开源库 Glasmio：液态玻璃材质搭配 iOS 配色与字体，开关、滑杆为 Glasmio 控件；强调色可在本页的主题配色中自定义（需 Android 12 及以上）。"
            UiStyle.Material -> "默认风格：Material 3 Expressive，支持动态取色与壁纸配色。"
        })
        HorizontalDivider()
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
private fun BlurOptions(
    model: XenoViewModel, prefs: Preferences, settings: BlurSettings, supported: Boolean, wallpaperBlur: Boolean, opacity: Float,
) {
    val wall = settings[BlurTarget.Wallpaper]
    Panel(opacity) {
        SettingSwitch("全局高斯模糊", "暂停应用内高斯模糊和背景采样。", settings.enabled, onChange = { model.setBlurEnabled(it) })
        if (!supported) Supporting("此设备使用普通色面。实时高斯模糊需要 Android 12 和硬件加速。")
        Supporting("壁纸使用图像模糊。应用内组件采样自己的背景。系统悬浮灵动胶囊使用普通色面。")
        OutlinedButton(onClick = { model.resetBlur() }) { Text("恢复模糊默认值") }
    }
    BlurTarget.entries.forEach { target ->
        val area = settings[target]
        Panel(opacity) {
            SettingSwitch(target.label, null, area.enabled, settings.enabled, onChange = { model.setBlur(target, it) })
            PreferenceSlider("模糊强度", area.strength ?: prefs.blur, 0f..1f,
                settings.enabled && area.enabled && supported) { model.setBlurStrength(target, it) }
            PreferenceSlider("背景不透明度", area.opacity, .55f..1f,
                target == BlurTarget.Wallpaper || settings.enabled && area.enabled && supported) { model.setBlurOpacity(target, it) }
            if (target == BlurTarget.Wallpaper) {
                PreferenceSlider("壁纸亮度", prefs.brightness, .2f..1f, prefs.wallpaper != null) { brightness ->
                    model.appearance.update { it.copy(brightness = brightness) }
                }
                if (prefs.wallpaper != null) Box(Modifier.fillMaxWidth().height(88.dp)) {
                    Wallpaper(model.appearance, prefs, MaterialTheme.colorScheme.background,
                        Modifier.matchParentSize().clip(ContinuousCorners(14.dp)), wallpaperBlur, wall.opacity)
                }
            }
        }
    }
}

@Composable
private fun WallpaperPage(model: XenoViewModel, prefs: Preferences, opacity: Float, pick: () -> Unit, blurEnabled: Boolean, wallpaperOpacity: Float) {
    val busy by model.wallpaperBusy.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Panel(opacity) {
        Box(Modifier.fillMaxWidth().height(148.dp)) {
            Wallpaper(model.appearance, prefs, colors.surfaceContainer, Modifier.matchParentSize().clip(ContinuousCorners(18.dp)), blurEnabled, wallpaperOpacity)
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
            model.setBlurStrength(BlurTarget.Wallpaper, value)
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
    when (LocalUiStyle.current) {
        UiStyle.Miuix, UiStyle.LiquidMiuix -> {
            // Genuine Miuix slider, but in the app's own layout so spacing and
            // alignment stay identical to the default style.
            top.yukonga.miuix.kmp.basic.Slider(
                value, update, Modifier.semantics { contentDescription = label },
                enabled = enabled, valueRange = range,
            )
        }
        UiStyle.Glasmio -> {
            io.github.neoruaa.glasmio.ui.GlasmioSlider(
                value, update, Modifier.semantics { contentDescription = label },
                valueRange = range, enabled = enabled,
            )
        }
        else -> Slider(value, update, Modifier.semantics { contentDescription = label }, enabled = enabled, valueRange = range)
    }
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
        when (LocalUiStyle.current) {
            UiStyle.Miuix, UiStyle.LiquidMiuix -> {
                // Genuine Miuix switch in the app's own row layout: the MIUI look
                // without the preference row's extra full-bleed padding, which
                // made panels feel cramped and misaligned.
                top.yukonga.miuix.kmp.basic.Switch(
                    checked = checked, onCheckedChange = onChange, enabled = enabled,
                    modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = title },
                )
            }
            UiStyle.Glasmio -> {
                io.github.neoruaa.glasmio.ui.GlasmioSwitch(
                    checked = checked, onCheckedChange = onChange, enabled = enabled,
                    modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = title },
                )
            }
            else -> {
                Switch(checked, onChange, enabled = enabled, modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = title })
            }
        }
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
        status.issueSource?.let { Datum("来源", it) }
        status.issueAt?.let { time ->
            Datum("发生时间", DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(time)))
        }
        status.issueDetail?.takeIf(String::isNotBlank)?.let { Datum("脱敏错误详情", it) }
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
        ActionRow("XenoBox 项目", "GitHub", opacity) { open("https://github.com/yydxin/XenoBox") }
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
