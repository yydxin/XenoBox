package io.xenobox.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.nekohasekai.sagernet.bg.BaseService
import io.xenobox.android.data.ConnectionStatus
import io.xenobox.android.data.Preferences
import io.xenobox.android.ui.ConnectionButton
import io.xenobox.android.ui.XenoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionButtonTest {
    @get:Rule val compose = createAndroidComposeRule<XenoActivity>()

    @Test fun buttonFollowsServiceStatesAndWaitsForTheirCallbacksAfterClick() {
        val status = mutableStateOf(ConnectionStatus())
        var clicks = 0
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                XenoTheme(Preferences(), onBarsChanged = {}) {
                    ConnectionButton(status.value) { clicks++ }
                }
            }
        }

        val start = compose.onNodeWithText("启动连接")
        start.performClick()
        start.assert(readsState("未连接"))
        compose.runOnIdle {
            assertEquals(1, clicks)
            status.value = ConnectionStatus(BaseService.State.Connecting)
        }

        val cancel = compose.onNodeWithText("取消连接")
        cancel.assert(readsState("正在连接")).assertIsEnabled()
        cancel.performClick()
        cancel.assert(readsState("正在连接"))
        compose.runOnIdle {
            assertEquals(2, clicks)
            status.value = ConnectionStatus(BaseService.State.Connected)
        }

        compose.onNodeWithText("断开连接").assert(readsState("已连接")).assertIsEnabled()
        compose.runOnIdle { status.value = ConnectionStatus(BaseService.State.Stopping) }
        compose.onNodeWithText("正在断开").assert(readsState("正在断开")).assertIsNotEnabled()

        compose.runOnIdle {
            status.value = ConnectionStatus(BaseService.State.Stopped, issue = "连接失败")
        }
        start.assert(readsState("未连接")).assertIsEnabled()
    }

    private fun readsState(value: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)
}
