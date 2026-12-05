package io.xenobox.android.data

import com.google.common.net.InetAddresses
import java.io.IOException
import java.io.InterruptedIOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.UnknownHostException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

enum class LookupFailure(val label: String) {
    Offline("设备当前离线"), Timeout("请求超时"), RateLimited("请求受限，请稍后重试"),
    Unauthorized("服务拒绝 API 密钥或访问"), Unavailable("服务当前不可达或缺少此 IP 协议"),
    Dns("无法解析查询服务器"), Tls("无法验证服务器的 TLS 连接"),
    InvalidResponse("数据无效或不完整")
}

sealed interface Lookup<out T> {
    data class Found<T>(val value: T) : Lookup<T>
    data class Failed(val reason: LookupFailure) : Lookup<Nothing>
}

data class IpMetadata(val country: String?, val region: String?, val asn: String?, val isp: String?)
data class Reputation(val address: String, val confidence: Int, val reports: Int)
data class IpReport(
    val ipv4: Lookup<String>,
    val ipv6: Lookup<String>,
    val metadataAddress: String?,
    val metadata: Lookup<IpMetadata>?,
    val reputation: Lookup<Reputation>?,
    val transport: String,
    val time: Instant,
)

class IpRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(9, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build(),
    private val ipv4Endpoint: HttpUrl = "https://api.ipify.org/?format=json".toHttpUrl(),
    private val ipv6Endpoint: HttpUrl = "https://api6.ipify.org/?format=json".toHttpUrl(),
    private val metadataEndpoint: HttpUrl = "https://ipwho.is/".toHttpUrl(),
    private val reputationEndpoint: HttpUrl = "https://api.abuseipdb.com/api/v2/check".toHttpUrl(),
) {
    suspend fun detect(online: Boolean, transport: String, key: String?): IpReport = coroutineScope {
        val time = Instant.now()
        if (!online) {
            val offline = Lookup.Failed(LookupFailure.Offline)
            return@coroutineScope IpReport(offline, offline, null, null, null, transport, time)
        }
        val v4 = async { lookup(Request.Builder().url(ipv4Endpoint).build()) { parseAddress(it, false) } }
        val v6 = async { ipv6() }
        val v4Result = v4.await()
        val address = (v4Result as? Lookup.Found)?.value ?: (v6.await() as? Lookup.Found)?.value
            ?: return@coroutineScope IpReport(v4Result, v6.await(), null, null, null, transport, time)

        val metadata = async {
            val url = metadataEndpoint.newBuilder().addPathSegment(address).build()
            lookup(Request.Builder().url(url).build()) { json ->
                if (!json.optBoolean("success") || !sameAddress(json.optString("ip"), address)) throw JSONException("IP mismatch")
                val connection = json.optJSONObject("connection")
                val result = IpMetadata(
                    json.value("country"), json.value("region"),
                    connection?.optLong("asn")?.takeIf { it > 0 }?.let { "AS$it" },
                    connection?.value("isp") ?: connection?.value("org"),
                )
                if (result == IpMetadata(null, null, null, null)) throw JSONException("Missing metadata")
                result
            }
        }
        val reputation = async {
            if (key.isNullOrBlank()) return@async null
            val url = reputationEndpoint.newBuilder()
                .addQueryParameter("ipAddress", address)
                .addQueryParameter("maxAgeInDays", "30")
                .build()
            lookup(Request.Builder().url(url).header("Key", key).header("Accept", "application/json").build()) {
                val data = it.getJSONObject("data")
                val score = data.getInt("abuseConfidenceScore")
                val reports = data.getInt("totalReports")
                if (!sameAddress(data.getString("ipAddress"), address) || score !in 0..100 || reports < 0) {
                    throw JSONException("Invalid reputation")
                }
                Reputation(address, score, reports)
            }
        }

        IpReport(v4Result, v6.await(), address, metadata.await(), reputation.await(), transport, time)
    }

    suspend fun ipv6(): Lookup<String> =
        lookup(Request.Builder().url(ipv6Endpoint).build()) { parseAddress(it, true) }

    private fun parseAddress(data: JSONObject, ipv6: Boolean): String {
        val address = InetAddresses.forString(data.getString("ip"))
        if (ipv6 && address !is Inet6Address || !ipv6 && address !is Inet4Address ||
            address.isAnyLocalAddress || address.isLoopbackAddress ||
            address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress
        ) {
            throw JSONException("Invalid address family or scope")
        }
        return InetAddresses.toAddrString(address)
    }

    private suspend fun <T> lookup(request: Request, parse: (JSONObject) -> T): Lookup<T> = try {
        val reply = execute(request)
        when (reply.code) {
            200 -> Lookup.Found(parse(JSONObject(reply.body)))
            401, 403 -> Lookup.Failed(LookupFailure.Unauthorized)
            429 -> Lookup.Failed(LookupFailure.RateLimited)
            else -> Lookup.Failed(LookupFailure.Unavailable)
        }
    } catch (_: InterruptedIOException) {
        Lookup.Failed(LookupFailure.Timeout)
    } catch (_: UnknownHostException) {
        Lookup.Failed(LookupFailure.Dns)
    } catch (_: javax.net.ssl.SSLException) {
        Lookup.Failed(LookupFailure.Tls)
    } catch (_: IOException) {
        Lookup.Failed(LookupFailure.Unavailable)
    } catch (_: JSONException) {
        Lookup.Failed(LookupFailure.InvalidResponse)
    } catch (_: IllegalArgumentException) {
        Lookup.Failed(LookupFailure.InvalidResponse)
    }

    private data class Reply(val code: Int, val body: String)

    private suspend fun execute(request: Request): Reply = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val reply = response.use {
                        val source = it.body?.source()
                        val tooLarge = it.isSuccessful && source?.request(65_537L) == true
                        val body = if (it.isSuccessful && !tooLarge) source?.readUtf8() else null
                        Reply(it.code, body.orEmpty())
                    }
                    continuation.resume(reply)
                } catch (error: IOException) {
                    continuation.resumeWithException(error)
                }
            }
        })
    }

    private fun sameAddress(first: String, second: String) =
        InetAddresses.forString(first) == InetAddresses.forString(second)

    private fun JSONObject.value(key: String) = optString(key).takeIf { !isNull(key) && it.isNotBlank() }
}
