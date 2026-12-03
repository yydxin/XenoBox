package io.xenobox.android.ui

import androidx.compose.animation.Crossfade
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
        val area = if (large) Modifier.size(142.dp) else Modifier.fillMaxWidth().heightIn(min = 58.dp)
        val colors = MaterialTheme.colorScheme
        ContinuousButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
            modifier = area.semantics {
                stateDescription = status.label
                if (large) contentDescription = action
            },
            enabled = status.state != BaseService.State.Stopping,
            radius = if (large && status.state.connected) 71.dp else if (large) 56.dp else 30.dp,
            pressedRadius = if (large) 40.dp else 18.dp,
            colors = if (large) ButtonDefaults.buttonColors(containerColor = colors.primaryContainer,
                contentColor = colors.primary) else ButtonDefaults.buttonColors(),
        ) {
            Box(Modifier.size(if (large) 92.dp else 36.dp), contentAlignment = Alignment.Center) {
                Crossfade(
                    targetState = if (status.state.canStop) R.drawable.ic_service_busy else R.drawable.ic_service_idle,
                    animationSpec = tween(220),
                    label = "纸飞机状态",
                ) { icon ->
                    Icon(painterResource(icon), null, Modifier.size(if (large) 73.dp else 24.dp))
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
        if (large) Text(action, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    }
}
