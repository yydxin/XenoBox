package io.xenobox.android

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class XenoNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<XenoActivity>()

    @Test fun launchAndOpenAllFourTabs() {
        compose.onNodeWithText("XenoBox").assertIsDisplayed()
        snapshot("01-home")
        compose.onNodeWithText("连接测试").performClick()
        compose.onNodeWithText("请先连接").assertIsDisplayed()

        tab("配置")
        compose.onNodeWithContentDescription("添加配置").assertIsDisplayed()
        snapshot("02-configuration")
        compose.onNodeWithContentDescription("添加配置").performClick()
        compose.onNodeWithText("从剪切板导入").assertIsDisplayed()
        compose.onNodeWithContentDescription("配置更多菜单").performClick()
        compose.onNodeWithText("TCPing").assertIsDisplayed()
        compose.onNodeWithText("排序 ›").performScrollTo().assertIsDisplayed()

        tab("工具")
        compose.onNodeWithText("IP 纯净度检测").assertIsDisplayed()
        snapshot("03-tools")
        compose.onNodeWithText("IP 纯净度检测").performClick()
        compose.onNodeWithText("开始检测").assertIsDisplayed()
        back()
        compose.onNodeWithText("网络诊断").assertIsDisplayed()

        tab("设置")
        compose.onNodeWithText("外观与主题").assertIsDisplayed()
        snapshot("04-settings")
        compose.onNodeWithText("高级配置").performScrollTo().performClick()
        compose.onNodeWithText("分组管理").assertIsDisplayed()
        back()
        compose.onNodeWithText("外观与主题").performClick()
        compose.onNodeWithText("深色").performClick()
        compose.onNodeWithText("主题模式").assertIsDisplayed()
        tab("主页")
        snapshot("05-home-dark")
        compose.onNodeWithText("今日流量").performScrollTo().assertIsDisplayed()
        snapshot("06-home-scrolled")
    }

    @Test fun smartAppManagementShowsOverviewAndReadOnlyWifiPurpose() {
        tab("工具")
        compose.onNodeWithText("智能应用管理").performScrollTo().performClick()
        compose.onNodeWithTag("smart-app-overview").assertIsDisplayed()

        val singleColumn = compose.onNodeWithTag("smart-app-layout-single")
        if (singleColumn.isDisplayed()) {
            singleColumn.performScrollToNode(hasTestTag("wifi-purpose-1"))
        } else {
            compose.onNodeWithTag("wifi-purpose-1").performScrollTo()
        }
        compose.onNodeWithTag("wifi-purpose-1").performClick()
        compose.onNodeWithTag("wifi-purpose-primary").assertIsNotEnabled()
    }

    @Test fun smartAppManagementHandlesAnUnmatchedPackageSearch() {
        tab("工具")
        compose.onNodeWithText("智能应用管理").performScrollTo().performClick()
        val singleColumn = compose.onNodeWithTag("smart-app-layout-single")
        if (singleColumn.isDisplayed()) {
            singleColumn.performScrollToNode(hasTestTag("smart-app-search"))
        }
        val batch = hasTestTag("smart-app-batch-toggle")
        compose.waitUntil(10_000) {
            compose.onAllNodes(batch and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("smart-app-search").performTextInput("io.xenobox.ui.test.no.match")
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("0 个应用")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("smart-app-batch-toggle").assertIsNotEnabled()
    }

    private fun tab(name: String) {
        compose.onNode(hasContentDescription(name) and hasClickAction()).performClick()
        compose.waitForIdle()
    }

    private fun back() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun snapshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = instrumentation.targetContext.filesDir.resolve("screenshots")
        check(output.isDirectory || output.mkdirs())
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            output.resolve("$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }
}
