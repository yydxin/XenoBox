package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.*
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.http.HttpBean
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.naive.NaiveBean
import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.fmt.trojan_go.TrojanGoBean
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.v2ray.isTLS
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.bg.ServiceDiagnostics
import io.xenobox.android.data.ConnectionErrorClassifier
import io.xenobox.android.data.SubscriptionHistory
import io.xenobox.android.data.SubscriptionUpdate
import kotlinx.coroutines.*
import java.net.Inet4Address
import java.net.InetAddress
import java.util.*
import java.util.concurrent.atomic.AtomicInteger

@Suppress("EXPERIMENTAL_API_USAGE")
abstract class GroupUpdater {

    abstract suspend fun doUpdate(
        proxyGroup: ProxyGroup,
        subscription: SubscriptionBean,
        userInterface: GroupManager.Interface?,
        byUser: Boolean
    )

    data class Progress(
        var max: Int
    ) {
        var progress by AtomicInteger()
    }

    protected suspend fun forceResolve(
        profiles: List<AbstractBean>, groupId: Long?
    ) = coroutineScope {
        val ipv6Mode = DataStore.ipv6Mode
        val progress = Progress(profiles.size)
        if (groupId != null) {
            GroupUpdater.progress[groupId] = progress
            GroupManager.postReload(groupId)
        }
        val ipv6First = ipv6Mode >= IPv6Mode.PREFER

        for (profile in profiles) {
            when (profile) {
                // SNI rewrite unsupported
                is NaiveBean -> continue
            }

            if (profile.serverAddress.isIpAddress()) continue

            launch(lookupDispatcher) {
                try {
                    val network = SagerNet.underlyingNetwork
                    val results = if (
                        network != null &&
                        DataStore.enableFakeDns &&
                        DataStore.serviceState.started &&
                        DataStore.serviceMode == Key.MODE_VPN
                    ) {
                        // FakeDNS
                        network.getAllByName(profile.serverAddress)
                            .filterNotNull()
                    } else {
                        // System DNS is enough (when VPN connected, it uses v2ray-core)
                        InetAddress.getAllByName(profile.serverAddress).filterNotNull()
                    }
                    if (results.isEmpty()) error("empty response")
                    rewriteAddress(profile, results, ipv6First)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Logs.d("Subscription DNS lookup failed (${e.javaClass.simpleName})")
                }
                if (groupId != null) {
                    synchronized(progress) { progress.progress++ }
                    GroupManager.postReload(groupId)
                }
            }
        }
    }

    protected fun rewriteAddress(
        bean: AbstractBean, addresses: List<InetAddress>, ipv6First: Boolean
    ) {
        val address = addresses.sortedBy { (it is Inet4Address) xor ipv6First }[0].hostAddress

        with(bean) {
            when (this) {
                is HttpBean -> {
                    if (isTLS() && sni.isBlank()) sni = bean.serverAddress
                }
                is StandardV2RayBean -> {
                    when (security) {
                        "tls" -> if (sni.isBlank()) sni = bean.serverAddress
                    }
                }
                is TrojanBean -> {
                    if (sni.isBlank()) sni = bean.serverAddress
                }
                is TrojanGoBean -> {
                    if (sni.isBlank()) sni = bean.serverAddress
                }
                is HysteriaBean -> {
                    if (sni.isBlank()) sni = bean.serverAddress
                }
            }

            bean.serverAddress = address
        }
    }

    companion object {

        @OptIn(ExperimentalCoroutinesApi::class)
        private val lookupDispatcher = Dispatchers.IO.limitedParallelism(5)

        val updating = Collections.synchronizedSet<Long>(mutableSetOf())
        val progress = Collections.synchronizedMap<Long, Progress>(mutableMapOf())

        fun startUpdate(proxyGroup: ProxyGroup, byUser: Boolean) {
            runOnDefaultDispatcher {
                executeUpdate(proxyGroup, byUser)
            }
        }

        suspend fun executeUpdate(
            proxyGroup: ProxyGroup, byUser: Boolean, interaction: GroupManager.Interface? = GroupManager.userInterface
        ): Boolean {
            if (!updating.add(proxyGroup.id)) return false
            try {
                GroupManager.postReload(proxyGroup.id)
                val subscription = checkNotNull(proxyGroup.subscription)
                val connected = DataStore.serviceState.connected
                if (byUser && !connected && (subscription.updateWhenConnectedOnly || subscription.link.startsWith("http://")) &&
                    interaction?.confirm(app.getString(R.string.update_subscription_warning)) != true) return false
                RawUpdater.doUpdate(proxyGroup, subscription, interaction, byUser)
                if (subscription.postUpdatePipeline == true) {
                    // Opt-in cleanup: test the refreshed group, drop dead
                    // nodes and order by delay. A pipeline failure must not
                    // turn a successful subscription update into a failure.
                    try {
                        io.xenobox.android.data.SubscriptionPipeline.run(proxyGroup.id)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Logs.w("Post-update pipeline failed (${error.javaClass.simpleName})")
                    }
                }
                return true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Logs.w("Subscription update failed (${error.javaClass.simpleName})")
                val classification = ConnectionErrorClassifier.classify(error)
                val recognized = ServiceDiagnostics.safeCoreDetails(error.message.orEmpty())
                val reason = listOf(classification.title, error.javaClass.simpleName, recognized)
                    .filter(String::isNotBlank).joinToString(" · ")
                SubscriptionHistory.record(app, SubscriptionUpdate(proxyGroup.id, System.currentTimeMillis(), failure = reason))
                interaction?.onUpdateFailure(proxyGroup, reason)
                return false
            } finally {
                withContext(NonCancellable) { finishUpdate(proxyGroup) }
            }
        }


        suspend fun finishUpdate(proxyGroup: ProxyGroup) {
            updating.remove(proxyGroup.id)
            progress.remove(proxyGroup.id)
            GroupManager.postUpdate(proxyGroup.id)
        }

    }

}
