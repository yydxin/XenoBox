package io.nekohasekai.sagernet.database

import android.os.Binder
import androidx.preference.PreferenceDataStore
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.VpnService
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import io.nekohasekai.sagernet.database.preference.RoomPreferenceDataStore
import io.nekohasekai.sagernet.ktx.boolean
import io.nekohasekai.sagernet.ktx.long
import io.nekohasekai.sagernet.ktx.parsePort
import io.nekohasekai.sagernet.ktx.string
import io.nekohasekai.sagernet.ktx.stringToInt
import io.nekohasekai.sagernet.ktx.stringToIntIfExists
import moe.matsuri.nb4a.TempDatabase

object DataStore : OnPreferenceDataStoreChangeListener {

    // share service state in main & bg process
    @Volatile
    var serviceState = BaseService.State.Idle

    val configurationStore = RoomPreferenceDataStore(PublicDatabase.kvPairDao)
    val profileCacheStore = RoomPreferenceDataStore(TempDatabase.profileCacheDao)

    // last used, but may not be running
    var currentProfile by configurationStore.long(Key.PROFILE_CURRENT)

    var selectedProxy by configurationStore.long(Key.PROFILE_ID)
    var selectedGroup by configurationStore.long(Key.PROFILE_GROUP) { currentGroupId() } // "ungrouped" group id = 1

    // only in bg process
    @Volatile var vpnService: VpnService? = null
    @Volatile var baseService: BaseService.Interface? = null

    // main

    var runningTest = false

    fun currentGroupId(): Long {
        val currentSelected = configurationStore.getLong(Key.PROFILE_GROUP, -1)
        if (currentSelected > 0L) return currentSelected
        val groups = SagerDatabase.groupDao.allGroups()
        if (groups.isNotEmpty()) {
            val groupId = (groups.firstOrNull { it.ungrouped } ?: groups[0]).id
            selectedGroup = groupId
            return groupId
        }
        val groupId = SagerDatabase.groupDao.createGroup(ProxyGroup(ungrouped = true))
        selectedGroup = groupId
        return groupId
    }

    fun currentGroup(): ProxyGroup {
        var group: ProxyGroup? = null
        val currentSelected = configurationStore.getLong(Key.PROFILE_GROUP, -1)
        if (currentSelected > 0L) {
            group = SagerDatabase.groupDao.getById(currentSelected)
        }
        if (group != null) return group
        val groups = SagerDatabase.groupDao.allGroups()
        if (groups.isEmpty()) {
            group = ProxyGroup(ungrouped = true).apply {
                id = SagerDatabase.groupDao.createGroup(this)
            }
        } else {
            group = groups.firstOrNull { it.ungrouped } ?: groups[0]
        }
        selectedGroup = group.id
        return group
    }

    /**
     * Standalone (non-subscription) imports always land in the fixed local
     * "ungrouped" group, identified by its stable [ProxyGroup.ungrouped] flag
     * rather than by display name or list position. Previously this returned
     * whichever BASIC group happened to be current or first, so imports could
     * land in a named local group, and it crashed when no BASIC group existed.
     */
    fun selectedGroupForImport(): Long {
        val groups = SagerDatabase.groupDao.allGroups()
        groups.firstOrNull { it.ungrouped }?.let { return it.id }
        groups.firstOrNull { it.type == GroupType.BASIC }?.let { return it.id }
        return SagerDatabase.groupDao.createGroup(ProxyGroup(ungrouped = true))
    }

    // Global settings are declared in GlobalSettings and accessed through
    // the typed layer (see TypedSettings.kt); storage keys and formats are
    // unchanged from the raw delegates used before.

    var appTLSVersion by TypedSettingDelegate(GlobalSettings.AppTLSVersion)
    var enableClashAPI by TypedSettingDelegate(GlobalSettings.EnableClashAPI)
    var showBottomBar by TypedSettingDelegate(GlobalSettings.ShowBottomBar)

    var allowInsecureOnRequest by TypedSettingDelegate(GlobalSettings.AllowInsecureOnRequest)
    var networkChangeResetConnections by TypedSettingDelegate(GlobalSettings.NetworkChangeResetConnections)
    var wakeResetConnections by TypedSettingDelegate(GlobalSettings.WakeResetConnections)

    //

    var isExpert by TypedSettingDelegate(GlobalSettings.IsExpert)
    var appTheme by TypedSettingDelegate(GlobalSettings.AppTheme)
    var nightTheme by TypedSettingDelegate(GlobalSettings.NightTheme)
    var serviceMode by TypedSettingDelegate(GlobalSettings.ServiceMode)

    var trafficSniffing by TypedSettingDelegate(GlobalSettings.TrafficSniffing)
    var resolveDestination by TypedSettingDelegate(GlobalSettings.ResolveDestination)

    var mtu by TypedSettingDelegate(GlobalSettings.Mtu)

    var bypassLan by TypedSettingDelegate(GlobalSettings.BypassLan)
    var bypassLanInCore by TypedSettingDelegate(GlobalSettings.BypassLanInCore)

    var allowAccess by TypedSettingDelegate(GlobalSettings.AllowAccess)
    var speedInterval by TypedSettingDelegate(GlobalSettings.SpeedInterval)
    var showGroupInNotification by TypedSettingDelegate(GlobalSettings.ShowGroupInNotification)

    var globalCustomConfig by TypedSettingDelegate(GlobalSettings.GlobalCustomConfig)

    var remoteDns by TypedSettingDelegate(GlobalSettings.RemoteDns)
    var directDns by TypedSettingDelegate(GlobalSettings.DirectDns)
    var enableDnsRouting by TypedSettingDelegate(GlobalSettings.EnableDnsRouting)
    var enableFakeDns by TypedSettingDelegate(GlobalSettings.EnableFakeDns)

    var rulesProvider by TypedSettingDelegate(GlobalSettings.RulesProvider)
    var logLevel by TypedSettingDelegate(GlobalSettings.LogLevel)
    var logBufSize by TypedSettingDelegate(GlobalSettings.LogBufSize)
    var acquireWakeLock by TypedSettingDelegate(GlobalSettings.AcquireWakeLock)

    // hopefully hashCode = mHandle doesn't change, currently this is true from KitKat to Nougat
    private val userIndex by lazy { Binder.getCallingUserHandle().hashCode() }
    var mixedPort: Int
        get() = getLocalPort(Key.MIXED_PORT, 2080)
        set(value) = saveLocalPort(Key.MIXED_PORT, value)

    fun initGlobal() {
        if (configurationStore.getString(Key.MIXED_PORT) == null) {
            mixedPort = mixedPort
        }
    }


    private fun getLocalPort(key: String, default: Int): Int {
        return parsePort(configurationStore.getString(key), default + userIndex)
    }

    private fun saveLocalPort(key: String, value: Int) {
        configurationStore.putString(key, "$value")
    }

    var ipv6Mode by TypedSettingDelegate(GlobalSettings.Ipv6Mode)

    var meteredNetwork by TypedSettingDelegate(GlobalSettings.MeteredNetwork)
    var proxyApps by TypedSettingDelegate(GlobalSettings.ProxyApps)
    var bypass by TypedSettingDelegate(GlobalSettings.BypassMode)
    var individual by TypedSettingDelegate(GlobalSettings.Individual)
    var showDirectSpeed by TypedSettingDelegate(GlobalSettings.ShowDirectSpeed)

    val persistAcrossReboot by TypedSettingDelegate(GlobalSettings.AutoConnect)

    var appendHttpProxy by TypedSettingDelegate(GlobalSettings.AppendHttpProxy)
    var connectionTestURL by TypedSettingDelegate(GlobalSettings.ConnectionTestURL)
    var connectionTestConcurrent by TypedSettingDelegate(GlobalSettings.ConnectionTestConcurrent)
    var alwaysShowAddress by TypedSettingDelegate(GlobalSettings.AlwaysShowAddress)

    var tunImplementation by TypedSettingDelegate(GlobalSettings.TunImplementation)
    var profileTrafficStatistics by TypedSettingDelegate(GlobalSettings.ProfileTrafficStatistics)

    var yacdURL by TypedSettingDelegate(GlobalSettings.YacdURL)

    // protocol

    var globalAllowInsecure by TypedSettingDelegate(GlobalSettings.GlobalAllowInsecure)

    // old cache, DO NOT ADD

    var dirty by profileCacheStore.boolean(Key.PROFILE_DIRTY)
    var editingId by profileCacheStore.long(Key.PROFILE_ID)
    var editingGroup by profileCacheStore.long(Key.PROFILE_GROUP)
    var profileName by profileCacheStore.string(Key.PROFILE_NAME)
    var serverAddress by profileCacheStore.string(Key.SERVER_ADDRESS)
    var serverPort by profileCacheStore.stringToInt(Key.SERVER_PORT)
    var serverPorts by profileCacheStore.string("serverPorts")
    var serverUsername by profileCacheStore.string(Key.SERVER_USERNAME)
    var serverPassword by profileCacheStore.string(Key.SERVER_PASSWORD)
    var serverPassword1 by profileCacheStore.string(Key.SERVER_PASSWORD1)
    var serverMethod by profileCacheStore.string(Key.SERVER_METHOD)

    var sharedStorage by profileCacheStore.string("sharedStorage")

    var serverProtocol by profileCacheStore.string(Key.SERVER_PROTOCOL)
    var serverObfs by profileCacheStore.string(Key.SERVER_OBFS)

    var serverNetwork by profileCacheStore.string(Key.SERVER_NETWORK)
    var serverHost by profileCacheStore.string(Key.SERVER_HOST)
    var serverPath by profileCacheStore.string(Key.SERVER_PATH)
    var serverSNI by profileCacheStore.string(Key.SERVER_SNI)
    var serverEncryption by profileCacheStore.string(Key.SERVER_ENCRYPTION)
    var serverALPN by profileCacheStore.string(Key.SERVER_ALPN)
    var serverCertificates by profileCacheStore.string(Key.SERVER_CERTIFICATES)
    var serverMTU by profileCacheStore.stringToInt(Key.SERVER_MTU)
    var serverHeaders by profileCacheStore.string(Key.SERVER_HEADERS)
    var serverAllowInsecure by profileCacheStore.boolean(Key.SERVER_ALLOW_INSECURE)

    var serverAuthType by profileCacheStore.stringToInt(Key.SERVER_AUTH_TYPE)
    var serverUploadSpeed by profileCacheStore.stringToInt(Key.SERVER_UPLOAD_SPEED)
    var serverDownloadSpeed by profileCacheStore.stringToInt(Key.SERVER_DOWNLOAD_SPEED)
    var serverStreamReceiveWindow by profileCacheStore.stringToIntIfExists(Key.SERVER_STREAM_RECEIVE_WINDOW)
    var serverConnectionReceiveWindow by profileCacheStore.stringToIntIfExists(Key.SERVER_CONNECTION_RECEIVE_WINDOW)
    var serverDisableMtuDiscovery by profileCacheStore.boolean(Key.SERVER_DISABLE_MTU_DISCOVERY)
    var serverHopInterval by profileCacheStore.stringToInt(Key.SERVER_HOP_INTERVAL) { 10 }
    var serverHopIntervalMax by profileCacheStore.stringToInt(Key.SERVER_HOP_INTERVAL_MAX)
    var serverObfsType by profileCacheStore.string(Key.SERVER_OBFS_TYPE)
    var serverObfsMinPacketSize by profileCacheStore.stringToInt(Key.SERVER_OBFS_MIN_PACKET_SIZE)
    var serverObfsMaxPacketSize by profileCacheStore.stringToInt(Key.SERVER_OBFS_MAX_PACKET_SIZE)
    var serverBbrProfile by profileCacheStore.string(Key.SERVER_BBR_PROFILE)
    var serverDisableChromeParrot by profileCacheStore.boolean(Key.SERVER_DISABLE_CHROME_PARROT)
    var serverTlsFragment by profileCacheStore.boolean(Key.SERVER_TLS_FRAGMENT)
    var serverTlsRecordFragment by profileCacheStore.boolean(Key.SERVER_TLS_RECORD_FRAGMENT)
    var serverCertPublicKeySha256 by profileCacheStore.string(Key.SERVER_CERT_PUBLIC_KEY_SHA256)
    var serverEnableECH by profileCacheStore.boolean(Key.SERVER_ENABLE_ECH)
    var serverECHConfig by profileCacheStore.string(Key.SERVER_ECH_CONFIG)
    var serverECHQueryServerName by profileCacheStore.string(Key.SERVER_ECH_QUERY_SERVER_NAME)
    var serverRealmUrl by profileCacheStore.string(Key.SERVER_REALM_URL)
    var serverRealmToken by profileCacheStore.string(Key.SERVER_REALM_TOKEN)
    var serverRealmId by profileCacheStore.string(Key.SERVER_REALM_ID)
    var serverRealmStunServers by profileCacheStore.string(Key.SERVER_REALM_STUN_SERVERS)
    var serverRealmIpVersion by profileCacheStore.stringToInt(Key.SERVER_REALM_IP_VERSION)

    var protocolVersion by profileCacheStore.stringToInt(Key.PROTOCOL_VERSION) { 2 } // default is SOCKS5

    var serverProtocolInt by profileCacheStore.stringToInt(Key.SERVER_PROTOCOL)
    var serverPrivateKey by profileCacheStore.string(Key.SERVER_PRIVATE_KEY)
    var serverInsecureConcurrency by profileCacheStore.stringToInt(Key.SERVER_INSECURE_CONCURRENCY)

    var serverUDPRelayMode by profileCacheStore.string(Key.SERVER_UDP_RELAY_MODE)
    var serverCongestionController by profileCacheStore.string(Key.SERVER_CONGESTION_CONTROLLER)
    var serverDisableSNI by profileCacheStore.boolean(Key.SERVER_DISABLE_SNI)
    var serverReduceRTT by profileCacheStore.boolean(Key.SERVER_REDUCE_RTT)

    var routeName by profileCacheStore.string(Key.ROUTE_NAME)
    var routeDomain by profileCacheStore.string(Key.ROUTE_DOMAIN)
    var routeIP by profileCacheStore.string(Key.ROUTE_IP)
    var routePort by profileCacheStore.string(Key.ROUTE_PORT)
    var routeSourcePort by profileCacheStore.string(Key.ROUTE_SOURCE_PORT)
    var routeNetwork by profileCacheStore.string(Key.ROUTE_NETWORK)
    var routeSource by profileCacheStore.string(Key.ROUTE_SOURCE)
    var routeProtocol by profileCacheStore.string(Key.ROUTE_PROTOCOL)
    var routeOutbound by profileCacheStore.stringToInt(Key.ROUTE_OUTBOUND)
    var routeOutboundRule by profileCacheStore.long(Key.ROUTE_OUTBOUND + "Long")
    var routePackages by profileCacheStore.string(Key.ROUTE_PACKAGES)

    var frontProxy by profileCacheStore.long(Key.GROUP_FRONT_PROXY + "Long")
    var landingProxy by profileCacheStore.long(Key.GROUP_LANDING_PROXY + "Long")
    var frontProxyTmp by profileCacheStore.stringToInt(Key.GROUP_FRONT_PROXY)
    var landingProxyTmp by profileCacheStore.stringToInt(Key.GROUP_LANDING_PROXY)

    var serverConfig by profileCacheStore.string(Key.SERVER_CONFIG)
    var serverCustom by profileCacheStore.string(Key.SERVER_CUSTOM)
    var serverCustomOutbound by profileCacheStore.string(Key.SERVER_CUSTOM_OUTBOUND)

    var groupName by profileCacheStore.string(Key.GROUP_NAME)
    var groupType by profileCacheStore.stringToInt(Key.GROUP_TYPE)
    var groupOrder by profileCacheStore.stringToInt(Key.GROUP_ORDER)
    var groupIsSelector by profileCacheStore.boolean(Key.GROUP_IS_SELECTOR)

    var subscriptionLink by profileCacheStore.string(Key.SUBSCRIPTION_LINK)
    var subscriptionForceResolve by profileCacheStore.boolean(Key.SUBSCRIPTION_FORCE_RESOLVE)
    var subscriptionDeduplication by profileCacheStore.boolean(Key.SUBSCRIPTION_DEDUPLICATION)
    var subscriptionUpdateWhenConnectedOnly by profileCacheStore.boolean(Key.SUBSCRIPTION_UPDATE_WHEN_CONNECTED_ONLY)
    var subscriptionUserAgent by profileCacheStore.string(Key.SUBSCRIPTION_USER_AGENT)
    var subscriptionCustomHeaders by profileCacheStore.string(Key.SUBSCRIPTION_CUSTOM_HEADERS)
    var subscriptionPostUpdatePipeline by profileCacheStore.boolean(Key.SUBSCRIPTION_POST_UPDATE_PIPELINE)
    var subscriptionAutoUpdate by profileCacheStore.boolean(Key.SUBSCRIPTION_AUTO_UPDATE)
    var subscriptionAutoUpdateDelay by profileCacheStore.stringToInt(Key.SUBSCRIPTION_AUTO_UPDATE_DELAY) { 360 }

    var rulesFirstCreate by profileCacheStore.boolean("rulesFirstCreate")

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
    }
}
