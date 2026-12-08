package io.xenobox.android.data

import android.os.SystemClock
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.proto.UrlTest
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.fmt.AbstractBean
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive

/**
 * Shared batch tester behind the configuration page's TCPing / URL Test
 * actions and the post-update subscription pipeline.
 *
 * Result status codes match the long-standing storage semantics:
 * 1 = success, 2 = timeout, 3 = failure (0 = never tested).
 *
 * In URL Test mode, profiles whose bean supports TCPing are pre-screened
 * with a plain TCP connect first: a profile that cannot even establish TCP
 * is recorded as failed right away and never reaches the (much slower)
 * URL test. Profiles that cannot TCPing go straight to the URL test.
 * Standalone TCPing mode is unchanged: it only runs the TCP connect.
 */
internal object GroupTester {

    suspend fun testProfiles(
        list: List<ProxyEntity>,
        url: Boolean,
        progress: (Int, Int) -> Unit,
    ): Int {
        val candidates = if (url) list else list.filter { canTCPing(it) }
        val completed = AtomicInteger()
        progress(0, candidates.size)
        if (candidates.isEmpty()) return 0

        suspend fun record(item: ProxyEntity, result: Triple<Int, Int, String?>) {
            SagerDatabase.proxyDao.updateTest(item.id, result.first, result.second, result.third)
            progress(completed.incrementAndGet(), candidates.size)
        }

        if (!url) {
            runConcurrent(candidates) { item ->
                record(item, runTcp(item))
            }
            return candidates.size
        }

        val preScreen = candidates.filter { canTCPing(it) }
        val direct = candidates - preScreen.toSet()
        val survivors = ArrayList<ProxyEntity>()
        val survivorLock = Any()
        runConcurrent(preScreen) { item ->
            val result = runTcp(item)
            if (result.first == 1) {
                synchronized(survivorLock) { survivors.add(item) }
            } else {
                // TCP unreachable: final failure, no URL test is attempted.
                record(item, result)
            }
        }
        runConcurrent(survivors + direct) { item ->
            record(item, runUrl(item))
        }
        return candidates.size
    }

    private fun canTCPing(item: ProxyEntity): Boolean =
        runCatching { item.requireBean().canTCPing() }.getOrDefault(false)

    private suspend fun runConcurrent(
        items: List<ProxyEntity>,
        worker: suspend (ProxyEntity) -> Unit,
    ) = coroutineScope {
        if (items.isEmpty()) return@coroutineScope
        val next = AtomicInteger()
        List(minOf(items.size, DataStore.connectionTestConcurrent.coerceIn(1, 12))) {
            async(Dispatchers.IO) {
                while (true) {
                    ensureActive()
                    val item = items.getOrNull(next.getAndIncrement()) ?: break
                    worker(item)
                }
            }
        }.awaitAll()
    }

    private fun runTcp(item: ProxyEntity): Triple<Int, Int, String?> = try {
        Triple(1, tcpDelay(item.requireBean()), null)
    } catch (e: CancellationException) {
        throw e
    } catch (_: SocketTimeoutException) {
        Triple(2, 0, "连接超时")
    } catch (_: Exception) {
        Triple(3, 0, "连接失败")
    }

    private suspend fun runUrl(item: ProxyEntity): Triple<Int, Int, String?> = try {
        Triple(1, UrlTest().doTest(item), null)
    } catch (e: CancellationException) {
        throw e
    } catch (_: SocketTimeoutException) {
        Triple(2, 0, "连接超时")
    } catch (_: Exception) {
        Triple(3, 0, "连接失败")
    }

    private fun tcpDelay(bean: AbstractBean): Int {
        val network = SagerNet.underlyingNetwork
        val address = network?.getAllByName(bean.serverAddress)?.firstOrNull()
        val target = address?.let { InetSocketAddress(it, bean.serverPort) }
            ?: InetSocketAddress(bean.serverAddress, bean.serverPort)
        val start = SystemClock.elapsedRealtime()
        (network?.socketFactory?.createSocket() ?: Socket()).use { it.connect(target, 3_000) }
        return (SystemClock.elapsedRealtime() - start).toInt()
    }
}
