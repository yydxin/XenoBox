package io.xenobox.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.xenobox.android.data.BlurTarget
import io.xenobox.android.data.V2Preferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BlurPreferencesTest {
    @Test
    fun disablingGlobalBlurKeepsIndependentRegionalSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = V2Preferences(context)
        prefs.resetBlur()
        try {
            prefs.setBlur(BlurTarget.Title, false)
            prefs.setBlur(BlurTarget.Actions, true)
            prefs.setBlurStrength(BlurTarget.Actions, .42f)
            prefs.setBlurOpacity(BlurTarget.Navigation, .75f)
            val before = prefs.blur.first()

            prefs.setBlurEnabled(false)
            val off = prefs.blur.first()
            assertFalse(off.enabled)
            assertEquals(before.areas, off.areas)

            prefs.setBlurEnabled(true)
            val restored = prefs.blur.first()
            assertTrue(restored.enabled)
            assertFalse(restored[BlurTarget.Title].enabled)
            assertEquals(.42f, requireNotNull(restored[BlurTarget.Actions].strength), .001f)
            assertEquals(.75f, restored[BlurTarget.Navigation].opacity, .001f)
        } finally {
            prefs.resetBlur()
        }
    }
}
