package io.xenobox.android.data

internal enum class WifiInternetMode { DISABLED, SAME_AP, MULTIPLE_APS }

internal data class WifiDeviceCapabilities(
    val wifiEnabled: Boolean? = null,
    val localOnlyConcurrency: Boolean? = null,
    val multiInternetConcurrency: Boolean? = null,
    val multiInternetMode: WifiInternetMode? = null,
)

internal enum class AppDefaultNetwork { UNKNOWN, NONE, WIFI, VPN, OTHER }

internal enum class WifiAvailability { UNKNOWN, BLOCKED, CAPTIVE_PORTAL, VALIDATED, UNVALIDATED, LOCAL_ONLY }

internal enum class WifiNetworkRole { PRIMARY, SECONDARY }

/** User configuration is independent of observed links and Android's current default network. */
internal data class WifiPurposeConfiguration(
    val selected: WifiNetworkRole? = null,
    val saved: WifiNetworkRole? = null,
    val applied: WifiNetworkRole? = null,
)

internal data class ObservedWifiNetwork(
    val id: Long,
    val ssid: String? = null,
    val signalDbm: Int? = null,
    val availability: WifiAvailability = WifiAvailability.UNKNOWN,
)

internal data class WifiNetworkState(
    val first: ObservedWifiNetwork? = null,
    val second: ObservedWifiNetwork? = null,
    val defaultNetwork: AppDefaultNetwork = AppDefaultNetwork.UNKNOWN,
    val defaultNetworkId: Long? = null,
    val capabilities: WifiDeviceCapabilities = WifiDeviceCapabilities(),
    val purposeConfiguration: WifiPurposeConfiguration = WifiPurposeConfiguration(),
    val observingWifi: Boolean = false,
    val locationEnabled: Boolean = false,
) {
    fun isAppDefault(link: ObservedWifiNetwork): Boolean =
        defaultNetwork == AppDefaultNetwork.WIFI && defaultNetworkId == link.id
}

/** Retains card assignments while a link remains visible, including when its neighbour disconnects. */
internal class WifiNetworkSlots {
    private val slots = arrayOfNulls<Long>(2)

    fun update(visibleIds: Set<Long>): Pair<Long?, Long?> {
        for (index in slots.indices) {
            if (slots[index] !in visibleIds) slots[index] = null
        }
        for (id in visibleIds) {
            if (id in slots) continue
            val vacant = slots.indexOf(null)
            if (vacant < 0) break
            slots[vacant] = id
        }
        return slots[0] to slots[1]
    }
}
