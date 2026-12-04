package io.xenobox.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.BaseService
import io.xenobox.android.data.ConnectionStatus

@Composable
internal fun ConnectionButton(status: ConnectionStatus, large: Boolean = false, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val action = when (status.state) {
        BaseService.State.Connecting -> "取消连接"
        BaseService.State.Connected -> "断开连接"
        BaseService.State.Stopping -> "正在断开"
        BaseService.State.Idle, BaseService.State.Stopped -> "启动连接"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val area = if (large) Modifier.size(116.dp) else Modifier.fillMaxWidth().heightIn(min = 58.dp)
        val colors = MaterialTheme.colorScheme
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) .93f else 1f, spring(dampingRatio = .58f, stiffness = 450f),
            label = "纸飞机按压")
        val fill by animateColorAsState(if (status.state.connected) colors.primary else colors.primaryContainer,
            tween(400), label = "纸飞机容器色")
        val ink by animateColorAsState(if (status.state.connected) colors.onPrimary else colors.onPrimaryContainer,
            tween(400), label = "纸飞机图标色")
        Button(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
            modifier = area.graphicsLayer { scaleX = scale; scaleY = scale }.semantics {
                stateDescription = status.label
                if (large) contentDescription = action
            },
            enabled = !status.commandPending && status.state != BaseService.State.Stopping,
            shape = CircleShape,
            interactionSource = interaction,
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = ink,
                disabledContainerColor = fill, disabledContentColor = ink),
        ) {
            Box(Modifier.size(if (large) 92.dp else 36.dp), contentAlignment = Alignment.Center) {
                Crossfade(
                    targetState = if (status.state.canStop) R.drawable.ic_service_busy else R.drawable.ic_service_idle,
                    animationSpec = tween(400),
                    label = "纸飞机状态",
                ) { icon ->
                    // The original 24-unit artwork spans x=0..21.25 and y=2.28..22.
                    val edge = if (large) 62.dp else 24.dp
                    Icon(painterResource(icon), null,
                        Modifier.size(edge).absoluteOffset(x = edge * (1.375f / 24f), y = edge * (-.14f / 24f)))
                }
                if (status.state == BaseService.State.Connecting) {
                    CircularProgressIndicator(Modifier.fillMaxSize().clearAndSetSemantics {},
                        color = LocalContentColor.current, strokeWidth = 2.dp)
                }
            }
            if (!large) {
                Spacer(Modifier.width(10.dp))
                Text(action, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (large) {
            AnimatedContent(status.label, label = "连接状态文字") { label ->
                Text(label, color = when {
                    status.issue != null -> colors.error
                    status.state.connected -> colors.primary
                    else -> colors.onSurface
                }, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
