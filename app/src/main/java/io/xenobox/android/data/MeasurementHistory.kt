package io.xenobox.android.data

import org.json.JSONArray
import org.json.JSONObject

internal data class SpeedResult(val time: Long, val download: Long, val upload: Long, val latency: Long, val jitter: Long) {
    fun json() = JSONObject().put("time", time).put("down", download).put("up", upload)
        .put("latency", latency).put("jitter", jitter)

    companion object {
        fun fromJson(row: JSONObject) = SpeedResult(row.getLong("time"), row.getLong("down"), row.getLong("up"),
            row.getLong("latency"), row.getLong("jitter"))
    }
}

internal data class NetworkCheckSummary(val time: Long, val passed: Int, val failed: Int, val skipped: Int) {
    fun json() = JSONObject().put("time", time).put("passed", passed).put("failed", failed).put("skipped", skipped)

    companion object {
        fun fromJson(row: JSONObject) =
            NetworkCheckSummary(row.getLong("time"), row.getInt("passed"), row.getInt("failed"), row.getInt("skipped"))
    }
}

internal fun <T> readMeasurements(value: String?, parse: (JSONObject) -> T): List<T> {
    val records = runCatching { JSONArray(value ?: "[]") }.getOrNull() ?: return emptyList()
    return (0 until minOf(records.length(), 20)).mapNotNull { index ->
        records.optJSONObject(index)?.let { row -> runCatching { parse(row) }.getOrNull() }
    }
}
