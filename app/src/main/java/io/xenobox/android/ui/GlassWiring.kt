package io.xenobox.android.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.glassBackdropSource
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.xenobox.android.data.UiStyle
import kotlinx.coroutines.launch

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
 * Marks a layer as a sampling source for liquid glass. The position
 * tracking half is essential: without it the backdrop never learns where
 * the layer sits, sampling silently returns nothing, and glass surfaces
 * fall back to a flat dark material. Glasmio's own BackdropHost always
 * applies both modifiers together.
 */
internal fun Modifier.glassSource(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) {
        glassBackdropSource(backdrop).trackBackdropPosition(backdrop)
    } else {
        this
    }

/**
 * Backdrop recorded from the wallpaper + page content layer, sampled by
 * the floating chrome (header / navigation capsules) so the bars blur and
 * refract whatever actually scrolls beneath them. Page surfaces keep
 * using the wallpaper-only [LocalGlassBackdrop] so they never sample
 * themselves.
 */
internal val LocalChromeGlassBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/** Provides the recorded backdrops to every glass surface in [content]. */
@Composable
internal fun BoxScope.GlassProvider(
    backdrop: LayerBackdrop?,
    chromeBackdrop: LayerBackdrop? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    if (backdrop != null) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalChromeGlassBackdrop provides chromeBackdrop,
        ) {
            GlasmioBackdropProvider(backdrop) { content() }
        }
    } else {
        content()
    }
}

/**
 * Liquid-glass touch feel: in glass styles, a long press grabs the
 * element — it swells slightly and then follows the finger with spring
 * lag (damped, with resistance and a travel cap); on release it springs
 * back to place with an overshoot bounce. Taps and scrolls are untouched:
 * the gesture only engages after a long press. Outside glass styles this
 * is a no-op.
 */
@Composable
internal fun Modifier.glassElastic(): Modifier {
    if (!LocalUiStyle.current.isGlass) return this
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val scale = remember { Animatable(1f) }
    var dragTarget by remember { mutableStateOf(Offset.Zero) }
    val followSpec = spring<Offset>(dampingRatio = 0.62f, stiffness = 520f)
    val releaseSpec = spring<Offset>(dampingRatio = 0.36f, stiffness = 240f)
    val releaseScaleSpec = spring<Float>(dampingRatio = 0.36f, stiffness = 240f)
    return this
        .graphicsLayer {
            translationX = offset.value.x
            translationY = offset.value.y
            scaleX = scale.value
            scaleY = scale.value
        }
        .pointerInput(Unit) {
            val cap = 150.dp.toPx()
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    dragTarget = Offset.Zero
                    scope.launch { scale.animateTo(1.07f, spring(dampingRatio = 0.55f, stiffness = 420f)) }
                },
                onDrag = { change, amount ->
                    change.consume()
                    dragTarget = Offset(
                        (dragTarget.x + amount.x * 0.62f).coerceIn(-cap, cap),
                        (dragTarget.y + amount.y * 0.62f).coerceIn(-cap, cap),
                    )
                    scope.launch { offset.animateTo(dragTarget, followSpec) }
                },
                onDragEnd = {
                    dragTarget = Offset.Zero
                    scope.launch { offset.animateTo(Offset.Zero, releaseSpec) }
                    scope.launch { scale.animateTo(1f, releaseScaleSpec) }
                },
                onDragCancel = {
                    dragTarget = Offset.Zero
                    scope.launch { offset.animateTo(Offset.Zero, releaseSpec) }
                    scope.launch { scale.animateTo(1f, releaseScaleSpec) }
                },
            )
        }
}
