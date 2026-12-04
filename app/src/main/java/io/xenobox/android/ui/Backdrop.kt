package io.xenobox.android.ui

import android.app.ActivityManager
import android.os.Build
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

internal val LocalPagePadding = staticCompositionLocalOf { PaddingValues() }

internal class BackdropSource(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberBackdropSource(): BackdropSource {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropSource(layer) }
}

@Composable
internal fun backdropRadius(): Dp {
    if (Build.VERSION.SDK_INT < 31 || !LocalView.current.isHardwareAccelerated) return 0.dp
    val context = LocalContext.current
    val lowMemoryDevice = remember(context) {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    }
    return if (lowMemoryDevice) 10.dp else 18.dp
}

internal fun Modifier.recordBackdrop(source: BackdropSource) =
    onGloballyPositioned { source.origin = it.positionInRoot() }.drawWithContent {
        source.layer.record { this@drawWithContent.drawContent() }
        drawLayer(source.layer)
    }

/** Copy a live region from the page layer, with room for the blur kernel beyond the capsule. */
@Composable
internal fun Backdrop(source: BackdropSource?, radius: Dp, base: Color, modifier: Modifier = Modifier) {
    val pixels = with(LocalDensity.current) { radius.toPx() }
    if (source == null || pixels <= .5f || Build.VERSION.SDK_INT < 31) return
    val region = rememberGraphicsLayer()
    val effect = remember(pixels) { BlurEffect(pixels, pixels, TileMode.Clamp) }
    val overscan = ceil(pixels * 2.5f).toInt()
    var origin by remember { mutableStateOf(Offset.Zero) }
    Canvas(modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()
        if (width <= 0 || height <= 0) return@Canvas
        region.renderEffect = effect
        val position = origin - source.origin
        region.record(this, layoutDirection, IntSize(width + overscan * 2, height + overscan * 2)) {
            drawRect(base)
            translate(overscan - position.x, overscan - position.y) { drawLayer(source.layer) }
        }
        translate(-overscan.toFloat(), -overscan.toFloat()) { drawLayer(region) }
    }
}
