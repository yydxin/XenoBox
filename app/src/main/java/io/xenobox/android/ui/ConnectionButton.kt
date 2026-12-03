package io.xenobox.android.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.BaseService
import io.xenobox.android.data.ConnectionStatus

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectionButton(
    status: ConnectionStatus,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val action = when (status.state) {
        BaseService.State.Connecting -> "取消连接"
        BaseService.State.Connected -> "断开连接"
        BaseService.State.Stopping -> "正在断开"
        BaseService.State.Idle, BaseService.State.Stopped -> "启动连接"
    }
    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp)
            .semantics { stateDescription = status.label },
        enabled = status.state != BaseService.State.Stopping,
        shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(18.dp)),
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            // Connecting and Connected share the original unslashed plane.
            Crossfade(
                targetState = if (status.state.canStop) R.drawable.ic_service_busy else R.drawable.ic_service_idle,
                animationSpec = tween(durationMillis = 220),
                label = "纸飞机状态",
            ) { icon ->
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            }
            if (status.state == BaseService.State.Connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp).clearAndSetSemantics {},
                    color = LocalContentColor.current,
                    strokeWidth = 2.dp,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(action, style = MaterialTheme.typography.titleMedium)
    }
}
