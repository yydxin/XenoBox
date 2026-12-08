package io.xenobox.android.data

import com.esotericsoftware.kryo.io.ByteBufferInput
import com.esotericsoftware.kryo.io.ByteBufferOutput
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.KryoConverters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class SubscriptionBeanKryoTest {

    private fun roundTrip(bean: SubscriptionBean): SubscriptionBean {
        val bytes = KryoConverters.serialize(bean)
        return KryoConverters.deserialize(SubscriptionBean(), bytes)
    }

    @Test
    fun newFieldsSurviveRoundTrip() {
        val bean = SubscriptionBean().apply {
            initializeDefaultValues()
            link = "https://example.com/sub"
            customHeaders = "Authorization: Bearer abc"
            postUpdatePipeline = true
        }
        val restored = roundTrip(bean)
        assertEquals("Authorization: Bearer abc", restored.customHeaders)
        assertEquals(true, restored.postUpdatePipeline)
    }

    @Test
    fun version1PayloadDecodesWithDefaults() {
        // Hand-build a version 1 payload exactly as 0.2.26 wrote it:
        // version, type, link, five booleans/strings in the legacy order,
        // then subscriptionUserinfo, and nothing else.
        val stream = ByteArrayOutputStream()
        val out = ByteBufferOutput(stream, 4096)
        out.writeInt(1)
        out.writeInt(0)
        out.writeString("https://example.com/legacy")
        out.writeBoolean(false)
        out.writeBoolean(false)
        out.writeBoolean(false)
        out.writeString("")
        out.writeBoolean(false)
        out.writeInt(1440)
        out.writeInt(0)
        out.writeString(null)
        out.flush()
        out.close()

        val bean = SubscriptionBean()
        bean.deserializeFromBuffer(ByteBufferInput(stream.toByteArray()))
        bean.initializeDefaultValues()
        assertEquals("https://example.com/legacy", bean.link)
        assertEquals("", bean.customHeaders)
        assertFalse(bean.postUpdatePipeline)
    }

    @Test
    fun defaultsAreSafeForNewBeans() {
        val bean = SubscriptionBean().apply { initializeDefaultValues() }
        assertEquals("", bean.customHeaders)
        assertTrue(bean.postUpdatePipeline == false)
    }
}
