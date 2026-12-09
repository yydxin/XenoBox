package io.xenobox.android.data

import io.nekohasekai.sagernet.group.parseCustomHeaders
import org.junit.Assert.assertEquals
import org.junit.Test

class CustomHeadersTest {

    @Test
    fun parsesKeyValueLines() {
        val headers = parseCustomHeaders("Authorization: Bearer abc\nX-Custom: 1")
        assertEquals(listOf("Authorization" to "Bearer abc", "X-Custom" to "1"), headers)
    }

    @Test
    fun skipsBlankMalformedAndUserAgentLines() {
        val headers = parseCustomHeaders("\nno-separator\n: novalue\nEmpty: \nUser-Agent: Clash\nuser-agent: X\nReferer: https://example.com")
        assertEquals(listOf("Referer" to "https://example.com"), headers)
    }

    @Test
    fun emptyInputYieldsNoHeaders() {
        assertEquals(emptyList<Pair<String, String>>(), parseCustomHeaders(null))
        assertEquals(emptyList<Pair<String, String>>(), parseCustomHeaders("  "))
    }

    @Test
    fun valueMayContainColons() {
        val headers = parseCustomHeaders("X-Time: 12:30:00")
        assertEquals(listOf("X-Time" to "12:30:00"), headers)
    }
}
