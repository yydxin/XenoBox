package io.xenobox.android.data

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import libcore.Libcore
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink

internal object NetworkMeasurements {
    const val Host = "speed.cloudflare.com"
    const val DownloadBytes = 12_000_000L
    const val UploadBytes = 4_000_000L
    private val client = OkHttpClient.Builder().followRedirects(false).callTimeout(28, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).writeTimeout(8, TimeUnit.SECONDS).build()

    suspend fun delaySamples(): List<Long> {
        // Exclude the warm-up request so connection establishment does not dominate the HTTPS jitter estimate.
        timedPing()
        return List(5) { timedPing() }
    }

    private suspend fun timedPing(): Long {
        val start = System.nanoTime()
        return request(Request.Builder().url("https://$Host/__down?bytes=1")
            .header("Cache-Control", "no-cache").build()) {
            accept(it)
            if ((it.body?.byteStream()?.read() ?: -1) == -1) {
                throw IOException("Empty latency response")
            }
            (System.nanoTime() - start) / 1_000_000L
        }
    }

    suspend fun transfer(upload: Boolean, report: (Long, Long, Long) -> Unit): Long {
        val expected = if (upload) UploadBytes else DownloadBytes
        val start = System.nanoTime()
        var last = start
        var sent = 0L
        fun sample(delta: Long, force: Boolean = false) {
            sent += delta
            val now = System.nanoTime()
            if (force || now - last >= 170_000_000L) {
                report(sent, expected, bytesPerSecond(sent, now - start))
                last = now
            }
        }
        if (upload) {
            val body = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaType()
                override fun contentLength() = expected
                override fun isOneShot() = true
                override fun writeTo(sink: BufferedSink) {
                    val buffer = ByteArray(16_384)
                    while (sent < expected) {
                        val size = minOf(buffer.size.toLong(), expected - sent).toInt()
                        sink.write(buffer, 0, size)
                        sample(size.toLong())
                    }
                }
            }
            request(Request.Builder().url("https://$Host/__up").post(body).build(), ::accept)
        } else {
            request(Request.Builder().url("https://$Host/__down?bytes=$expected").build()) { response ->
                accept(response)
                val source = checkNotNull(response.body).byteStream()
                val buffer = ByteArray(16_384)
                while (sent < expected) {
                    val size = source.read(buffer, 0, minOf(expected - sent, buffer.size.toLong()).toInt())
                    if (size == -1) throw IOException("Truncated response")
                    sample(size.toLong())
                }
            }
        }
        sample(0, force = true)
        return bytesPerSecond(sent, System.nanoTime() - start)
    }

    suspend fun dns() = runInterruptible(Dispatchers.IO) {
        val count = InetAddress.getAllByName(Host).size
        "$count 个地址"
    }

    suspend fun tcp() = runInterruptible(Dispatchers.IO) {
        val address = InetAddress.getByName(Host)
        val start = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(address, 443), 4_000) }
        "${(System.nanoTime() - start) / 1_000_000L} ms"
    }

    suspend fun https() = request(Request.Builder().url("https://$Host/__down?bytes=1").build()) {
        accept(it)
        "HTTP ${it.code}"
    }

    fun privateDns(context: Context): String? {
        if (Build.VERSION.SDK_INT < 28) return null
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val properties = manager.getLinkProperties(manager.activeNetwork) ?: return null
        return when {
            !properties.isPrivateDnsActive -> "Android 未报告此连接启用私有 DNS"
            properties.privateDnsServerName != null -> "严格模式 · ${properties.privateDnsServerName}"
            else -> "自动模式 · Android 报告私有 DNS 已启用"
        }
    }

    suspend fun nat(server: String) = runInterruptible(Dispatchers.IO) {
        val result = checkNotNull(Libcore.stunTest(server))
        if (!result.success) throw StunFailure(result.text.orEmpty().take(400))
        result.text.orEmpty().take(500).ifBlank { "已收到 STUN 响应" }
    }

    fun failure(error: Exception): String = when (error) {
        is CancellationException -> throw error
        is SocketTimeoutException, is java.io.InterruptedIOException -> "请求超时"
        is StunFailure -> error.message?.takeIf(String::isNotBlank) ?: "未收到可用的 STUN 响应"
        is UnknownHostException -> "无法解析服务器"
        is javax.net.ssl.SSLException -> "TLS 握手失败"
        is ProbeHttpException -> "HTTP ${error.status}"
        is IOException -> "连接或响应异常"
        else -> "检测未完成"
    }

    private fun bytesPerSecond(bytes: Long, nanos: Long) = (bytes * 1_000_000_000L / nanos.coerceAtLeast(1L))

    private fun accept(response: Response) {
        if (!response.isSuccessful) throw ProbeHttpException(response.code)
    }

    private suspend fun <T> request(request: Request, transform: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        continuation.resume(response.use(transform))
                    } catch (error: Exception) {
                        continuation.resumeWithException(error)
                    }
                }
            })
        }

    private class StunFailure(message: String) : IOException(message)

    private class ProbeHttpException(val status: Int) : IOException()
}
