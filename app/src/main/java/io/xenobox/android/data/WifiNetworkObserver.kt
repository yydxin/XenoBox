package io.xenobox.android.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL
import android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET
import android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN
import android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED
import android.net.NetworkCapabilities.TRANSPORT_VPN
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Observes only networks Android exposes to this application. */
internal class WifiNetworkObserver(context: Context) {
    private val app = context.applicationContext
    private val wifi = app.getSystemService(WifiManager::class.java)
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION")
    fun observe(includeSsid: Boolean): Flow<WifiNetworkState> = callbackFlow {
        val manager = connectivity
        val lock = Any()
        val slots = WifiNetworkSlots()
        val links = linkedMapOf<Long, ObservedWifiNetwork>()
        val blockedLinks = mutableSetOf<Long>()
        var capabilities = readDeviceCapabilities()
        var locationEnabled = includeSsid && locationIsEnabled()
        var observingWifi = false
        var defaultNetworkId: Long? = null
        var defaultNetwork = AppDefaultNetwork.UNKNOWN

        // Called with the lock held, since network callbacks and settings updates use different threads.
        fun publish() {
            fun visible(id: Long?): ObservedWifiNetwork? = links[id]?.let { link ->
                link.copy(
                    ssid = link.ssid.takeIf { locationEnabled },
                    availability = if (id in blockedLinks) WifiAvailability.BLOCKED else link.availability,
                )
            }
            val (firstId, secondId) = slots.update(links.keys)
            trySend(WifiNetworkState(
                first = visible(firstId),
                second = visible(secondId),
                defaultNetwork = defaultNetwork,
                defaultNetworkId = defaultNetworkId,
                capabilities = capabilities,
                observingWifi = observingWifi,
                locationEnabled = locationEnabled,
            ))
        }

        fun readDefaultNetwork() {
            val reading = runCatching {
                val current = manager?.activeNetwork
                val kind = if (current == null) AppDefaultNetwork.NONE else
                    manager?.getNetworkCapabilities(current).defaultNetworkKind()
                current?.networkHandle to kind
            }.getOrNull()
            defaultNetworkId = reading?.first
            defaultNetwork = reading?.second ?: AppDefaultNetwork.UNKNOWN
        }

        val wifiEvents = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = synchronized(lock) {
                val id = network.networkHandle
                links.getOrPut(id) { ObservedWifiNetwork(id) }
                publish()
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = synchronized(lock) {
                val id = network.networkHandle
                val link = caps.toObservedWifi(id, includeSsid)
                if (link != null) links[id] = link else links.remove(id)
                publish()
            }

            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) = synchronized(lock) {
                val id = network.networkHandle
                if (blocked) blockedLinks.add(id) else blockedLinks.remove(id)
                publish()
            }

            override fun onLost(network: Network) = synchronized(lock) {
                val id = network.networkHandle
                links.remove(id)
                blockedLinks.remove(id)
                publish()
            }
        }
        val wifiCallback = if (Build.VERSION.SDK_INT >= 31 && includeSsid) locationAware(wifiEvents) else wifiEvents
        val defaultCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = synchronized(lock) {
                if (defaultNetworkId != network.networkHandle) {
                    defaultNetworkId = network.networkHandle
                    defaultNetwork = AppDefaultNetwork.UNKNOWN
                    publish()
                }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = synchronized(lock) {
                defaultNetworkId = network.networkHandle
                defaultNetwork = caps.defaultNetworkKind()
                publish()
            }

            override fun onLost(network: Network) = synchronized(lock) {
                if (defaultNetworkId == network.networkHandle) {
                    defaultNetworkId = null
                    defaultNetwork = AppDefaultNetwork.NONE
                    publish()
                }
            }
        }
        val request = NetworkRequest.Builder()
            .addTransportType(TRANSPORT_WIFI)
            .addCapability(NET_CAPABILITY_NOT_VPN)
            .build()
        val defaultRegistered = synchronized(lock) {
            observingWifi = manager != null && runCatching {
                manager.registerNetworkCallback(request, wifiCallback)
            }.isSuccess
            val registered = Build.VERSION.SDK_INT >= 24 && manager != null && runCatching {
                manager.registerDefaultNetworkCallback(defaultCallback)
            }.isSuccess
            if (manager != null) readDefaultNetwork()
            publish()
            registered
        }

        fun refreshDevice(readLegacyDefault: Boolean = false) {
            val latestCapabilities = readDeviceCapabilities()
            val latestLocation = includeSsid && locationIsEnabled()
            synchronized(lock) {
                capabilities = latestCapabilities
                locationEnabled = latestLocation
                if (readLegacyDefault) readDefaultNetwork()
                publish()
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refreshDevice(readLegacyDefault = intent.action == ConnectivityManager.CONNECTIVITY_ACTION)
            }
        }
        val receiverRegistered = runCatching {
            val filter = IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION).apply {
                if (includeSsid) addAction(LocationManager.MODE_CHANGED_ACTION)
                if (manager != null && !defaultRegistered) addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            }
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }.isSuccess

        // Android exposes a getter for the multi-internet mode, with no public mode-change callback.
        val modeRefresh = if (Build.VERSION.SDK_INT >= 33) launch {
            while (isActive) {
                delay(4_000)
                refreshDevice()
            }
        } else null

        awaitClose {
            modeRefresh?.cancel()
            if (receiverRegistered) runCatching { app.unregisterReceiver(receiver) }
            if (defaultRegistered) runCatching { manager?.unregisterNetworkCallback(defaultCallback) }
            if (observingWifi) runCatching { manager?.unregisterNetworkCallback(wifiCallback) }
        }
    }.conflate().distinctUntilChanged()

    private fun locationIsEnabled(): Boolean = Build.VERSION.SDK_INT >= 31 && runCatching {
        app.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
    }.getOrDefault(false)

    private fun readDeviceCapabilities(): WifiDeviceCapabilities {
        val manager = wifi ?: return WifiDeviceCapabilities()
        val enabled = runCatching {
            when (manager.wifiState) {
                WifiManager.WIFI_STATE_ENABLED -> true
                WifiManager.WIFI_STATE_DISABLED -> false
                else -> null
            }
        }.getOrNull()
        val localOnly = if (Build.VERSION.SDK_INT >= 31) runCatching {
            manager.isStaConcurrencyForLocalOnlyConnectionsSupported
        }.getOrNull() else null
        val multiInternet = if (Build.VERSION.SDK_INT >= 33) runCatching {
            manager.isStaConcurrencyForMultiInternetSupported
        }.getOrNull() else null
        val mode = if (Build.VERSION.SDK_INT >= 33 && multiInternet == true) runCatching {
            when (manager.staConcurrencyForMultiInternetMode) {
                WifiManager.WIFI_MULTI_INTERNET_MODE_DISABLED -> WifiInternetMode.DISABLED
                WifiManager.WIFI_MULTI_INTERNET_MODE_DBS_AP -> WifiInternetMode.SAME_AP
                WifiManager.WIFI_MULTI_INTERNET_MODE_MULTI_AP -> WifiInternetMode.MULTIPLE_APS
                else -> null
            }
        }.getOrNull() else null
        return WifiDeviceCapabilities(enabled, localOnly, multiInternet, mode)
    }
}

private fun NetworkCapabilities?.defaultNetworkKind(): AppDefaultNetwork = when {
    this == null -> AppDefaultNetwork.UNKNOWN
    hasTransport(TRANSPORT_VPN) -> AppDefaultNetwork.VPN
    !hasCapability(NET_CAPABILITY_NOT_VPN) -> AppDefaultNetwork.UNKNOWN
    hasTransport(TRANSPORT_WIFI) -> AppDefaultNetwork.WIFI
    else -> AppDefaultNetwork.OTHER
}

private fun NetworkCapabilities.toObservedWifi(id: Long, includeSsid: Boolean): ObservedWifiNetwork? {
    if (!hasTransport(TRANSPORT_WIFI) || hasTransport(TRANSPORT_VPN) || !hasCapability(NET_CAPABILITY_NOT_VPN)) return null
    val info = if (Build.VERSION.SDK_INT >= 29) transportInfo as? WifiInfo else null
    val ssid = if (Build.VERSION.SDK_INT >= 31 && includeSsid) {
        info?.ssid?.takeUnless { it == WifiManager.UNKNOWN_SSID }
            ?.removeSurrounding("\"")?.takeIf { it.isNotBlank() }
    } else null
    val signal = info?.rssi?.takeIf { it in -126..-1 }
        ?: if (Build.VERSION.SDK_INT >= 29) signalStrength.takeIf { it in -126..-1 } else null
    val availability = when {
        hasCapability(NET_CAPABILITY_CAPTIVE_PORTAL) -> WifiAvailability.CAPTIVE_PORTAL
        hasCapability(NET_CAPABILITY_VALIDATED) -> WifiAvailability.VALIDATED
        hasCapability(NET_CAPABILITY_INTERNET) -> WifiAvailability.UNVALIDATED
        else -> WifiAvailability.LOCAL_ONLY
    }
    return ObservedWifiNetwork(id, ssid, signal, availability)
}

@RequiresApi(31)
private fun locationAware(delegate: ConnectivityManager.NetworkCallback) =
    object : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
        override fun onAvailable(network: Network) = delegate.onAvailable(network)
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
            delegate.onCapabilitiesChanged(network, caps)
        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) =
            delegate.onBlockedStatusChanged(network, blocked)
        override fun onLost(network: Network) = delegate.onLost(network)
    }
