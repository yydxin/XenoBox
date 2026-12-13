package io.xenobox.android.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.nekohasekai.sagernet.R
import io.xenobox.android.XenoViewModel
import io.xenobox.android.data.BlurTarget
import io.xenobox.android.data.BlurSettings
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.ui.graphics.Color
import io.xenobox.android.data.Preferences
import io.xenobox.android.data.UiStyle

internal data class SettingsItem(
    val title: String,
    @DrawableRes val icon: Int,
    val summary: String? = null,
    val sharedRoute: String? = null,
    val action: () -> Unit,
)

@Composable
internal fun SettingsGroup(title: String, items: List<SettingsItem>, opacity: Float) {
    val uiStyle = LocalUiStyle.current
    if (uiStyle == UiStyle.Miuix || uiStyle == UiStyle.LiquidMiuix) {
        // Miuix title and preference rows. Default MIUI keeps the app's frosted
        // surface; the liquid-glass variant swaps it for a real Glasmio glass
        // surface while every row and control stays Miuix.
        val colors = MaterialTheme.colorScheme
        val shape = ContinuousCorners(24.dp)
        val rows: @Composable () -> Unit = {
            Column {
                items.forEach { item ->
                    top.yukonga.miuix.kmp.preference.ArrowPreference(
                        title = item.title,
                        summary = item.summary,
                        startAction = {
                            Icon(painterResource(item.icon), null, Modifier.size(20.dp),
                                tint = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.primary)
                        },
                        onClick = item.action,
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            top.yukonga.miuix.kmp.basic.SmallTitle(title)
            if (uiStyle == UiStyle.LiquidMiuix) {
                io.github.neoruaa.glasmio.glass.GlassSurface(Modifier.fillMaxWidth(), shape = shape,
                    contentAlignment = Alignment.TopStart) { rows() }
            } else {
                Surface(
                    shape = shape, color = Color.Transparent, contentColor = colors.onSurface,
                    modifier = Modifier.fillMaxWidth().clip(shape)
                        .frostedSurface(LocalBackdrop.current, BlurTarget.Settings, colors.background, colors.surfaceContainer, opacity),
                ) { rows() }
            }
        }
        return
    }
    if (uiStyle == UiStyle.Glasmio) {
        // iOS-style grouped list on a liquid glass surface.
        val colors = MaterialTheme.colorScheme
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            io.github.neoruaa.glasmio.glass.GlassSurface(Modifier.fillMaxWidth(), shape = ContinuousCorners(24.dp),
                contentAlignment = Alignment.TopStart) {
                Column {
                    items.forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().clickable { item.action() }.heightIn(min = 50.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(item.icon), null, Modifier.size(20.dp), tint = colors.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium)
                                item.summary?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                }
                            }
                            Text("›", style = MaterialTheme.typography.headlineSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            color = colors.primary, style = MaterialTheme.typography.labelLarge)
        items.forEachIndexed { index, item ->
            val top = CornerSize(if (index == 0) 24.dp else 7.dp)
            val bottom = CornerSize(if (index == items.lastIndex) 24.dp else 7.dp)
            val shape = ContinuousCorners(7.dp).copy(top, top, bottom, bottom)
            val interactions = remember { MutableInteractionSource() }
            val pressed by interactions.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed) .89f else 1f,
                spring(dampingRatio = .66f, stiffness = 490f), label = "设置项按压")
            // Settings rows are list rows: translucent solid, zero backdrop
            // sampling. This page alone had ~20 frosted surfaces composed
            // (ScrollPage is a plain Column, off-screen rows included).
            // Miuix/Glasmio groups above already share one surface per group.
            Surface(shape = shape, color = colors.surfaceContainer.copy(alpha = opacity),
                contentColor = colors.onSurface,
                border = if (opacity < 1f) BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .35f)) else null,
                modifier = Modifier.fillMaxWidth().destinationBounds(item.sharedRoute, shape).clip(shape)) {
                Row(
                    Modifier.clip(shape).clickable(interactions, ripple(), onClick = item.action)
                        .heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(item.icon), null, Modifier.size(20.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.bodyLarge)
                        item.summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
                    }
                    Text(if (rtl) "‹" else "›", style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurfaceVariant, modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
                }
            }
        }
    }
}

@Composable
internal fun NavigationOptions(
    model: XenoViewModel,
    prefs: Preferences,
    hideLabels: Boolean,
    settings: BlurSettings,
    blurWallpaper: Boolean,
    limit: Dp,
    navHeight: Dp,
    labeledHeight: Dp,
    opacity: Float,
) {
    val source = rememberHazeState()
    val backdrop = BackdropSettings(source, settings, limit)
    val preview = backdrop.copy(source = source.takeIf { backdrop.radius(BlurTarget.Navigation) > 0.dp })
    val blurNavigation = settings[BlurTarget.Navigation].enabled
    var selection by rememberSaveable { mutableStateOf(Tab.Settings) }
    Panel(opacity) {
        SettingSwitch("隐藏导航栏文字", null, hideLabels, onChange = { model.setHideNavigationLabels(it) })
        SettingSwitch(BlurTarget.Navigation.label, null, blurNavigation, settings.enabled && limit > 0.dp) {
            model.setBlur(BlurTarget.Navigation, it)
        }
        if (limit <= 0.dp) Supporting("实时背景模糊需要 Android 12 及以上版本和硬件加速。")
    }
    Panel(opacity) {
        Text("实时预览", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Box(Modifier.fillMaxWidth().clip(ContinuousCorners(20.dp)), contentAlignment = Alignment.Center) {
            Wallpaper(model.appearance, prefs, MaterialTheme.colorScheme.surfaceVariant, Modifier.matchParentSize()
                .recordBackdrop(preview.source), blurWallpaper, settings[BlurTarget.Wallpaper].opacity)
            FloatingNavigation(selection, hideLabels, navHeight, labeledHeight, { selection = it }, preview,
                Modifier.padding(10.dp), preview = true)
        }
    }
}

@Composable
internal fun PermissionsPage(
    prefs: Preferences,
    allowNotifications: () -> Unit,
    openSystemPermissions: () -> Unit,
    openCapsule: () -> Unit,
    opacity: Float,
) {
    SettingsGroup("应用权限", listOf(
        SettingsItem("通知权限", R.drawable.ic_baseline_info_24, action = allowNotifications),
        SettingsItem("悬浮窗权限", R.drawable.ic_communication_phonelink_ring,
            if (prefs.capsule) "已启用桌面胶囊" else "在灵动胶囊中管理", action = openCapsule),
        SettingsItem("Android 应用设置", R.drawable.ic_action_settings, action = openSystemPermissions),
    ), opacity)
    Supporting("VPN 权限由 Android 在首次连接时确认。")
}
