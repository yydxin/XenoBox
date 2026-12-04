package io.xenobox.android.data

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/**
 * Subscription plan metadata shown on the configuration page card.
 *
 * Sources, in priority order:
 * 1. The `Subscription-Userinfo` response header (upload/download/total/expire),
 *    whose counters are raw bytes reported by the provider.
 * 2. Provider "information" entries inside the subscription payload itself
 *    (fake nodes named e.g. `剩余流量：499.96 GB`, `距离下次重置剩余：16 天`,
 *    `套餐到期：2026-12-20`). These are extracted here and never shown as
 *    selectable profiles; see [isInformationName].
 *
 * Unknown values stay null. Nothing is inferred from other fields: remaining
 * traffic is never defaulted to the total, and the reset time is never
 * derived from the expiry date.
 *
 * [progress] is the *used* fraction (used / total) in 0..1, matching the
 * upstream NekoBox semantics; the UI labels it as such.
 *
 * [resetInDays] is a relative day count reported by the provider ("16 天").
 * It is kept separate from [resetsAt] because the provider did not give an
 * absolute date, and one must not be fabricated from it.
 */
data class SubscriptionQuota(
    val remaining: Long? = null,
    val total: Long? = null,
    val progress: Float? = null,
    val expiresAt: Long? = null,
    val resetsAt: Long? = null,
    val resetInDays: Int? = null,
) {
    companion object {
        private val remainingLine = Regex("""^(?:剩余流量|流量剩余|可用流量|Traffic left|Remaining traffic)\s*[:：]\s*(\d+(?:\.\d+)?)\s*(B|KB|MB|GB|TB|KiB|MiB|GiB|TiB)$""", RegexOption.IGNORE_CASE)
        private val totalLine = Regex("""^(?:总流量|流量总量|套餐流量|总可用流量|Total traffic|Traffic total)\s*[:：]\s*(\d+(?:\.\d+)?)\s*(B|KB|MB|GB|TB|KiB|MiB|GiB|TiB)$""", RegexOption.IGNORE_CASE)
        private val expiryLine = Regex("""^(?:套餐到期(?:时间)?|订阅到期(?:时间)?|到期(?:时间)?|Expiration(?: date)?)\s*[:：]\s*(.+)$""", RegexOption.IGNORE_CASE)
        private val resetLine = Regex("""^(?:下次重置(?:时间)?|流量重置(?:时间)?|Next reset(?: date)?)\s*[:：]\s*(.+)$""", RegexOption.IGNORE_CASE)
        // Relative reset info, e.g. "距离下次重置剩余：16 天" / "重置剩余天数：16天".
        // The day count is captured; earlier versions recognised the line only
        // to hide the entry and silently dropped the value.
        private val resetDaysPattern = Regex("""(?:距离下次重置|下次重置剩余|重置剩余(?:天数)?|距离流量重置)[^0-9]{0,6}(\d{1,4})\s*天""")

        fun isInformationName(name: String): Boolean {
            val label = clean(name)
            return remainingLine.matches(label) || totalLine.matches(label) ||
                resetDaysPattern.containsMatchIn(label) ||
                expiryLine.matchEntire(label)?.groupValues?.get(1)?.let(::date) != null ||
                resetLine.matchEntire(label)?.groupValues?.get(1)?.let(::date) != null
        }

        fun withInformation(quota: SubscriptionQuota, names: List<String>): SubscriptionQuota {
            val labels = names.map(::clean)
            fun sizeOf(pattern: Regex, label: String): Long? =
                pattern.matchEntire(label)?.let {
                    val input = it.groupValues[1].toDoubleOrNull() ?: return@let null
                    val unit = it.groupValues[2].uppercase()
                    // Provider panels compute these labels from raw bytes with a
                    // 1024 divisor (upstream NekoBox formats with %.2f GiB), so a
                    // plain "GB" here means 1024^3 bytes. Parsing it as 1000^3
                    // would shrink the value by ~7% before it is displayed.
                    val power = "BKMGT".indexOf(unit.first()).coerceAtLeast(0)
                    val bytes = input * Math.pow(1024.0, power.toDouble())
                    bytes.takeIf { size -> size.isFinite() && size < Long.MAX_VALUE.toDouble() }?.toLong()
                }
            val remaining = quota.remaining
                ?: labels.firstNotNullOfOrNull { label -> sizeOf(remainingLine, label) }
            val total = quota.total
                ?: labels.firstNotNullOfOrNull { label -> sizeOf(totalLine, label) }
            fun find(pattern: Regex) = labels.firstNotNullOfOrNull { label ->
                pattern.matchEntire(label)?.groupValues?.get(1)?.let(::date)
            }
            val resetInDays = quota.resetInDays ?: labels.firstNotNullOfOrNull { label ->
                resetDaysPattern.find(label)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..3650 }
            }
            // A used fraction can only be derived when both the total and the
            // remaining amount are known from reliable sources.
            val progress = quota.progress ?: if (total != null && total > 0 && remaining != null) {
                (1.0 - remaining.toDouble() / total.toDouble()).coerceIn(0.0, 1.0).toFloat()
            } else null
            return quota.copy(remaining = remaining, total = total, progress = progress,
                expiresAt = quota.expiresAt ?: find(expiryLine),
                resetsAt = quota.resetsAt ?: find(resetLine),
                resetInDays = resetInDays)
        }

        private fun clean(name: String) = name.trim().trimStart { it.isWhitespace() || it in "⌛⏳📅⏱📊〽💡️" }.trim()

        private fun date(value: String): Long? {
            val text = value.trim()
            val instant = runCatching { Instant.parse(text).epochSecond }.getOrNull()
            if (instant != null) return instant.takeIf { it in 1..253402300799L }
            val zone = ZoneId.systemDefault()
            val local = runCatching {
                LocalDateTime.parse(text.replace(' ', 'T')).atZone(zone).toEpochSecond()
            }.getOrNull()
            if (local != null) return local.takeIf { it in 1..253402300799L }
            val formatter = DateTimeFormatter.ofPattern("uuuu-M-d").withResolverStyle(ResolverStyle.STRICT)
            return runCatching {
                LocalDate.parse(text.replace('/', '-'), formatter).atStartOfDay(zone).toEpochSecond()
            }.getOrNull()?.takeIf { it in 1..253402300799L }
        }

        fun fromHeader(header: String?): SubscriptionQuota {
            if (header.isNullOrBlank()) return SubscriptionQuota()
            val parts = header.split(';').mapNotNull { item ->
                val key = item.substringBefore('=').trim().lowercase()
                val value = item.substringAfter('=', "").trim().toLongOrNull()
                if (value != null && value >= 0) key to value else null
            }.toMap()
            val upload = parts["upload"]
            val download = parts["download"]
            val total = parts["total"]?.takeIf { it > 0 }
            val used = if (upload != null && download != null) {
                if (upload > Long.MAX_VALUE - download) Long.MAX_VALUE else upload + download
            } else null
            return SubscriptionQuota(
                remaining = if (total != null && used != null) (total - used).coerceAtLeast(0) else null,
                total = total,
                progress = if (total != null && used != null) (used.toDouble() / total).coerceIn(0.0, 1.0).toFloat() else null,
                expiresAt = parts["expire"]?.takeIf { it in 1..253402300799 },
                resetsAt = parts["reset_at"]?.takeIf { it in 1..253402300799 },
            )
        }
    }
}

/**
 * Formats a byte count for the subscription card with two fraction digits,
 * matching upstream NekoBox (`%.2f GiB`). The shared one-digit formatter used
 * elsewhere rounds 499.96 GiB up to "500 GB", which is how the card lost the
 * provider's precision. Internal values stay as raw bytes; only this final
 * display step rounds, to two digits.
 */
fun formatSubscriptionBytes(value: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var scaled = value.coerceAtLeast(0).toDouble()
    var index = 0
    while (scaled >= 1024 && index < units.lastIndex) {
        scaled /= 1024
        index++
    }
    val formatter = NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = if (index == 0) 0 else 2
        minimumFractionDigits = if (index == 0) 0 else 2
    }
    return "${formatter.format(scaled)} ${units[index]}"
}
