package io.xenobox.android.ui

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import io.xenobox.android.data.AppearanceRepository
import io.xenobox.android.data.Preferences
import io.xenobox.android.data.ThemeMode
import io.xenobox.android.data.UiStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

internal val LocalUiStyle = staticCompositionLocalOf { UiStyle.Material }

private val Light = lightColorScheme(
    primary = Color(0xFF455E9A), onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E1FF), onPrimaryContainer = Color(0xFF20345E),
    surface = Color(0xFFE5E9F3), background = Color(0xFFF5F6FC),
    surfaceContainer = Color(0xFFE0E5F0), onSurface = Color(0xFF191C24),
    onBackground = Color(0xFF191C24), onSurfaceVariant = Color(0xFF454B5A),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB3C6FF), onPrimary = Color(0xFF20345E),
    primaryContainer = Color(0xFF343E58), onPrimaryContainer = Color(0xFFE3E5ED),
    surface = Color(0xFF222631), background = Color(0xFF13151B),
    surfaceContainer = Color(0xFF292E38), onSurface = Color(0xFFE3E5ED),
    onBackground = Color(0xFFE3E5ED), onSurfaceVariant = Color(0xFFC0C5D2),
)

private val ContinuousShapes = Shapes(
    extraSmall = ContinuousCorners(10.dp), small = ContinuousCorners(14.dp),
    medium = ContinuousCorners(22.dp), large = ContinuousCorners(28.dp), extraLarge = ContinuousCorners(32.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun XenoTheme(
    prefs: Preferences,
    onBarsChanged: (Boolean) -> Unit,
    manualColor: Int? = null,
    visualsActive: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = when (prefs.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    // Liquid-glass styles need API 31+; below that they fall back to the
    // closest non-glass style and no Glasmio code is ever composed.
    val style = when {
        prefs.uiStyle.isGlass && !glassSupported ->
            if (prefs.uiStyle == UiStyle.LiquidMiuix) UiStyle.Miuix else UiStyle.Material
        else -> prefs.uiStyle
    }
    if (style == UiStyle.Glasmio) {
        LaunchedEffect(dark) { onBarsChanged(dark) }
        val accent = manualColor?.let { Color(it) }
        val scheme = if (accent != null) {
            io.github.neoruaa.glasmio.core.glasmioColorScheme(dark, accent)
        } else {
            io.github.neoruaa.glasmio.core.glasmioColorScheme(dark)
        }
        io.github.neoruaa.glasmio.core.GlasmioTheme(isDark = dark, colorScheme = scheme) {
            MaterialExpressiveTheme(
                colorScheme = scheme,
                typography = io.github.neoruaa.glasmio.core.glasmioTypography(),
                shapes = ContinuousShapes,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides scheme.onBackground,
                    LocalVisualsActive provides visualsActive,
                    LocalWallpaperLoader provides rememberWallpaperLoader(),
                    LocalUiStyle provides UiStyle.Glasmio,
                    content = content,
                )
            }
        }
        return
    }
    if (style == UiStyle.Miuix || style == UiStyle.LiquidMiuix) {
        if (style == UiStyle.LiquidMiuix) {
            // Glass surfaces read Glasmio's color/appearance locals; without a
            // GlasmioTheme around them they fall back to a fixed light palette
            // regardless of dark mode.
            io.github.neoruaa.glasmio.core.GlasmioTheme(isDark = dark) {
                MiuixThemedContent(dark, style, visualsActive, onBarsChanged, content)
            }
        } else {
            MiuixThemedContent(dark, style, visualsActive, onBarsChanged, content)
        }
        return
    }
    val base = if (dark) Dark else Light
    val seed = prefs.wallpaperAccent.takeIf { prefs.wallpaperColor && prefs.wallpaper != null } ?: manualColor
    val colors = when {
        seed != null -> {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(seed, hsl)
            val saturation = hsl[1].coerceIn(0.2f, 0.55f)
            val primary = Color.hsl(hsl[0], saturation, if (dark) 0.76f else 0.27f)
            val container = Color.hsl(hsl[0], saturation * 0.7f, if (dark) 0.23f else 0.87f)
            base.copy(
                primary = primary,
                onPrimary = if (dark) Color(0xFF101713) else Color.White,
                primaryContainer = container,
                onPrimaryContainer = if (dark) Color.White else Color(0xFF101713),
            )
        }
        Build.VERSION.SDK_INT >= 31 && prefs.dynamicColor -> {
            val system = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            // Monet assigns the page and base surface the same tone. Cards use the elevated surface tone.
            system.copy(surface = system.surfaceContainerHigh, surfaceContainer = system.surfaceContainerHighest)
        }
        else -> base
    }
    val background by animateColorAsState(colors.background, tween(250), label = "主题背景")
    val surface by animateColorAsState(colors.surface, tween(250), label = "主题卡片")
    val chrome by animateColorAsState(colors.surfaceContainer, tween(250), label = "主题导航")
    val animatedColors = colors.copy(background = background, surface = surface, surfaceContainer = chrome)
    LaunchedEffect(dark) { onBarsChanged(dark) }
    MaterialExpressiveTheme(colorScheme = animatedColors, shapes = ContinuousShapes) {
        CompositionLocalProvider(
            LocalContentColor provides colors.onBackground,
            LocalVisualsActive provides visualsActive,
            LocalWallpaperLoader provides rememberWallpaperLoader(),
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiuixThemedContent(
    dark: Boolean,
    style: UiStyle,
    visualsActive: Boolean,
    onBarsChanged: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
        LaunchedEffect(dark) { onBarsChanged(dark) }
        MiuixTheme(colors = if (dark) miuixDarkColorScheme() else miuixLightColorScheme()) {
            val mc = MiuixTheme.colorScheme
            // Keep the remaining Material widgets on the Miuix palette so both
            // component families read as one MIUI-styled interface.
            val mapped = if (dark) darkColorScheme(
                primary = mc.primary, onPrimary = mc.onPrimary,
                primaryContainer = mc.primaryContainer, onPrimaryContainer = mc.onPrimaryContainer,
                background = mc.background, onBackground = mc.onBackground,
                surface = mc.surface, onSurface = mc.onSurface,
                surfaceVariant = mc.surfaceVariant, onSurfaceVariant = mc.onSurfaceVariantSummary,
                surfaceContainerLowest = mc.surface, surfaceContainerLow = mc.surfaceContainer,
                surfaceContainer = mc.surfaceContainer, surfaceContainerHigh = mc.surfaceContainerHigh,
                surfaceContainerHighest = mc.surfaceContainerHighest,
                error = mc.error, onError = mc.onError,
                outline = mc.dividerLine, outlineVariant = mc.dividerLine, scrim = mc.windowDimming,
            ) else lightColorScheme(
                primary = mc.primary, onPrimary = mc.onPrimary,
                primaryContainer = mc.primaryContainer, onPrimaryContainer = mc.onPrimaryContainer,
                background = mc.background, onBackground = mc.onBackground,
                surface = mc.surface, onSurface = mc.onSurface,
                surfaceVariant = mc.surfaceVariant, onSurfaceVariant = mc.onSurfaceVariantSummary,
                surfaceContainerLowest = mc.surface, surfaceContainerLow = mc.surfaceContainer,
                surfaceContainer = mc.surfaceContainer, surfaceContainerHigh = mc.surfaceContainerHigh,
                surfaceContainerHighest = mc.surfaceContainerHighest,
                error = mc.error, onError = mc.onError,
                outline = mc.dividerLine, outlineVariant = mc.dividerLine, scrim = mc.windowDimming,
            )
            MaterialExpressiveTheme(colorScheme = mapped, shapes = ContinuousShapes) {
                CompositionLocalProvider(
                    LocalContentColor provides mapped.onBackground,
                    LocalVisualsActive provides visualsActive,
                    LocalWallpaperLoader provides rememberWallpaperLoader(),
                    LocalUiStyle provides style,
                    content = content,
                )
            }
        }
}

private val LocalWallpaperLoader = staticCompositionLocalOf<ImageLoader?> { null }

@Composable
private fun rememberWallpaperLoader(): ImageLoader {
    val context = LocalContext.current.applicationContext
    val loader = remember(context) {
        ImageLoader.Builder(context).components {
            if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
        }.build()
    }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    return loader
}

@Composable
fun Wallpaper(
    repository: AppearanceRepository,
    prefs: Preferences,
    background: Color,
    modifier: Modifier = Modifier,
    blurEnabled: Boolean = true,
    imageOpacity: Float = 1f,
) {
    if (!LocalVisualsActive.current) {
        Box(modifier.background(background))
        return
    }
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val loader = LocalWallpaperLoader.current ?: rememberWallpaperLoader()
    val radius by animateFloatAsState(prefs.blur * 26f, tween(240), label = "壁纸模糊")
    val filter = remember(prefs.brightness) {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(prefs.brightness, prefs.brightness, prefs.brightness, 1f) })
    }
    Crossfade(prefs.wallpaper, modifier.background(background), animationSpec = tween(280), label = "壁纸切换") { filename ->
        if (filename != null) {
            val request = remember(filename, owner) {
                ImageRequest.Builder(context).data(repository.wallpaperFile(filename))
                    .lifecycle(owner.lifecycle).build()
            }
            AsyncImage(request, null, imageLoader = loader, contentScale = ContentScale.Crop,
                colorFilter = filter, modifier = Modifier.fillMaxSize().graphicsLayer {
                    alpha = imageOpacity
                    if (Build.VERSION.SDK_INT >= 31) {
                        val pixels = radius.dp.toPx()
                        renderEffect = if (blurEnabled && pixels > .2f) BlurEffect(pixels, pixels, TileMode.Clamp) else null
                    }
                })
        } else Box(Modifier.fillMaxSize())
    }
}
