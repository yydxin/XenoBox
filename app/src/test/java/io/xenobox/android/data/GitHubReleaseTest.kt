package io.xenobox.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleaseTest {
    @Test
    fun comparesNumericVersionSegments() {
        assertEquals(true, GitHubReleaseRepository.isNewer("v0.2.10", "0.2.9"))
        assertEquals(false, GitHubReleaseRepository.isNewer("v0.2.6", "0.2.6"))
        assertEquals(false, GitHubReleaseRepository.isNewer("v0.2.6", "1.0.0"))
        assertNull(GitHubReleaseRepository.isNewer("nightly", "0.2.6"))
    }
}
