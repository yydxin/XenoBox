package io.xenobox.android.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Animatable
import android.os.Build
import android.widget.ImageView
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import io.xenobox.android.data.AppearanceRepository
import io.xenobox.android.data.Preferences
import io.xenobox.android.data.ThemeMode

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
fun XenoTheme(prefs: Preferences, onBarsChanged: (Boolean) -> Unit, manualColor: Int? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = when (prefs.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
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
    LaunchedEffect(dark) { onBarsChanged(dark) }
    MaterialExpressiveTheme(colorScheme = colors, shapes = ContinuousShapes) {
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}

@Composable
fun Wallpaper(
    repository: AppearanceRepository,
    prefs: Preferences,
    background: Color,
    modifier: Modifier = Modifier,
) {
    val name = prefs.wallpaper
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val loader = remember(context.applicationContext) {
        ImageLoader.Builder(context.applicationContext).components {
            if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
        }.build()
    }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }

    Box(modifier.background(background)) {
        if (name == null) return@Box
        val filter = remember(prefs.brightness) {
            val value = prefs.brightness
            ColorMatrixColorFilter(ColorMatrix().apply { setScale(value, value, value, 1f) })
        }
        key(name, lifecycle) {
            val target = remember { ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP } }
            DisposableEffect(target, name, lifecycle) {
                fun updateAnimation() {
                    val animation = target.drawable as? Animatable ?: return
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) animation.start()
                    else animation.stop()
                }
                val observer = LifecycleEventObserver { _, _ -> updateAnimation() }
                lifecycle.addObserver(observer)
                val request = ImageRequest.Builder(context)
                    .data(repository.wallpaperFile(name))
                    .size(1080, 1920)
                    .target { drawable ->
                        target.setImageDrawable(drawable)
                        updateAnimation()
                    }
                    .build()
                val pending = loader.enqueue(request)
                onDispose {
                    pending.dispose()
                    lifecycle.removeObserver(observer)
                    (target.drawable as? Animatable)?.stop()
                    target.setImageDrawable(null)
                }
            }
            AndroidView(factory = { target }, modifier = Modifier.fillMaxSize(), update = { image ->
                image.colorFilter = filter
                if (Build.VERSION.SDK_INT >= 31) {
                    val radius = prefs.blur * 32f * image.resources.displayMetrics.density
                    image.setRenderEffect(
                        if (radius > 0f) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                        else null
                    )
                }
            })
        }
    }
}
