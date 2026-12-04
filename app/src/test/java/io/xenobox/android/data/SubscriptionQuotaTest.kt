package io.xenobox.android.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionQuotaTest {
    private val gib = 1024L * 1024 * 1024

    @Test fun usageAndDatesComeFromSubscriptionMetadata() {
        val quota = SubscriptionQuota.fromHeader("upload=5; download=20; total=100; expire=1735689600; reset_at=1733011200")
        assertEquals(75L, quota.remaining)
        assertEquals(100L, quota.total)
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

    // Regression for the reported mismatch: the provider reports a 500 GiB
    // plan with a small amount used; the card must show the precise
    // remaining 499.96 GB, not the total rounded up to 500 GB.
    @Test fun headerRemainingKeepsTwoDecimalPrecision() {
        val total = 500 * gib
        val remaining = (499.96 * gib).toLong()
        val quota = SubscriptionQuota.fromHeader("upload=0; download=${total - remaining}; total=$total")
        assertEquals(total, quota.total)
        assertEquals(remaining, quota.remaining)
        assertEquals("499.96 GB", formatSubscriptionBytes(checkNotNull(quota.remaining)))
    }

    @Test fun informationEntriesProvideRemainingResetDaysAndExpiry() {
        val quota = SubscriptionQuota.withInformation(SubscriptionQuota(), listOf(
            "剩余流量：499.96 GB",
            "距离下次重置剩余：16 天",
            "套餐到期：2026-12-20",
        ))
        assertEquals((499.96 * gib).toLong(), quota.remaining)
        assertEquals("499.96 GB", formatSubscriptionBytes(checkNotNull(quota.remaining)))
        // The relative day count is kept as its own field; no absolute reset
        // date is fabricated from it or from the expiry date.
        assertEquals(16, quota.resetInDays)
        assertNull(quota.resetsAt)
        assertEquals(
            LocalDate.of(2026, 12, 20).atStartOfDay(ZoneId.systemDefault()).toEpochSecond(),
            quota.expiresAt,
        )
    }

    @Test fun totalAloneNeverBecomesRemaining() {
        val quota = SubscriptionQuota.withInformation(SubscriptionQuota(), listOf("总流量：500 GB"))
        assertEquals(500 * gib, quota.total)
        assertNull(quota.remaining)
        assertNull(quota.progress)
    }

    @Test fun progressIsUsedFractionDerivedFromTotalAndRemaining() {
        val quota = SubscriptionQuota.withInformation(SubscriptionQuota(), listOf(
            "总流量：500 GB", "剩余流量：250 GB",
        ))
        assertEquals(0.5f, checkNotNull(quota.progress), 0.0001f)
    }

    @Test fun headerValuesWinOverInformationEntries() {
        val header = SubscriptionQuota.fromHeader("upload=0; download=0; total=${500 * gib}; expire=1797782400")
        val quota = SubscriptionQuota.withInformation(header, listOf(
            "剩余流量：1 GB", "套餐到期：2026-12-20",
        ))
        assertEquals(500 * gib, quota.remaining)
        assertEquals(1797782400L, quota.expiresAt)
    }

    @Test fun informationNamesAreRecognisedWithoutEatingNormalProfiles() {
        assertTrue(SubscriptionQuota.isInformationName("剩余流量：499.96 GB"))
        assertTrue(SubscriptionQuota.isInformationName("距离下次重置剩余：16 天"))
        assertTrue(SubscriptionQuota.isInformationName("套餐到期：2026-12-20"))
        assertTrue(SubscriptionQuota.isInformationName("总流量：500 GB"))
        assertFalse(SubscriptionQuota.isInformationName("大流量节点 · 香港 01"))
        assertFalse(SubscriptionQuota.isInformationName("流量重置专线 JP-02"))
        assertFalse(SubscriptionQuota.isInformationName("香港 01 | 500GB 大流量"))
    }

    @Test fun missingResetInformationStaysUnknown() {
        val quota = SubscriptionQuota.withInformation(SubscriptionQuota(), listOf("套餐到期：2026-12-20"))
        assertNull(quota.resetsAt)
        assertNull(quota.resetInDays)
    }
}
