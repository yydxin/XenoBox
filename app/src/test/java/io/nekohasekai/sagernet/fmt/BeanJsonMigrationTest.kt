package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.internal.ChainBean
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.ktx.byteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * Verifies the Kryo -> kotlinx.serialization JSON migration in
 * [KryoConverters]: new writes are JSON, old Kryo payloads still read.
 */
class BeanJsonMigrationTest {

    /** Produces bytes exactly the way KryoConverters.serialize did before the migration. */
    private fun legacyKryoBytes(bean: Serializable): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = out.byteBuffer()
        bean.serializeToBuffer(buffer)
        buffer.flush()
        buffer.close()
        return out.toByteArray()
    }

    private fun sampleShadowsocks(): ShadowsocksBean = ShadowsocksBean().apply {
        name = "ss-node"
        serverAddress = "203.0.113.7"
        serverPort = 8388
        method = "chacha20-ietf-poly1305"
        password = "s3cret"
        plugin = "obfs-local;obfs=http;obfs-host=example.com"
        sUoT = true
        customOutboundJson = "{\"tag\":\"custom\"}"
        customConfigJson = ""
    }

    private fun assertShadowsocksEquals(expected: ShadowsocksBean, actual: ShadowsocksBean) {
        assertEquals(expected.name, actual.name)
        assertEquals(expected.serverAddress, actual.serverAddress)
        assertEquals(expected.serverPort, actual.serverPort)
        assertEquals(expected.method, actual.method)
        assertEquals(expected.password, actual.password)
        assertEquals(expected.plugin, actual.plugin)
        assertEquals(expected.sUoT, actual.sUoT)
        assertEquals(expected.customOutboundJson, actual.customOutboundJson)
        assertEquals(expected.customConfigJson, actual.customConfigJson)
    }

    @Test
    fun shadowsocks_newWritesAreJson_andRoundTrip() {
        val bean = sampleShadowsocks()
        val bytes = KryoConverters.serialize(bean)
        assertTrue("new writes must carry the JSON magic", BeanJson.isJsonFormat(bytes))
        assertShadowsocksEquals(bean, KryoConverters.shadowsocksDeserialize(bytes))
    }

    @Test
    fun shadowsocks_legacyKryoBytesStillReadable() {
        val bean = sampleShadowsocks()
        val bytes = legacyKryoBytes(bean)
        assertFalse(BeanJson.isJsonFormat(bytes))
        assertShadowsocksEquals(bean, KryoConverters.shadowsocksDeserialize(bytes))
    }

    @Test
    fun shadowsocks_equalsIgnoresName_inJsonFormat() {
        val a = sampleShadowsocks()
        val b = sampleShadowsocks().apply { name = "another-name" }
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())

        val c = sampleShadowsocks().apply { password = "different" }
        assertNotEquals(a, c)
    }

    private fun sampleVMess(): VMessBean = VMessBean().apply {
        name = "vmess-ws-tls"
        serverAddress = "198.51.100.23"
        serverPort = 443
        uuid = "11111111-2222-3333-4444-555555555555"
        alterId = 0
        encryption = "auto"
        type = "ws"
        host = "cdn.example.com"
        path = "/ws-path"
        wsMaxEarlyData = 2048
        earlyDataHeaderName = "Sec-WebSocket-Protocol"
        security = "tls"
        sni = "sni.example.com"
        alpn = "h2,http/1.1"
        certificates = "-----BEGIN CERTIFICATE-----\nMIIB\n-----END CERTIFICATE-----"
        allowInsecure = true
        utlsFingerprint = "chrome"
        realityPubKey = ""
        realityShortId = ""
        enableECH = false
        echConfig = ""
        packetEncoding = 2
        enableMux = true
        muxPadding = false
        muxType = 1
        muxConcurrency = 8
    }

    private fun assertVMessEquals(expected: VMessBean, actual: VMessBean) {
        assertEquals(expected.name, actual.name)
        assertEquals(expected.serverAddress, actual.serverAddress)
        assertEquals(expected.serverPort, actual.serverPort)
        assertEquals(expected.uuid, actual.uuid)
        assertEquals(expected.alterId, actual.alterId)
        assertEquals(expected.encryption, actual.encryption)
        assertEquals(expected.type, actual.type)
        assertEquals(expected.host, actual.host)
        assertEquals(expected.path, actual.path)
        assertEquals(expected.wsMaxEarlyData, actual.wsMaxEarlyData)
        assertEquals(expected.earlyDataHeaderName, actual.earlyDataHeaderName)
        assertEquals(expected.security, actual.security)
        assertEquals(expected.sni, actual.sni)
        assertEquals(expected.alpn, actual.alpn)
        assertEquals(expected.certificates, actual.certificates)
        assertEquals(expected.allowInsecure, actual.allowInsecure)
        assertEquals(expected.utlsFingerprint, actual.utlsFingerprint)
        assertEquals(expected.enableECH, actual.enableECH)
        assertEquals(expected.packetEncoding, actual.packetEncoding)
        assertEquals(expected.enableMux, actual.enableMux)
        assertEquals(expected.muxPadding, actual.muxPadding)
        assertEquals(expected.muxType, actual.muxType)
        assertEquals(expected.muxConcurrency, actual.muxConcurrency)
    }

    @Test
    fun vmess_jsonRoundTrip() {
        val bean = sampleVMess()
        val bytes = KryoConverters.serialize(bean)
        assertTrue(BeanJson.isJsonFormat(bytes))
        assertVMessEquals(bean, KryoConverters.vmessDeserialize(bytes))
    }

    @Test
    fun vmess_legacyKryoBytesStillReadable() {
        val bean = sampleVMess()
        val bytes = legacyKryoBytes(bean)
        assertFalse(BeanJson.isJsonFormat(bytes))
        assertVMessEquals(bean, KryoConverters.vmessDeserialize(bytes))
    }

    @Test
    fun socks_jsonAndLegacyRoundTrip() {
        val bean = SOCKSBean().apply {
            name = "socks5"
            serverAddress = "192.0.2.55"
            serverPort = 1080
            protocol = SOCKSBean.PROTOCOL_SOCKS5
            username = "user"
            password = "pass"
            sUoT = true
        }

        val fromJson = KryoConverters.socksDeserialize(KryoConverters.serialize(bean))
        assertEquals(bean.protocol, fromJson.protocol)
        assertEquals(bean.username, fromJson.username)
        assertEquals(bean.password, fromJson.password)
        assertEquals(bean.sUoT, fromJson.sUoT)
        assertEquals(bean.serverAddress, fromJson.serverAddress)
        assertEquals(bean.serverPort, fromJson.serverPort)

        val fromLegacy = KryoConverters.socksDeserialize(legacyKryoBytes(bean))
        assertEquals(bean.protocol, fromLegacy.protocol)
        assertEquals(bean.username, fromLegacy.username)
        assertEquals(bean.password, fromLegacy.password)
        assertEquals(bean.sUoT, fromLegacy.sUoT)
    }

    @Test
    fun chain_jsonAndLegacyRoundTrip() {
        val bean = ChainBean().apply {
            name = "my-chain"
            proxies = arrayListOf(3L, 5L, 8L)
        }

        val fromJson = KryoConverters.chainDeserialize(KryoConverters.serialize(bean))
        assertEquals(listOf(3L, 5L, 8L), fromJson.proxies)
        assertEquals("my-chain", fromJson.name)

        val fromLegacy = KryoConverters.chainDeserialize(legacyKryoBytes(bean))
        assertEquals(listOf(3L, 5L, 8L), fromLegacy.proxies)
        assertEquals("my-chain", fromLegacy.name)
    }

    @Test
    fun subscription_jsonRoundTrip_keepsAllFields() {
        val bean = SubscriptionBean().apply {
            type = 1
            link = "https://example.com/sub"
            token = "token-abc"
            forceResolve = true
            deduplication = true
            updateWhenConnectedOnly = true
            customUserAgent = "XenoBox/1.0"
            autoUpdate = true
            autoUpdateDelay = 720
            lastUpdated = 123456
            bytesUsed = 1024L
            bytesRemaining = 4096L
            username = "subscriber"
            expiryDate = 1893456000
            protocols = arrayListOf("ss", "vmess")
            subscriptionUserinfo = "upload=1; download=2"
        }

        val bytes = KryoConverters.serialize(bean)
        assertTrue(BeanJson.isJsonFormat(bytes))
        val restored = KryoConverters.subscriptionDeserialize(bytes)
        assertEquals(bean.type, restored.type)
        assertEquals(bean.link, restored.link)
        assertEquals(bean.token, restored.token)
        assertEquals(bean.forceResolve, restored.forceResolve)
        assertEquals(bean.deduplication, restored.deduplication)
        assertEquals(bean.updateWhenConnectedOnly, restored.updateWhenConnectedOnly)
        assertEquals(bean.customUserAgent, restored.customUserAgent)
        assertEquals(bean.autoUpdate, restored.autoUpdate)
        assertEquals(bean.autoUpdateDelay, restored.autoUpdateDelay)
        assertEquals(bean.lastUpdated, restored.lastUpdated)
        assertEquals(bean.bytesUsed, restored.bytesUsed)
        assertEquals(bean.bytesRemaining, restored.bytesRemaining)
        assertEquals(bean.username, restored.username)
        assertEquals(bean.expiryDate, restored.expiryDate)
        assertEquals(bean.protocols, restored.protocols)
        assertEquals(bean.subscriptionUserinfo, restored.subscriptionUserinfo)
    }

    @Test
    fun subscription_legacyKryoBytesStillReadable() {
        // The legacy layout only persisted a subset of fields; those must survive.
        val bean = SubscriptionBean().apply {
            type = 1
            link = "https://example.com/legacy-sub"
            forceResolve = true
            deduplication = false
            updateWhenConnectedOnly = true
            customUserAgent = "LegacyAgent"
            autoUpdate = true
            autoUpdateDelay = 1440
            lastUpdated = 777
            subscriptionUserinfo = "upload=3; download=4"
        }

        val bytes = legacyKryoBytes(bean)
        assertFalse(BeanJson.isJsonFormat(bytes))
        val restored = KryoConverters.subscriptionDeserialize(bytes)
        assertEquals(bean.type, restored.type)
        assertEquals(bean.link, restored.link)
        assertEquals(bean.forceResolve, restored.forceResolve)
        assertEquals(bean.deduplication, restored.deduplication)
        assertEquals(bean.updateWhenConnectedOnly, restored.updateWhenConnectedOnly)
        assertEquals(bean.customUserAgent, restored.customUserAgent)
        assertEquals(bean.autoUpdate, restored.autoUpdate)
        assertEquals(bean.autoUpdateDelay, restored.autoUpdateDelay)
        assertEquals(bean.lastUpdated, restored.lastUpdated)
        assertEquals(bean.subscriptionUserinfo, restored.subscriptionUserinfo)
    }

    @Test
    fun proxyGroup_jsonRoundTrip() {
        val group = ProxyGroup(
            id = 42L,
            userOrder = 7L,
            ungrouped = false,
            name = "airport"
        )
        val bytes = KryoConverters.serialize(group)
        assertTrue(BeanJson.isJsonFormat(bytes))
        val restored = KryoConverters.deserialize(ProxyGroup(), bytes)
        assertEquals(42L, restored.id)
        assertEquals(7L, restored.userOrder)
        assertEquals("airport", restored.name)
        assertEquals(GroupType.BASIC, restored.type)
    }

    @Test
    fun proxyGroup_legacySubscriptionLinkStillReadable() {
        // sn://subscription links shared by older versions carry a Kryo
        // payload written with export = true; it must still import.
        val group = ProxyGroup(
            name = "shared-sub",
            type = GroupType.SUBSCRIPTION,
            subscription = SubscriptionBean().apply {
                type = 0
                link = "https://example.com/shared"
                forceResolve = false
                deduplication = true
                updateWhenConnectedOnly = false
                customUserAgent = ""
            }
        )
        group.export = true
        val bytes = legacyKryoBytes(group)
        assertFalse(BeanJson.isJsonFormat(bytes))

        val restored = KryoConverters.deserialize(
            ProxyGroup().apply { export = true }, bytes
        ).apply { export = false }
        assertEquals("shared-sub", restored.name)
        assertEquals(GroupType.SUBSCRIPTION, restored.type)
        assertEquals("https://example.com/shared", restored.subscription?.link)
        assertEquals(true, restored.subscription?.deduplication)
    }
}
