package io.nekohasekai.sagernet.database

import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.RoomPreferenceDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedSettingsTest {

    /** In-memory stand-in for the Room DAO so the typed layer can be
     * exercised on the JVM without Android. */
    private class InMemoryKvDao : KeyValuePair.Dao {
        val map = HashMap<String, KeyValuePair>()

        override fun all(): List<KeyValuePair> = map.values.toList()

        override fun get(key: String): KeyValuePair? = map[key]

        override fun put(value: KeyValuePair): Long {
            map[value.key] = value
            return 1L
        }

        override fun delete(key: String): Int = if (map.remove(key) != null) 1 else 0

        override fun reset(): Int {
            val count = map.size
            map.clear()
            return count
        }

        override fun insert(list: List<KeyValuePair>) {
            list.forEach { map[it.key] = it }
        }
    }

    private fun newStore(): Pair<InMemoryKvDao, RoomPreferenceDataStore> {
        val dao = InMemoryKvDao()
        return dao to RoomPreferenceDataStore(dao)
    }

    @Test fun everySettingHasAUniqueKeyAndDefaultsOnEmptyStore() {
        val keys = GlobalSettings.all.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        val (_, store) = newStore()
        for (setting in GlobalSettings.all) {
            assertEquals(setting.defaultValue, TypedSettings.get(store, setting))
            assertEquals(setting, GlobalSettings.find(setting.key))
        }
    }

    @Test fun sanitizeClampsRangesAndRejectsOutsideAllowedSets() {
        // Ranges clamp.
        assertEquals(1000, GlobalSettings.Mtu.sanitize(500))
        assertEquals(10000, GlobalSettings.Mtu.sanitize(20000))
        assertEquals(1500, GlobalSettings.Mtu.sanitize(1500))
        assertEquals(1, GlobalSettings.ConnectionTestConcurrent.sanitize(0))
        assertEquals(12, GlobalSettings.ConnectionTestConcurrent.sanitize(99))
        assertEquals(0, GlobalSettings.LogBufSize.sanitize(-5))

        // Allowed sets fall back to the default.
        assertEquals(3, GlobalSettings.NightTheme.sanitize(3))
        assertEquals(0, GlobalSettings.NightTheme.sanitize(4))
        assertEquals(0, GlobalSettings.NightTheme.sanitize(-1))
        assertEquals(3000, GlobalSettings.SpeedInterval.sanitize(3000))
        assertEquals(0, GlobalSettings.SpeedInterval.sanitize(1234))
        assertEquals("proxy", GlobalSettings.ServiceMode.sanitize("proxy"))
        assertEquals("vpn", GlobalSettings.ServiceMode.sanitize("transproxy"))
        assertEquals("1.3", GlobalSettings.AppTLSVersion.sanitize("1.3"))
        assertEquals("", GlobalSettings.AppTLSVersion.sanitize("1.1"))
    }

    @Test fun booleanRoundTripKeepsBooleanStorageType() {
        val (dao, store) = newStore()
        assertEquals(true, TypedSettings.get(store, GlobalSettings.EnableFakeDns))
        TypedSettings.set(store, GlobalSettings.EnableFakeDns, false)
        assertEquals(false, TypedSettings.get(store, GlobalSettings.EnableFakeDns))
        val raw = dao.map.getValue(GlobalSettings.EnableFakeDns.key)
        assertEquals(KeyValuePair.TYPE_BOOLEAN, raw.valueType)
        assertEquals(false, raw.boolean)
    }

    @Test fun stringIntSettingsKeepDecimalStringStorageFormat() {
        val (dao, store) = newStore()
        TypedSettings.set(store, GlobalSettings.NightTheme, 2)
        val raw = dao.map.getValue(GlobalSettings.NightTheme.key)
        assertEquals(KeyValuePair.TYPE_STRING, raw.valueType)
        assertEquals("2", raw.string)
        assertEquals(2, TypedSettings.get(store, GlobalSettings.NightTheme))

        // A value written by the legacy ListPreference UI is a plain string.
        dao.put(KeyValuePair(GlobalSettings.TrafficSniffing.key).put("2"))
        assertEquals(2, TypedSettings.get(store, GlobalSettings.TrafficSniffing))
    }

    @Test fun nativeIntSettingsKeepLongStorageFormat() {
        val (dao, store) = newStore()
        TypedSettings.set(store, GlobalSettings.ConnectionTestConcurrent, 8)
        val raw = dao.map.getValue(GlobalSettings.ConnectionTestConcurrent.key)
        assertEquals(KeyValuePair.TYPE_LONG, raw.valueType)
        assertEquals(8L, raw.long)
        assertEquals(8, TypedSettings.get(store, GlobalSettings.ConnectionTestConcurrent))
    }

    @Test fun illegalStoredValuesFallBackToDefaults() {
        val (dao, store) = newStore()
        dao.put(KeyValuePair(GlobalSettings.NightTheme.key).put("9"))
        dao.put(KeyValuePair(GlobalSettings.Mtu.key).put("not-a-number"))
        dao.put(KeyValuePair(GlobalSettings.ServiceMode.key).put("transproxy"))
        dao.put(KeyValuePair(GlobalSettings.AppTLSVersion.key).put("1.1"))
        assertEquals(0, TypedSettings.get(store, GlobalSettings.NightTheme))
        assertEquals(9000, TypedSettings.get(store, GlobalSettings.Mtu))
        assertEquals("vpn", TypedSettings.get(store, GlobalSettings.ServiceMode))
        assertEquals("", TypedSettings.get(store, GlobalSettings.AppTLSVersion))
    }

    @Test fun wrongStoredTypeFallsBackToDefault() {
        val (dao, store) = newStore()
        // A string stored under a boolean key, a boolean under a string key:
        // both are invisible to the typed readers, exactly as with the old
        // delegates, so the declared defaults apply.
        dao.put(KeyValuePair(GlobalSettings.EnableFakeDns.key).put("yes"))
        dao.put(KeyValuePair(GlobalSettings.ServiceMode.key).put(true))
        assertEquals(true, TypedSettings.get(store, GlobalSettings.EnableFakeDns))
        assertEquals("vpn", TypedSettings.get(store, GlobalSettings.ServiceMode))
    }

    @Test fun writesAreSanitizedBeforeReachingStorage() {
        val (dao, store) = newStore()
        TypedSettings.set(store, GlobalSettings.Mtu, 500)
        assertEquals("1000", dao.map.getValue(GlobalSettings.Mtu.key).string)
        TypedSettings.set(store, GlobalSettings.SpeedInterval, 1234)
        assertEquals("0", dao.map.getValue(GlobalSettings.SpeedInterval.key).string)
        TypedSettings.set(store, GlobalSettings.ServiceMode, "bogus")
        assertEquals("vpn", dao.map.getValue(GlobalSettings.ServiceMode.key).string)
    }

    @Suppress("DEPRECATION")
    @Test fun legacyIntStorageIsStillReadable() {
        val (dao, store) = newStore()
        // Values written by very old versions used the deprecated TYPE_INT.
        dao.put(KeyValuePair(GlobalSettings.AppTheme.key).put(7))
        assertEquals(7, TypedSettings.get(store, GlobalSettings.AppTheme))
    }

    private enum class SampleMode { ALPHA, BETA }

    @Test fun enumSettingStoresConstantNames() {
        val (dao, store) = newStore()
        val setting = EnumSetting.create("sampleMode", SampleMode.ALPHA)
        assertEquals(SampleMode.ALPHA, TypedSettings.get(store, setting))
        TypedSettings.set(store, setting, SampleMode.BETA)
        assertEquals("BETA", dao.map.getValue("sampleMode").string)
        assertEquals(SampleMode.BETA, TypedSettings.get(store, setting))
        dao.put(KeyValuePair("sampleMode").put("GAMMA"))
        assertEquals(SampleMode.ALPHA, TypedSettings.get(store, setting))
    }

    @Test fun domainStrategyDefaultsMatchHistoricalReader() {
        val (_, store) = newStore()
        // SingBoxOptionsUtil historically read a missing strategy as "".
        assertEquals("", TypedSettings.get(store, GlobalSettings.DomainStrategyForRemote))
        assertEquals("", TypedSettings.get(store, GlobalSettings.DomainStrategyForDirect))
        assertEquals("", TypedSettings.get(store, GlobalSettings.DomainStrategyForServer))
        assertTrue(GlobalSettings.DomainStrategyForRemote.sanitize("prefer_ipv4") == "prefer_ipv4")
        assertEquals("", GlobalSettings.DomainStrategyForRemote.sanitize("prefer_ipv5"))
    }
}
