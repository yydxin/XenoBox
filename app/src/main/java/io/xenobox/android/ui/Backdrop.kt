package io.xenobox.android.ui

import android.app.ActivityManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import io.xenobox.android.data.BlurSettings
import io.xenobox.android.data.BlurTarget

internal val LocalPagePadding = staticCompositionLocalOf { PaddingValues() }
internal val LocalVisualsActive = compositionLocalOf { true }
internal val LocalCardBlurTarget = compositionLocalOf { BlurTarget.Card }

internal data class BackdropSettings(val source: HazeState?, val settings: BlurSettings, val limit: Dp) {
    fun radius(target: BlurTarget): Dp {
        val area = settings[target]
        return if (settings.enabled && area.enabled) limit * (area.strength ?: 1f) else 0.dp
    }
}

internal val LocalBackdrop = compositionLocalOf { BackdropSettings(null, BlurSettings(), 0.dp) }

@Composable
internal fun backdropRadius(): Dp {
    if (Build.VERSION.SDK_INT < 31 || !LocalView.current.isHardwareAccelerated) return 0.dp
    val context = LocalContext.current
    val lowMemoryDevice = remember(context) {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    }
    return if (lowMemoryDevice) 10.dp else 24.dp
}

internal fun Modifier.recordBackdrop(source: HazeState?) =
    if (source == null) this else hazeSource(source)

internal fun Modifier.blurBackground(source: HazeState?, radius: Dp, base: Color, tint: Color): Modifier {
    if (source == null || radius <= 0.dp) return background(tint)
    return hazeEffect(source, HazeStyle(backgroundColor = base, tint = HazeTint(tint), blurRadius = radius, noiseFactor = 0f))
}

internal fun Modifier.frostedSurface(
    backdrop: BackdropSettings,
    target: BlurTarget,
    base: Color,
    tint: Color,
    fallbackOpacity: Float,
): Modifier {
    val radius = backdrop.radius(target)
    val opacity = if (backdrop.source == null || radius <= 0.dp) fallbackOpacity else backdrop.settings[target].opacity
    return blurBackground(backdrop.source, radius, base, tint.copy(alpha = opacity))
}
