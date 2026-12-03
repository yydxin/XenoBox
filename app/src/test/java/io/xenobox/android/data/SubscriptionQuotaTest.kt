package io.xenobox.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubscriptionQuotaTest {
    @Test fun usageAndDatesComeFromSubscriptionMetadata() {
        val quota = SubscriptionQuota.fromHeader("upload=5; download=20; total=100; expire=1735689600; reset_at=1733011200")
        assertEquals(75L, quota.remaining)
        assertEquals(0.25f, checkNotNull(quota.progress), 0f)
        assertEquals(1735689600L, quota.expiresAt)
        assertEquals(1733011200L, quota.resetsAt)
    }

    @Test fun unknownAndInvalidFieldsAreNotInferred() {
        val quota = SubscriptionQuota.fromHeader("download=1; total=100; expire=0; reset_at=-1")
        assertNull(quota.remaining)
        assertNull(quota.progress)
        assertNull(quota.expiresAt)
        assertNull(quota.resetsAt)
        assertEquals(SubscriptionQuota(), SubscriptionQuota.fromHeader(null))
    }

    @Test fun arithmeticIsBoundedWhenCountersExceedLongOrPlan() {
        val quota = SubscriptionQuota.fromHeader("upload=${Long.MAX_VALUE}; download=2; total=3")
        assertEquals(0L, quota.remaining)
        assertEquals(1f, checkNotNull(quota.progress), 0f)
    }
}
