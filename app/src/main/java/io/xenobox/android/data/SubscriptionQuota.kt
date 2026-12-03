package io.xenobox.android.data

data class SubscriptionQuota(
    val remaining: Long? = null,
    val progress: Float? = null,
    val expiresAt: Long? = null,
    val resetsAt: Long? = null,
) {
    companion object {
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
