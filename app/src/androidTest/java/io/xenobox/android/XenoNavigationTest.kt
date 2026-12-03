package io.xenobox.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class XenoNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<XenoActivity>()

    @Test fun launchAndOpenAllFourTabs() {
        compose.onNodeWithText("XenoBox").assertIsDisplayed()
        compose.onNodeWithText("IP 质量检测").performClick()
        compose.onNodeWithText("开始检测").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("配置").performClick()
        compose.onNodeWithText("高级配置").assertIsDisplayed()
        compose.onNodeWithText("统计").performClick()
        compose.onAllNodesWithText("今日流量")[0].assertIsDisplayed()
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("外观与主题").performClick()
        compose.onNodeWithText("深色").assertIsDisplayed()
    }
}
