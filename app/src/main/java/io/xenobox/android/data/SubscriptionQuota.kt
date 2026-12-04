package io.xenobox.android.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

data class SubscriptionQuota(
    val remaining: Long? = null,
    val progress: Float? = null,
    val expiresAt: Long? = null,
    val resetsAt: Long? = null,
) {
    companion object {
        private val remainingLine = Regex("""^(?:剩余流量|流量剩余|可用流量|Traffic left|Remaining traffic)\s*[:：]\s*(\d+(?:\.\d+)?)\s*(B|KB|MB|GB|TB|KiB|MiB|GiB|TiB)$""", RegexOption.IGNORE_CASE)
        private val expiryLine = Regex("""^(?:套餐到期(?:时间)?|订阅到期(?:时间)?|到期(?:时间)?|Expiration(?: date)?)\s*[:：]\s*(.+)$""", RegexOption.IGNORE_CASE)
        private val resetLine = Regex("""^(?:下次重置(?:时间)?|流量重置(?:时间)?|Next reset(?: date)?)\s*[:：]\s*(.+)$""", RegexOption.IGNORE_CASE)
        private val daysLine = Regex("""^(?:距离下次重置(?:剩余)?|重置剩余天数|距离流量重置)\s*[:：]\s*\d+\s*天$""")

        fun isInformationName(name: String): Boolean {
            val label = clean(name)
            return remainingLine.matches(label) || daysLine.matches(label) ||
                expiryLine.matchEntire(label)?.groupValues?.get(1)?.let(::date) != null ||
                resetLine.matchEntire(label)?.groupValues?.get(1)?.let(::date) != null
        }

        fun withInformation(quota: SubscriptionQuota, names: List<String>): SubscriptionQuota {
            val labels = names.map(::clean)
            val remaining = labels.firstNotNullOfOrNull { label ->
                remainingLine.matchEntire(label)?.let {
                    val input = it.groupValues[1].toDoubleOrNull() ?: return@let null
                    val unit = it.groupValues[2].uppercase()
                    val power = "BKMGT".indexOf(unit.first()).coerceAtLeast(0)
                    val scale = if (unit.contains('I')) 1024.0 else 1000.0
                    val bytes = input * Math.pow(scale, power.toDouble())
                    bytes.takeIf { size -> size.isFinite() && size < Long.MAX_VALUE.toDouble() }?.toLong()
                }
            }
            fun find(pattern: Regex) = labels.firstNotNullOfOrNull { label ->
                pattern.matchEntire(label)?.groupValues?.get(1)?.let(::date)
            }
            return quota.copy(remaining = quota.remaining ?: remaining,
                expiresAt = quota.expiresAt ?: find(expiryLine), resetsAt = quota.resetsAt ?: find(resetLine))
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
                progress = if (total != null && used != null) (used.toDouble() / total).coerceIn(0.0, 1.0).toFloat() else null,
                expiresAt = parts["expire"]?.takeIf { it in 1..253402300799 },
                resetsAt = parts["reset_at"]?.takeIf { it in 1..253402300799 },
            )
        }
    }
}
