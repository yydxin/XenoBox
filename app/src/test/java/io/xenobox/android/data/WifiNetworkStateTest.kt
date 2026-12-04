package io.xenobox.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiNetworkStateTest {
    @Test
    fun connectedNetworksRetainTheirSlotsWhenAnotherNetworkDrops() {
        val slots = WifiNetworkSlots()
        assertEquals(11L to 22L, slots.update(linkedSetOf(11L, 22L)))
        assertEquals(null to 22L, slots.update(setOf(22L)))
        assertEquals(33L to 22L, slots.update(linkedSetOf(22L, 33L)))
        assertEquals(null to null, slots.update(emptySet()))
    }

    @Test
    fun onlyTheObservedPhysicalDefaultGetsTheAppDefaultRole() {
        val wifi = ObservedWifiNetwork(id = 11L)
        val state = WifiNetworkState(first = wifi, defaultNetworkId = wifi.id)

        assertTrue(state.copy(defaultNetwork = AppDefaultNetwork.WIFI).isAppDefault(wifi))
        assertFalse(state.copy(defaultNetwork = AppDefaultNetwork.VPN).isAppDefault(wifi))
        assertFalse(state.copy(defaultNetwork = AppDefaultNetwork.WIFI, defaultNetworkId = 22L).isAppDefault(wifi))
        assertFalse(state.isAppDefault(wifi))
    }

    @Test
    fun supportedConcurrentWifiDoesNotImplyApplicationRoleConfiguration() {
        val state = WifiNetworkState(
            first = ObservedWifiNetwork(11L),
            second = ObservedWifiNetwork(22L),
            capabilities = WifiDeviceCapabilities(multiInternetConcurrency = true),
        )

        assertNull(state.purposeConfiguration.selected)
        assertNull(state.purposeConfiguration.saved)
        assertNull(state.purposeConfiguration.applied)
    }
}
