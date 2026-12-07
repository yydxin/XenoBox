package io.xenobox.android.ui

import io.xenobox.android.data.UiStyle

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

class ContinuousCorners private constructor(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {
    constructor(radius: Dp) : this(CornerSize(radius), CornerSize(radius), CornerSize(radius), CornerSize(radius))

    override fun copy(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize) =
        ContinuousCorners(topStart, topEnd, bottomEnd, bottomStart)

    override fun createOutline(size: Size, topStart: Float, topEnd: Float, bottomEnd: Float,
        bottomStart: Float, layoutDirection: LayoutDirection): Outline {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val cap = minOf(size.width, size.height) / 2f
        val tl = (if (rtl) topEnd else topStart).coerceIn(0f, cap)
        val tr = (if (rtl) topStart else topEnd).coerceIn(0f, cap)
        val br = (if (rtl) bottomStart else bottomEnd).coerceIn(0f, cap)
        val bl = (if (rtl) bottomEnd else bottomStart).coerceIn(0f, cap)
        val path = Path()
        // Each cubic pair has zero curvature at the straight edges and matched curvature at its join.
        fun corner(x: Float, y: Float, radius: Float, dx: Float, dy: Float) {
            if (radius == 0f) return
            fun px(u: Float, v: Float) = x + radius * (dx * u - dy * v)
            fun py(u: Float, v: Float) = y + radius * (dy * u + dx * v)
            path.cubicTo(px(.32f, 0f), py(.32f, 0f), px(.6f, 0f), py(.6f, 0f), px(.8f, .2f), py(.8f, .2f))
            path.cubicTo(px(1f, .4f), py(1f, .4f), px(1f, .68f), py(1f, .68f), px(1f, 1f), py(1f, 1f))
        }
        path.moveTo(tl, 0f)
        path.lineTo(size.width - tr, 0f)
        corner(size.width - tr, 0f, tr, 1f, 0f)
        path.lineTo(size.width, size.height - br)
        corner(size.width, size.height - br, br, 0f, 1f)
        path.lineTo(bl, size.height)
        corner(bl, size.height, bl, -1f, 0f)
        path.lineTo(0f, tl)
        corner(0f, tl, tl, 0f, -1f)
        path.close()
        return Outline.Generic(path)
    }
}

@Composable
internal fun ContinuousButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radius: Dp = 18.dp,
    pressedRadius: Dp = 12.dp,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalUiStyle.current == UiStyle.Miuix || LocalUiStyle.current == UiStyle.LiquidMiuix) {
        top.yukonga.miuix.kmp.basic.Button(onClick = onClick, modifier = modifier.glassElastic(), enabled = enabled, content = content)
        return
    }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val roundness by animateDpAsState(if (pressed) pressedRadius else radius, label = "按压形变")
    val scale by animateFloatAsState(if (pressed) .96f else 1f,
        spring(dampingRatio = .65f, stiffness = 500f), label = "按钮按压")
    Button(onClick, modifier.glassElastic().graphicsLayer { scaleX = scale; scaleY = scale }, enabled, shape = ContinuousCorners(roundness),
        colors = colors, interactionSource = interactions, content = content)
}
