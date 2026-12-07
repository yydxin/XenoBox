package io.xenobox.android.ui

import android.os.Build
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.glassBackdropSource
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.xenobox.android.data.UiStyle

/**
 * Glasmio's liquid glass needs Android 12 (API 31) or newer; its libraries
 * declare minSdk 31 while the app keeps minSdk 23. Every entry into Glasmio
 * code is gated behind [isGlass] + [glassSupported] so the classes are only
 * ever loaded on supported devices, and XenoTheme falls back to a non-glass
 * style below API 31.
 */
internal val UiStyle.isGlass: Boolean
    get() = this == UiStyle.Glasmio || this == UiStyle.LiquidMiuix

internal val glassSupported: Boolean
    get() = Build.VERSION.SDK_INT >= 31

@Composable
internal fun rememberGlassBackdrop(active: Boolean): LayerBackdrop? =
    if (active) rememberLayerBackdrop() else null

/**
 * Marks the wallpaper layer as the sampling source for liquid glass. The
 * position tracking half is essential: without it the backdrop never learns
 * where the layer sits, sampling silently returns nothing, and glass
 * surfaces fall back to a flat dark material (the black header capsules in
 * the 0.2.10 device screenshots). Glasmio's own BackdropHost always applies
 * both modifiers together.
 */
internal fun Modifier.glassSource(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) {
        glassBackdropSource(backdrop).trackBackdropPosition(backdrop)
    } else {
        this
    }

/** Provides the recorded backdrop to every glass surface in [content]. */
@Composable
internal fun BoxScope.GlassProvider(
    backdrop: LayerBackdrop?,
    content: @Composable BoxScope.() -> Unit,
) {
    if (backdrop != null) {
        GlasmioBackdropProvider(backdrop) { content() }
    } else {
        content()
    }
}
