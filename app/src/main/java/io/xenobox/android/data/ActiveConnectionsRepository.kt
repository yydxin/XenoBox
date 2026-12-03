package io.xenobox.android.data

import io.nekohasekai.sagernet.database.DataStore
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.UUID

data class ActiveConnection(val id: UUID, val destination: String, val network: String, val uploaded: Long, val downloaded: Long)
data class ConnectionSnapshot(val count: Int, val entries: List<ActiveConnection>)

object ActiveConnectionsRepository {
    fun read(): ConnectionSnapshot = request("GET", "") { connection ->
        val text = connection.inputStream.bufferedReader().use { reader ->
            val buffer = CharArray(8192)
            buildString {
                while (true) {
                    val size = reader.read(buffer)
                    if (size < 0) break
                    check(length + size <= 1_048_576)
                    append(buffer, 0, size)
                }
            }
        }
        val connections = JSONObject(text).optJSONArray("connections") ?: return@request ConnectionSnapshot(0, emptyList())
        val entries = (0 until minOf(connections.length(), 200)).map { index ->
            val data = connections.getJSONObject(index)
            val meta = data.getJSONObject("metadata")
            val host = meta.optString("host").ifBlank {
                meta.optString("destinationIP").ifBlank { meta.optString("destination") }
            }.ifBlank { "未知目的地" }
            ActiveConnection(UUID.fromString(data.getString("id")), host.take(255), meta.optString("network"),
                data.optLong("upload").coerceAtLeast(0), data.optLong("download").coerceAtLeast(0))
        }
        ConnectionSnapshot(connections.length(), entries)
    }

    fun close(id: UUID?) = request("DELETE", id?.let { "/$it" }.orEmpty()) { Unit }

    private fun <T> request(method: String, suffix: String, read: (HttpURLConnection) -> T): T {
        check(DataStore.enableClashAPI)
        val connection = URL("http://127.0.0.1:9090/connections$suffix").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        return try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 2_500
            connection.readTimeout = 3_000
            connection.useCaches = false
            check(connection.responseCode in 200..299)
            read(connection)
        } finally {
            connection.disconnect()
        }
    }
}
