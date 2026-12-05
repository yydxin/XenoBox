package io.xenobox.android.data

import android.content.Context
import io.nekohasekai.sagernet.ktx.Logs
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

internal data class SubscriptionUpdate(
    val groupId: Long,
    val time: Long,
    val added: Int = 0,
    val removed: Int = 0,
    val modified: Int = 0,
    val failure: String? = null,
)

internal object SubscriptionHistory {
    fun encode(rows: List<SubscriptionUpdate>): String = JSONArray().apply {
        rows.forEach { row ->
            put(JSONObject().put("id", row.groupId).put("time", row.time)
                .put("added", row.added).put("removed", row.removed).put("modified", row.modified)
                .put("failure", row.failure))
        }
    }.toString()

    fun decode(text: String?): List<SubscriptionUpdate> {
        val array = runCatching { JSONArray(text ?: "[]") }.getOrNull() ?: return emptyList()
        return (0 until minOf(array.length(), 150)).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val id = row.optLong("id")
            val time = row.optLong("time")
            if (id <= 0 || time <= 0) return@mapNotNull null
            SubscriptionUpdate(id, time, row.optInt("added"), row.optInt("removed"), row.optInt("modified"),
                row.optString("failure").takeIf { !row.isNull("failure") })
        }
    }

    suspend fun record(context: Context, row: SubscriptionUpdate) {
        try {
            V2Preferences(context).recordSubscriptionUpdate(row)
        } catch (error: IOException) {
            Logs.w("Subscription history could not be saved (${error.javaClass.simpleName})")
        }
    }
}
