package io.xenobox.android.ui

import android.os.Build
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import io.xenobox.android.data.*
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private enum class Tab(val title: String, val icon: ImageVector) {
    Home("主页", Icons.Default.Home), Config("配置", Icons.Default.List),
    Stats("统计", Icons.Default.DateRange), Settings("设置", Icons.Default.Settings)
}

private enum class Detail(val title: String) {
    Ip("IP 质量检测"), Wallpaper("自定义壁纸"), Appearance("外观与主题"), Capsule("灵动胶囊"),
    Apps("应用管理"), IpSettings("IP 检测设置"), Privacy("数据与隐私"), Diagnostics("日志与诊断"),
    About("关于 XenoBox"), Licenses("开源许可证")
}

@Composable
fun XenoApp(
    model: XenoViewModel,
    toggleConnection: () -> Unit,
    setCapsule: (Boolean) -> Unit,
    allowNotifications: () -> Unit,
    pickPhoto: () -> Unit,
    openAdvanced: () -> Unit,
    openLink: (String) -> Unit,
    onBarsChanged: (Boolean) -> Unit,
) {
    val prefs by model.appearance.state.collectAsStateWithLifecycle()
    val status by model.network.status.collectAsStateWithLifecycle()
    val profiles by model.profiles.collectAsStateWithLifecycle()
    val usage by model.usage.collectAsStateWithLifecycle()
    val device by model.device.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var detail by rememberSaveable { mutableStateOf<Detail?>(null) }
    val snackbar = remember { SnackbarHostState() }

    fun goBack() {
        if (detail == Detail.Ip) model.cancelLookup()
        if (detail != null) detail = null else tab = Tab.Home
    }

    BackHandler(detail != null || tab != Tab.Home, onBack = ::goBack)
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            model.dismissMessage()
        }
    }

    XenoTheme(prefs, onBarsChanged) {
        val colors = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(colors.background)) {
            Wallpaper(model.appearance, prefs, colors.background, Modifier.matchParentSize())
            if (prefs.wallpaper != null) {
                Box(Modifier.matchParentSize().background(colors.background.copy(alpha = 0.32f)))
            }
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    if (detail != null) {
                        DetailBar(detail?.title.orEmpty(), ::goBack)
                    }
                },
                bottomBar = { if (detail == null) FloatingNavigation(tab) { tab = it } },
                snackbarHost = { SnackbarHost(snackbar) },
            ) { insets ->
                val area = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)
                val opacity = if (prefs.wallpaper != null) prefs.opacity.coerceIn(0.78f, 1f) else 1f
                if (detail == Detail.Apps) {
                    AppsPage(model, device, area, opacity)
                } else {
                    val scroll = rememberScrollState()
                    val screenKey = detail?.name ?: tab.name
                    LaunchedEffect(screenKey) { scroll.scrollTo(0) }
                    Column(
                        area.verticalScroll(scroll).widthIn(max = 780.dp)
                            .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (detail) {
                            Detail.Ip -> IpPage(model, prefs, opacity)
                            Detail.Wallpaper -> WallpaperPage(model, prefs, opacity, pickPhoto)
                            Detail.Appearance -> AppearancePage(model, prefs, opacity)
                            Detail.Capsule -> CapsulePage(prefs, setCapsule, allowNotifications, opacity)
                            Detail.IpSettings -> IpSettings(model, prefs, openLink, opacity)
                            Detail.Privacy -> PrivacyPage(opacity)
                            Detail.Diagnostics -> DiagnosticsPage(model, status, device, profiles?.size, opacity)
                            Detail.About -> AboutPage({ detail = Detail.Licenses }, openLink, opacity)
                            Detail.Licenses -> LicensesPage(openLink, opacity)
                            Detail.Apps -> Unit
                            null -> when (tab) {
                                Tab.Home -> HomePage(
                                    status, profiles?.firstOrNull { it.selected }, usage, device, opacity,
                                    toggleConnection, { detail = Detail.Ip }, { tab = Tab.Config },
                                )
                                Tab.Config -> ProfilesPage(model, profiles, status, openAdvanced, opacity)
                                Tab.Stats -> StatsPage(status, usage, { model.clearHistory() }, opacity)
                                Tab.Settings -> SettingsPage({ detail = it }, opacity)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun FloatingNavigation(selected: Tab, onSelect: (Tab) -> Unit) {
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        ).padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = 5.dp,
        ) {
            Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selected,
                        onClick = { onSelect(tab) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.title) },
                        modifier = Modifier.heightIn(min = 60.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Title(value: String) {
    Text(value, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
}

@Composable
private fun Panel(
    opacity: Float,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Supporting(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomePage(
    status: ConnectionStatus,
    profile: ProfileSummary?,
    usage: UsageSummary?,
    device: DeviceNetwork,
    opacity: Float,
    toggle: () -> Unit,
    ip: () -> Unit,
    configure: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(painterResource(R.drawable.xeno_mark), null, Modifier.size(40.dp))
        Title("XenoBox")
    }
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (status.state.connected) colors.primaryContainer else colors.surfaceContainer,
        label = "连接状态颜色",
    )
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = background,
        contentColor = if (status.state.connected) colors.onPrimaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Supporting(device.label)
            AnimatedContent(status.label, label = "连接状态") { label ->
                Text(label, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            }
            status.issue?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodyMedium) }
            Button(
                onClick = toggle,
                modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                shapes = ButtonDefaults.shapes(),
                enabled = status.state != BaseService.State.Stopping,
            ) {
                Text(if (status.state.canStop) "断开连接" else "启动连接", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    ActionRow("IP 质量检测", "查看公网地址、网络归属与信誉数据", opacity, ip)
    Panel(opacity) {
        Text("实时速率", style = MaterialTheme.typography.titleMedium)
        MetricPair("上传", "下载", rate(status.uploadRate, status), rate(status.downloadRate, status))
    }
    Panel(opacity) {
        Text("当前配置", style = MaterialTheme.typography.titleMedium)
        Text(status.profile ?: profile?.name ?: "尚未选择配置")
        profile?.let { Supporting(it.type) }
        TextButton(onClick = configure) { Text("管理配置") }
    }
    Panel(opacity) {
        Text("今日流量", style = MaterialTheme.typography.titleMedium)
        MetricPair("上传", "下载", usage?.today?.uploaded?.let(::formatBytes) ?: "—", usage?.today?.downloaded?.let(::formatBytes) ?: "—")
    }
}

@Composable
private fun ActionRow(title: String, summary: String?, opacity: Float, action: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 1.dp,
        onClick = action,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun ProfilesPage(model: XenoViewModel, profiles: List<ProfileSummary>?, status: ConnectionStatus, advanced: () -> Unit, opacity: Float) {
    var importing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val working by model.importing.collectAsStateWithLifecycle()
    Title("配置")
    if (status.state.started) Supporting("连接运行时，断开后可切换配置。")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { importing = true }, enabled = !working) { Text(if (working) "导入中" else "粘贴导入") }
        OutlinedButton(onClick = advanced) { Text("高级配置") }
    }
    when {
        profiles == null -> Supporting("正在读取配置…")
        profiles.isEmpty() -> Panel(opacity) {
            Text("尚无网络配置")
            Supporting("粘贴已有配置链接，或使用高级配置创建配置、管理订阅和路由规则。")
        }
        else -> profiles.forEach { profile ->
            key(profile.id) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
                ) {
                    Row(
                        modifier = Modifier.selectable(
                            selected = profile.selected, enabled = !status.state.started, role = Role.RadioButton,
                            onClick = { model.selectProfile(profile.id) },
                        ).padding(horizontal = 14.dp, vertical = 8.dp).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(profile.selected, onClick = null, enabled = !status.state.started)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(profile.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Supporting(profile.type)
                        }
                    }
                }
            }
        }
    }
    if (importing) AlertDialog(
        onDismissRequest = { importing = false; text = "" },
        title = { Text("导入网络配置") },
        text = {
            OutlinedTextField(text, { if (it.length <= 256_000) text = it }, label = { Text("配置链接或内容") }, minLines = 3)
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                model.importProfiles(text)
                text = ""
                importing = false
            }) { Text("导入") }
        },
        dismissButton = { TextButton(onClick = { importing = false; text = "" }) { Text("取消") } },
    )
}

@Composable
private fun StatsPage(status: ConnectionStatus, usage: UsageSummary?, clear: () -> Unit, opacity: Float) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Title("统计")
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
        confirmButton = { TextButton(onClick = { confirm = false; clear() }) { Text("清除") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
    )
}

@Composable
private fun SettingsPage(open: (Detail) -> Unit, opacity: Float) {
    Title("设置")
    listOf(
        Detail.Appearance, Detail.Wallpaper, Detail.Capsule, Detail.Apps, Detail.IpSettings,
        Detail.Privacy, Detail.Diagnostics, Detail.About, Detail.Licenses,
    ).forEach { item -> ActionRow(item.title, null, opacity) { open(item) } }
}

private fun rate(value: Long, status: ConnectionStatus) = if (status.state.connected) formatRate(value) else "—"

fun formatRate(value: Long): String = "${formatBytes(value)}/s"

private fun formatBytes(value: Long): String {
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
private fun WallpaperPage(model: XenoViewModel, prefs: Preferences, opacity: Float, pick: () -> Unit) {
    val busy by model.wallpaperBusy.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Panel(opacity) {
        Box(Modifier.fillMaxWidth().height(148.dp)) {
            Wallpaper(model.appearance, prefs, colors.surfaceContainer, Modifier.matchParentSize())
            Surface(
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                color = colors.surface.copy(alpha = opacity),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("实时预览", Modifier.padding(12.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = pick, enabled = !busy) { Text(if (busy) "正在读取" else "选择图片") }
            OutlinedButton(onClick = model::resetWallpaper, enabled = prefs.wallpaper != null && !busy) { Text("恢复默认") }
        }
        Supporting("支持静态图片与 GIF。选中的图片仅保存到应用内部。")
    }
    Panel(opacity) {
        PreferenceSlider("壁纸模糊", prefs.blur, 0f..1f, prefs.wallpaper != null && Build.VERSION.SDK_INT >= 31) { value ->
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
private fun SettingSwitch(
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
        TextButton(onClick = allowNotifications) { Text("通知权限") }
    }
}

@Composable
private fun AppsPage(model: XenoViewModel, device: DeviceNetwork, modifier: Modifier, opacity: Float) {
    val apps by model.applications.collectAsStateWithLifecycle()
    val routing by model.routing.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<ManagedApp?>(null) }
    LaunchedEffect(Unit) { model.loadApplications() }
    val results = remember(apps, query) {
        apps.orEmpty().filter { it.name.contains(query, true) || it.packageName.contains(query, true) }
    }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Panel(opacity) {
                Supporting("当前网络 · ${device.label}")
                SettingSwitch("启用应用级 VPN 路由", "更改将在下次建立 VPN 时生效。", routing.enabled) { enabled ->
                    model.changeRouting { it.copy(enabled = enabled) }
                }
                SettingSwitch(
                    "排除选中的应用",
                    if (routing.exclude) "所选应用直接使用系统网络。" else "仅所选应用及 XenoBox 使用 VPN。",
                    routing.exclude, routing.enabled,
                ) { exclude -> model.changeRouting { it.copy(exclude = exclude) } }
                Text("已选 ${routing.packages.size} 个应用", style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("搜索应用或包名") }, singleLine = true)
        }
        if (results.isEmpty()) item { Supporting(if (apps == null) "正在读取应用…" else "找不到匹配的可见应用。") }
        items(results, key = { it.packageName }) { entry ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
                shape = RoundedCornerShape(18.dp),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AndroidView(
                        factory = { ImageView(it) },
                        modifier = Modifier.size(36.dp),
                        update = { it.setImageDrawable(entry.icon) },
                    )
                    Column(
                        Modifier.weight(1f).clickable { editing = entry }.padding(horizontal = 12.dp),
                    ) {
                        Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Supporting("${entry.category.title} · ${if (entry.customCategory) "已确认" else "系统分类"}")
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
    val current = editing
    if (current != null) AlertDialog(
        onDismissRequest = { editing = null },
        title = { Text(current.name) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Supporting(current.packageName)
                AppCategory.entries.forEach { category ->
                    TextButton(onClick = { model.categorize(current.packageName, category); editing = null }) {
                        Text(category.title)
                    }
                }
                TextButton(onClick = { model.categorize(current.packageName, null); editing = null }) { Text("恢复系统分类") }
            }
        },
        confirmButton = { TextButton(onClick = { editing = null }) { Text("关闭") } },
    )
}

@Composable
private fun IpPage(model: XenoViewModel, prefs: Preferences, opacity: Float) {
    val running by model.ipRunning.collectAsStateWithLifecycle()
    val report by model.report.collectAsStateWithLifecycle()
    var key by remember { mutableStateOf("") }
    Panel(opacity) {
        Supporting("检测时向 ipify 发送公网地址查询，并向 IPWhois 查询检测到的地址。检测结果在当前应用会话内显示。")
        if (prefs.reputation) {
            OutlinedTextField(
                key, { key = it.trim().take(128) }, Modifier.fillMaxWidth(),
                label = { Text("AbuseIPDB API 密钥（可选）") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Supporting("填写密钥后，AbuseIPDB 将收到该密钥和查询地址。密钥只用于这次检测。")
        }
        if (running) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = { model.cancelLookup() }) { Text("取消检测") }
        } else Button(onClick = {
            model.lookupIp(key.takeIf { prefs.reputation && it.isNotBlank() })
            key = ""
        }) { Text("开始检测") }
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
                null -> Supporting("开启信誉查询并提供自己的 AbuseIPDB API 密钥后可获取报告。")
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
    Panel(opacity) {
        SettingSwitch("可选信誉查询", "默认通过 ipify 和 IPWhois 查询。开启后，可使用自己的 AbuseIPDB 密钥。", prefs.reputation) { enabled ->
            model.appearance.update { it.copy(reputation = enabled) }
        }
        TextButton(onClick = { open("https://www.ipify.org/") }) { Text("ipify 数据接口") }
        TextButton(onClick = { open("https://ipwhois.io/terms") }) { Text("IPWhois 使用条款") }
        TextButton(onClick = { open("https://www.abuseipdb.com/legal") }) { Text("AbuseIPDB 使用条款") }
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
            Image(painterResource(R.drawable.xeno_mark), null, Modifier.size(46.dp))
            Text("XenoBox ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.headlineSmall)
        }
        Supporting("免费、开源的 Android 网络管理工具。XenoBox 是基于 NekoBox for Android 和 SagerNet 的独立项目。")
        ActionRow("上游源码", "MatsuriDayo/NekoBoxForAndroid", opacity) { open("https://github.com/MatsuriDayo/NekoBoxForAndroid") }
        ActionRow("开源许可证", "GPL-3.0-or-later", opacity, licenses)
    }
}

@Composable
private fun LicensesPage(open: (String) -> Unit, opacity: Float) {
    Panel(opacity) {
        Text("GPL-3.0-or-later", style = MaterialTheme.typography.titleMedium)
        Supporting("原 SagerNet 项目版权 © 2021 nekohasekai。NekoBox for Android、sing-box 与 libneko 保留各自的作者署名与授权。")
        TextButton(onClick = { open("https://www.gnu.org/licenses/gpl-3.0.html") }) { Text("GNU GPL v3 全文") }
        TextButton(onClick = { open("https://github.com/SagerNet/SagerNet/graphs/contributors") }) { Text("SagerNet 贡献者") }
        TextButton(onClick = { open("https://github.com/MatsuriDayo/NekoBoxForAndroid/graphs/contributors") }) { Text("NekoBox 贡献者") }
        TextButton(onClick = { open("https://github.com/MatsuriDayo/sing-box") }) { Text("sing-box 源码及许可证") }
        TextButton(onClick = { open("https://github.com/MatsuriDayo/libneko") }) { Text("libneko 源码及许可证") }
    }
}
