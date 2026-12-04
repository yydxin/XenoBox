package io.nekohasekai.sagernet.database

import io.nekohasekai.sagernet.CONNECTION_TEST_URL
import io.nekohasekai.sagernet.IPv6Mode
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.database.preference.RoomPreferenceDataStore
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Strongly typed layer over the global preferences (the values backed by
 * [DataStore.configurationStore] and declared in res/xml/global_preferences.xml).
 *
 * Historically every global setting was accessed through raw string keys: no
 * declared type, no declared default and no validation, so a corrupt or
 * out-of-range stored value silently propagated into the generated core
 * configuration. [GlobalSettings] declares each setting exactly once (key,
 * type, default, and its legal values as a range or an allowed set) and
 * [TypedSettings] performs all reads and writes through those declarations.
 *
 * Compatibility contract: the on-disk representation is unchanged. Keys are
 * the same strings as before, booleans are still stored as booleans, the
 * settings historically written by ListPreference (and read through the old
 * stringToInt delegates) are still stored as decimal strings, and the native
 * int settings are still stored as longs. Existing installs keep their
 * values; only values that were never legal (e.g. a nightTheme of 9) fall
 * back to the declared default instead of leaking through.
 */
enum class SettingStorage {
    /** Stored as a KeyValuePair boolean. */
    BOOLEAN,

    /** Stored as a KeyValuePair long, read back as Int. */
    INT,

    /** Stored as a KeyValuePair string. */
    STRING,

    /** Stored as a decimal string, read back as Int (ListPreference format). */
    STRING_INT,
}

sealed class SettingKey<T>(
    val key: String,
    val defaultValue: T,
    val storage: SettingStorage,
) {

    /**
     * Maps an arbitrary candidate to a legal value for this setting: the
     * value itself when legal, clamped into the declared range when one
     * applies, or [defaultValue] when the value is outside the allowed set.
     * Pure and side-effect free; applied on both the read path (stored
     * garbage falls back instead of propagating) and the write path (illegal
     * writes never reach storage).
     */
    abstract fun sanitize(value: T): T

    internal abstract fun readRaw(store: RoomPreferenceDataStore): T?

    internal abstract fun writeRaw(store: RoomPreferenceDataStore, value: T)
}

class BooleanSetting(key: String, defaultValue: Boolean) :
    SettingKey<Boolean>(key, defaultValue, SettingStorage.BOOLEAN) {

    override fun sanitize(value: Boolean): Boolean = value

    override fun readRaw(store: RoomPreferenceDataStore): Boolean? = store.getBoolean(key)

    override fun writeRaw(store: RoomPreferenceDataStore, value: Boolean) {
        store.putBoolean(key, value)
    }
}

class IntSetting(
    key: String,
    defaultValue: Int,
    storage: SettingStorage,
    private val range: IntRange? = null,
    private val allowedValues: Set<Int>? = null,
) : SettingKey<Int>(key, defaultValue, storage) {

    init {
        require(storage == SettingStorage.INT || storage == SettingStorage.STRING_INT) {
            "IntSetting storage must be INT or STRING_INT"
        }
    }

    override fun sanitize(value: Int): Int = when {
        allowedValues != null -> if (value in allowedValues) value else defaultValue
        range != null -> value.coerceIn(range)
        else -> value
    }

    override fun readRaw(store: RoomPreferenceDataStore): Int? = when (storage) {
        SettingStorage.INT -> store.getInt(key)
        else -> store.getString(key)?.toIntOrNull()
    }

    override fun writeRaw(store: RoomPreferenceDataStore, value: Int) {
        when (storage) {
            SettingStorage.INT -> store.putInt(key, value)
            else -> store.putString(key, value.toString())
        }
    }
}

class StringSetting(
    key: String,
    defaultValue: String,
    private val allowedValues: Set<String>? = null,
) : SettingKey<String>(key, defaultValue, SettingStorage.STRING) {

    override fun sanitize(value: String): String =
        if (allowedValues == null || value in allowedValues) value else defaultValue

    override fun readRaw(store: RoomPreferenceDataStore): String? = store.getString(key)

    override fun writeRaw(store: RoomPreferenceDataStore, value: String) {
        store.putString(key, value)
    }
}

/**
 * Enum-typed setting, stored as the enum constant name. Available for new
 * settings; the pre-existing mode settings keep their historical Int/String
 * representations (see [GlobalSettings]) so stored values stay compatible.
 */
class EnumSetting<E : Enum<E>>(
    key: String,
    defaultValue: E,
    private val values: Array<E>,
) : SettingKey<E>(key, defaultValue, SettingStorage.STRING) {

    override fun sanitize(value: E): E = value

    override fun readRaw(store: RoomPreferenceDataStore): E? =
        store.getString(key)?.let { stored -> values.firstOrNull { it.name == stored } }

    override fun writeRaw(store: RoomPreferenceDataStore, value: E) {
        store.putString(key, value.name)
    }

    companion object {
        inline fun <reified E : Enum<E>> create(key: String, defaultValue: E): EnumSetting<E> =
            EnumSetting(key, defaultValue, enumValues())
    }
}

object TypedSettings {

    fun <T> get(store: RoomPreferenceDataStore, setting: SettingKey<T>): T =
        setting.readRaw(store)?.let(setting::sanitize) ?: setting.defaultValue

    fun <T> set(store: RoomPreferenceDataStore, setting: SettingKey<T>, value: T) {
        setting.writeRaw(store, setting.sanitize(value))
    }

    /** Reads a global setting from the app-wide configuration store. */
    fun <T> get(setting: SettingKey<T>): T = get(DataStore.configurationStore, setting)

    /** Writes a global setting to the app-wide configuration store. */
    fun <T> set(setting: SettingKey<T>, value: T) =
        set(DataStore.configurationStore, setting, value)
}

/** Property delegate backing the typed global properties on [DataStore]. */
class TypedSettingDelegate<T>(private val setting: SettingKey<T>) : ReadWriteProperty<Any?, T> {

    override fun getValue(thisRef: Any?, property: KProperty<*>): T = TypedSettings.get(setting)

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) =
        TypedSettings.set(setting, value)
}

/**
 * Declarations of every global setting. Defaults match the delegates that
 * [DataStore] used before this layer existed (which are what the background
 * process has always observed); where res/xml/global_preferences.xml declares
 * a different defaultValue, that is noted on the entry — the XML default is
 * only ever applied by the legacy preference screen, never at read time.
 */
object GlobalSettings {

    // General (global_preferences.xml, "General" category)

    /** XML: SwitchPreference "isAutoConnect", default false. */
    val AutoConnect = BooleanSetting(Key.PERSIST_ACROSS_REBOOT, false)

    /** Not in XML; expert-mode flag toggled from profile settings screens. */
    val IsExpert = BooleanSetting(Key.APP_EXPERT, false)

    /** XML: ColorPickerPreference; the stored int is an ARGB color, so no range applies. */
    val AppTheme = IntSetting(Key.APP_THEME, 0, SettingStorage.INT)

    /** XML: night mode menu over int_array_4, default "0". */
    val NightTheme = IntSetting(
        Key.NIGHT_THEME, 0, SettingStorage.STRING_INT,
        allowedValues = setOf(0, 1, 2, 3),
    )

    /** XML: service mode menu over service_mode_values, default "vpn". */
    val ServiceMode = StringSetting(
        Key.SERVICE_MODE, Key.MODE_VPN,
        allowedValues = setOf(Key.MODE_VPN, Key.MODE_PROXY),
    )

    /** XML: TUN implementation menu over int_array_3, default "0" (gVisor).
     * The constants are fully qualified because this property itself is
     * named TunImplementation and would shadow the imported constants object. */
    val TunImplementation = IntSetting(
        Key.TUN_IMPLEMENTATION,
        io.nekohasekai.sagernet.TunImplementation.GVISOR,
        SettingStorage.STRING_INT,
        allowedValues = setOf(
            io.nekohasekai.sagernet.TunImplementation.GVISOR,
            io.nekohasekai.sagernet.TunImplementation.SYSTEM,
            io.nekohasekai.sagernet.TunImplementation.MIXED,
        ),
    )

    /**
     * XML: MTUPreference (a ListPreference with presets 1500/9000 whose
     * long-press editor accepts 1000..10000), default "9000".
     */
    val Mtu = IntSetting(Key.MTU, 9000, SettingStorage.STRING_INT, range = 1000..10000)

    /** XML: notification interval menu over notification_value. XML defaultValue
     * is "1000", but the historical read default (and hence the effective one
     * outside the legacy settings screen) is 0. */
    val SpeedInterval = IntSetting(
        Key.SPEED_INTERVAL, 0, SettingStorage.STRING_INT,
        allowedValues = setOf(0, 500, 1000, 3000, 10000),
    )

    /** XML: SwitchPreference, default true. */
    val ProfileTrafficStatistics = BooleanSetting(Key.PROFILE_TRAFFIC_STATISTICS, true)

    /** XML: SwitchPreference, default true. */
    val ShowDirectSpeed = BooleanSetting(Key.SHOW_DIRECT_SPEED, true)

    /** XML: SwitchPreference, no explicit default (false). */
    val ShowGroupInNotification = BooleanSetting("showGroupInNotification", false)

    /** XML: SwitchPreference, no explicit default (false). */
    val AlwaysShowAddress = BooleanSetting(Key.ALWAYS_SHOW_ADDRESS, false)

    /** XML: SwitchPreference, no explicit default (false). */
    val MeteredNetwork = BooleanSetting(Key.METERED_NETWORK, false)

    /** XML: SwitchPreference, no explicit default (false). */
    val AcquireWakeLock = BooleanSetting(Key.ACQUIRE_WAKE_LOCK, false)

    /** XML: log level menu over int_array_5, default "0". */
    val LogLevel = IntSetting(
        Key.LOG_LEVEL, 0, SettingStorage.STRING_INT,
        allowedValues = setOf(0, 1, 2, 3, 4),
    )

    /** Not in XML; log buffer size in KB, edited from the legacy settings
     * screen, which itself treats values <= 0 as invalid. */
    val LogBufSize = IntSetting(Key.LOG_BUF_SIZE, 0, SettingStorage.INT, range = 0..Int.MAX_VALUE)

    /** XML: free-form custom config (JSON validated by the UI layer). */
    val GlobalCustomConfig = StringSetting(Key.GLOBAL_CUSTOM_CONFIG, "")

    // Route

    /** XML: SwitchPreference, no explicit default (false). */
    val ProxyApps = BooleanSetting(Key.PROXY_APPS, false)

    /** Per-app bypass toggle paired with [ProxyApps]; not in XML, default true. */
    val BypassMode = BooleanSetting(Key.BYPASS_MODE, true)

    /** Space separated package list paired with [ProxyApps]; not in XML. */
    val Individual = StringSetting(Key.INDIVIDUAL, "")

    /** XML: SwitchPreference, no explicit default (false). */
    val BypassLan = BooleanSetting(Key.BYPASS_LAN, false)

    /** XML: SwitchPreference, no explicit default (false). */
    val BypassLanInCore = BooleanSetting(Key.BYPASS_LAN_IN_CORE, false)

    /** XML: traffic sniffing menu over int_array_3, default "1". */
    val TrafficSniffing = IntSetting(
        Key.TRAFFIC_SNIFFING, 1, SettingStorage.STRING_INT,
        allowedValues = setOf(0, 1, 2),
    )

    /** XML: SwitchPreference, no explicit default (false). */
    val ResolveDestination = BooleanSetting(Key.RESOLVE_DESTINATION, false)

    /** XML: IPv6 mode menu over int_array_4, default "0". */
    val Ipv6Mode = IntSetting(
        Key.IPV6_MODE, IPv6Mode.DISABLE, SettingStorage.STRING_INT,
        allowedValues = setOf(IPv6Mode.DISABLE, IPv6Mode.ENABLE, IPv6Mode.PREFER, IPv6Mode.ONLY),
    )

    /** XML: rules provider menu over int_array_4, default "0". */
    val RulesProvider = IntSetting(
        Key.RULES_PROVIDER, 0, SettingStorage.STRING_INT,
        allowedValues = setOf(0, 1, 2, 3),
    )

    // DNS

    /** XML: EditTextPreference, default "https://dns.google/dns-query". */
    val RemoteDns = StringSetting(Key.REMOTE_DNS, "https://dns.google/dns-query")

    /** XML: EditTextPreference, default "https://223.5.5.5/dns-query". */
    val DirectDns = StringSetting(Key.DIRECT_DNS, "https://223.5.5.5/dns-query")

    /**
     * XML: domain strategy menus over dns_network_select, default "auto".
     * The historical reader (SingBoxOptionsUtil) treats a missing value as ""
     * and substitutes "auto" per DNS section, so the declared default stays
     * "" and "" remains a legal value; only values outside the menu fall back.
     */
    val DomainStrategyForRemote = StringSetting(
        "domain_strategy_for_remote", "",
        allowedValues = setOf("", "auto", "prefer_ipv6", "prefer_ipv4", "ipv4_only", "ipv6_only"),
    )

    /** See [DomainStrategyForRemote]. */
    val DomainStrategyForDirect = StringSetting(
        "domain_strategy_for_direct", "",
        allowedValues = setOf("", "auto", "prefer_ipv6", "prefer_ipv4", "ipv4_only", "ipv6_only"),
    )

    /** See [DomainStrategyForRemote]. */
    val DomainStrategyForServer = StringSetting(
        "domain_strategy_for_server", "",
        allowedValues = setOf("", "auto", "prefer_ipv6", "prefer_ipv4", "ipv4_only", "ipv6_only"),
    )

    /** XML: SwitchPreference, default true. */
    val EnableDnsRouting = BooleanSetting(Key.ENABLE_DNS_ROUTING, true)

    /** XML: SwitchPreference, default true. */
    val EnableFakeDns = BooleanSetting(Key.ENABLE_FAKEDNS, true)

    // Inbound

    /** XML: SwitchPreference, default false. */
    val AppendHttpProxy = BooleanSetting(Key.APPEND_HTTP_PROXY, false)

    /** XML: SwitchPreference, no explicit default (false). */
    val AllowAccess = BooleanSetting(Key.ALLOW_ACCESS, false)

    // Misc

    /** XML: UrlTestPreference, default CONNECTION_TEST_URL. */
    val ConnectionTestURL = StringSetting(Key.CONNECTION_TEST_URL, CONNECTION_TEST_URL)

    /** Not in XML; URL-test parallelism. Call sites historically coerced the
     * raw value into 1..12 (ConfigurationRepository), which is the declared range. */
    val ConnectionTestConcurrent =
        IntSetting("connectionTestConcurrent", 5, SettingStorage.INT, range = 1..12)

    /** XML: SwitchPreference, no explicit default (false). */
    val EnableClashAPI = BooleanSetting(Key.ENABLE_CLASH_API, false)

    /** XML: SwitchPreference, default true. */
    val NetworkChangeResetConnections =
        BooleanSetting(Key.NETWORK_CHANGE_RESET_CONNECTIONS, true)

    /** XML: SwitchPreference, no explicit default (false). */
    val WakeResetConnections = BooleanSetting(Key.WAKE_RESET_CONNECTIONS, false)

    /** XML: SwitchPreference, no explicit default (false). */
    val GlobalAllowInsecure = BooleanSetting(Key.GLOBAL_ALLOW_INSECURE, false)

    /** XML: SwitchPreference, no explicit default (false). */
    val AllowInsecureOnRequest = BooleanSetting(Key.ALLOW_INSECURE_ON_REQUEST, false)

    /** XML: TLS version menu over app_tls_version ("1.2", "1.3"). The historical
     * read default is "" (unset), which stays legal alongside the menu values. */
    val AppTLSVersion = StringSetting(
        Key.APP_TLS_VERSION, "",
        allowedValues = setOf("", "1.2", "1.3"),
    )

    /** XML: SwitchPreference, no explicit default (false). */
    val ShowBottomBar = BooleanSetting(Key.SHOW_BOTTOM_BAR, false)

    /** Not in XML; yacd dashboard URL used by the legacy main screen. */
    val YacdURL = StringSetting("yacdURL", "http://127.0.0.1:9090/ui")

    val all: List<SettingKey<*>> = listOf(
        AutoConnect, IsExpert, AppTheme, NightTheme, ServiceMode, TunImplementation,
        Mtu, SpeedInterval, ProfileTrafficStatistics, ShowDirectSpeed,
        ShowGroupInNotification, AlwaysShowAddress, MeteredNetwork, AcquireWakeLock,
        LogLevel, LogBufSize, GlobalCustomConfig,
        ProxyApps, BypassMode, Individual, BypassLan, BypassLanInCore,
        TrafficSniffing, ResolveDestination, Ipv6Mode, RulesProvider,
        RemoteDns, DirectDns, DomainStrategyForRemote, DomainStrategyForDirect,
        DomainStrategyForServer, EnableDnsRouting, EnableFakeDns,
        AppendHttpProxy, AllowAccess,
        ConnectionTestURL, ConnectionTestConcurrent, EnableClashAPI,
        NetworkChangeResetConnections, WakeResetConnections, GlobalAllowInsecure,
        AllowInsecureOnRequest, AppTLSVersion, ShowBottomBar, YacdURL,
    )

    fun find(key: String): SettingKey<*>? = all.firstOrNull { it.key == key }
}
