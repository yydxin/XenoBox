package io.xenobox.android.ui

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

internal val LocalPagePadding = staticCompositionLocalOf { PaddingValues() }

internal fun Modifier.recordBackdrop(layer: GraphicsLayer) = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/** The recorded layer contains only wallpaper and scrollable content. Controls are drawn above it. */
@Composable
internal fun Backdrop(layer: GraphicsLayer?, enabled: Boolean, modifier: Modifier = Modifier) {
    if (layer == null || Build.VERSION.SDK_INT < 31) return
    val radius by animateFloatAsState(if (enabled) 22f else 0f, tween(240), label = "背景模糊")
    if (radius <= 0.2f) return
    var origin by remember { mutableStateOf(Offset.Zero) }
    Canvas(modifier.onGloballyPositioned { origin = it.positionInRoot() }.graphicsLayer {
        renderEffect = BlurEffect(radius.dp.toPx(), radius.dp.toPx(), TileMode.Clamp)
        clip = true
    }) {
        translate(-origin.x, -origin.y) { drawLayer(layer) }
    }
}
