package io.nekohasekai.sagernet.fmt

import com.esotericsoftware.kryo.io.ByteBufferOutput
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.hysteria.parseHysteria2
import io.nekohasekai.sagernet.fmt.hysteria.toUri
import io.nekohasekai.sagernet.fmt.naive.NaiveBean
import io.nekohasekai.sagernet.fmt.tuic.TuicBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.fmt.v2ray.applyTlsFragmentAndPin
import io.nekohasekai.sagernet.fmt.v2ray.buildECHOptions
import io.nekohasekai.sagernet.ktx.byteBuffer
import moe.matsuri.nb4a.SingBoxOptions
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * Covers the fields added in 0.2.28: Hysteria2 gecko obfs (+ hop max /
 * BBR / chrome parrot / realm), TLS fragmentation, certificate public key
 * SHA-256 pinning and the unified ECH fields. Round trips go through both
 * storage formats (JSON writes, legacy Kryo writes) and hand-built legacy
 * payloads must decode with the new fields at their defaults.
 */
class NewTlsFieldsTest {

    private fun legacyKryoBytes(bean: Serializable): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = out.byteBuffer()
        bean.serializeToBuffer(buffer)
        buffer.flush()
        buffer.close()
        return out.toByteArray()
    }

    // ------------------------------------------------------------------
    // Hysteria2 gecko
    // ------------------------------------------------------------------

    private fun sampleGeckoBean(): HysteriaBean = HysteriaBean().apply {
        initializeDefaultValues()
        name = "hy2-gecko"
        serverAddress = "hy2.example.com"
        serverPort = 443
        serverPorts = "443"
        protocolVersion = 2
        authPayload = "secret"
        obfsType = "gecko"
        obfuscation = ""
        obfsMinPacketSize = 512
        obfsMaxPacketSize = 1200
        hopInterval = 30
        hopIntervalMax = 90
        bbrProfile = "aggressive"
        disableChromeParrot = true
        realmServerUrl = "https://realm.example.com"
        realmToken = "realm-token"
        realmId = "realm-1"
        realmStunServers = "stun:stun.example.com:3478"
        realmIpVersion = 4
        tlsFragment = true
        tlsRecordFragment = true
        certPublicKeySha256 = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        enableECH = true
        echConfig = "ech-config-blob"
        echQueryServerName = "ech.example.com"
    }

    private fun assertGeckoEquals(expected: HysteriaBean, actual: HysteriaBean) {
        assertEquals(expected.obfsType, actual.obfsType)
        assertEquals(expected.obfsMinPacketSize, actual.obfsMinPacketSize)
        assertEquals(expected.obfsMaxPacketSize, actual.obfsMaxPacketSize)
        assertEquals(expected.hopIntervalMax, actual.hopIntervalMax)
        assertEquals(expected.bbrProfile, actual.bbrProfile)
        assertEquals(expected.disableChromeParrot, actual.disableChromeParrot)
        assertEquals(expected.realmServerUrl, actual.realmServerUrl)
        assertEquals(expected.realmToken, actual.realmToken)
        assertEquals(expected.realmId, actual.realmId)
        assertEquals(expected.realmStunServers, actual.realmStunServers)
        assertEquals(expected.realmIpVersion, actual.realmIpVersion)
        assertEquals(expected.tlsFragment, actual.tlsFragment)
        assertEquals(expected.tlsRecordFragment, actual.tlsRecordFragment)
        assertEquals(expected.certPublicKeySha256, actual.certPublicKeySha256)
        assertEquals(expected.enableECH, actual.enableECH)
        assertEquals(expected.echConfig, actual.echConfig)
        assertEquals(expected.echQueryServerName, actual.echQueryServerName)
    }

    @Test
    fun hysteria_geckoFields_jsonRoundTrip() {
        val bean = sampleGeckoBean()
        val bytes = KryoConverters.serialize(bean)
        assertTrue(BeanJson.isJsonFormat(bytes))
        assertGeckoEquals(bean, KryoConverters.deserialize(HysteriaBean(), bytes))
    }

    @Test
    fun hysteria_geckoFields_legacyKryoRoundTrip() {
        val bean = sampleGeckoBean()
        val bytes = legacyKryoBytes(bean)
        assertFalse(BeanJson.isJsonFormat(bytes))
        assertGeckoEquals(bean, KryoConverters.deserialize(HysteriaBean(), bytes))
    }

    @Test
    fun hysteria_version7Payload_newFieldsFallBackToDefaults() {
        // Hand-build a version 7 payload exactly as 0.2.27 wrote it: the
        // stream ends at serverPorts, followed by the AbstractBean tail.
        val stream = ByteArrayOutputStream()
        val out = ByteBufferOutput(stream, 4096)
        out.writeInt(7) // HysteriaBean version
        out.writeString("hy2.example.com") // AbstractBean serverAddress
        out.writeInt(443) // AbstractBean serverPort
        out.writeInt(2) // protocolVersion
        out.writeInt(HysteriaBean.TYPE_NONE) // authPayloadType
        out.writeString("secret") // authPayload
        out.writeInt(HysteriaBean.PROTOCOL_UDP) // protocol
        out.writeString("obfs-password") // obfuscation
        out.writeString("sni.example.com") // sni
        out.writeString("") // alpn
        out.writeInt(0) // uploadMbps
        out.writeInt(0) // downloadMbps
        out.writeBoolean(false) // allowInsecure
        out.writeString("") // caText
        out.writeInt(0) // streamReceiveWindow
        out.writeInt(0) // connectionReceiveWindow
        out.writeBoolean(false) // disableMtuDiscovery
        out.writeInt(30) // hopInterval
        out.writeString("443") // serverPorts
        out.writeInt(1) // AbstractBean tail version
        out.writeString("legacy-hy2") // name
        out.writeString("") // customOutboundJson
        out.writeString("") // customConfigJson
        out.flush()
        out.close()

        val restored = KryoConverters.deserialize(HysteriaBean(), stream.toByteArray())
        assertEquals("legacy-hy2", restored.name)
        assertEquals("obfs-password", restored.obfuscation)
        assertEquals(30, restored.hopInterval)
        assertEquals("", restored.obfsType)
        assertEquals(0, restored.obfsMinPacketSize)
        assertEquals(0, restored.obfsMaxPacketSize)
        assertEquals(0, restored.hopIntervalMax)
        assertEquals("", restored.bbrProfile)
        assertEquals(false, restored.disableChromeParrot)
        assertEquals("", restored.realmServerUrl)
        assertEquals(false, restored.tlsFragment)
        assertEquals("", restored.certPublicKeySha256)
        assertEquals(false, restored.enableECH)
    }

    @Test
    fun hysteria2Link_geckoAndPin_parseAndExport() {
        val pin = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        val link = "hy2://secret@hy2.example.com:443" +
            "?obfs=gecko&min_packet_size=512&max_packet_size=1200" +
            "&pinSHA256=${pin.replace("=", "%3D")}#gecko-node"
        val bean = parseHysteria2(link).apply { initializeDefaultValues() }
        assertEquals("gecko", bean.obfsType)
        assertEquals(512, bean.obfsMinPacketSize)
        assertEquals(1200, bean.obfsMaxPacketSize)
        assertEquals(pin, bean.certPublicKeySha256)

        val exported = bean.toUri()
        assertTrue(exported.contains("obfs=gecko"))
        assertTrue(exported.contains("min_packet_size=512"))
        assertTrue(exported.contains("max_packet_size=1200"))
        assertTrue(exported.contains("pinSHA256="))

        val reparsed = parseHysteria2(exported).apply { initializeDefaultValues() }
        assertEquals("gecko", reparsed.obfsType)
        assertEquals(512, reparsed.obfsMinPacketSize)
        assertEquals(1200, reparsed.obfsMaxPacketSize)
        assertEquals(pin, reparsed.certPublicKeySha256)
    }

    @Test
    fun hysteria2Link_salamanderStaysDefault() {
        val bean = parseHysteria2(
            "hy2://secret@hy2.example.com:443?obfs-password=pw123#salamander-node"
        ).apply { initializeDefaultValues() }
        assertEquals("", bean.obfsType)
        assertEquals("pw123", bean.obfuscation)
        // Export keeps the historical shape: salamander is implied by the
        // password alone.
        val exported = bean.toUri()
        assertTrue(exported.contains("obfs=salamander"))
        assertTrue(exported.contains("obfs-password=pw123"))
    }

    // ------------------------------------------------------------------
    // Certificate pinning / fragmentation / ECH on the V2Ray family
    // ------------------------------------------------------------------

    private fun sampleVMessWithPin(): VMessBean = VMessBean().apply {
        initializeDefaultValues()
        name = "vmess-pin"
        serverAddress = "198.51.100.23"
        serverPort = 443
        uuid = "11111111-2222-3333-4444-555555555555"
        alterId = 0
        encryption = "auto"
        type = "tcp"
        security = "tls"
        sni = "sni.example.com"
        tlsFragment = true
        tlsRecordFragment = true
        certPublicKeySha256 = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="
        enableECH = true
        echConfig = "ech-config"
        echQueryServerName = "ech.example.com"
    }

    private fun assertPinEquals(expected: VMessBean, actual: VMessBean) {
        assertEquals(expected.tlsFragment, actual.tlsFragment)
        assertEquals(expected.tlsRecordFragment, actual.tlsRecordFragment)
        assertEquals(expected.certPublicKeySha256, actual.certPublicKeySha256)
        assertEquals(expected.enableECH, actual.enableECH)
        assertEquals(expected.echConfig, actual.echConfig)
        assertEquals(expected.echQueryServerName, actual.echQueryServerName)
    }

    @Test
    fun vmess_pinningFields_jsonRoundTrip() {
        val bean = sampleVMessWithPin()
        val bytes = KryoConverters.serialize(bean)
        assertTrue(BeanJson.isJsonFormat(bytes))
        assertPinEquals(bean, KryoConverters.deserialize(VMessBean(), bytes))
    }

    @Test
    fun vmess_pinningFields_legacyKryoRoundTrip() {
        val bean = sampleVMessWithPin()
        val bytes = legacyKryoBytes(bean)
        assertFalse(BeanJson.isJsonFormat(bytes))
        assertPinEquals(bean, KryoConverters.deserialize(VMessBean(), bytes))
    }

    @Test
    fun standardV2Ray_version4Payload_newFieldsFallBackToDefaults() {
        // Hand-build a version 4 StandardV2RayBean payload (VMess flavor,
        // tcp + tls) exactly as 0.2.27 wrote it: it ends at muxConcurrency.
        val stream = ByteArrayOutputStream()
        val out = ByteBufferOutput(stream, 4096)
        out.writeInt(4) // StandardV2RayBean version
        out.writeString("198.51.100.23") // AbstractBean serverAddress
        out.writeInt(443) // AbstractBean serverPort
        out.writeString("11111111-2222-3333-4444-555555555555") // uuid
        out.writeString("auto") // encryption
        out.writeInt(0) // alterId (VMess only)
        out.writeString("tcp") // type (no transport extras for tcp)
        out.writeString("tls") // security
        out.writeString("sni.example.com") // sni
        out.writeString("") // alpn
        out.writeString("") // certificates
        out.writeBoolean(false) // allowInsecure
        out.writeString("") // utlsFingerprint
        out.writeString("") // realityPubKey
        out.writeString("") // realityShortId
        out.writeBoolean(true) // enableECH
        out.writeString("ech-config") // echConfig (version >= 3)
        out.writeInt(0) // packetEncoding
        out.writeBoolean(false) // enableMux
        out.writeBoolean(false) // muxPadding
        out.writeInt(0) // muxType
        out.writeInt(1) // muxConcurrency
        out.writeInt(1) // AbstractBean tail version
        out.writeString("legacy-vmess") // name
        out.writeString("") // customOutboundJson
        out.writeString("") // customConfigJson
        out.flush()
        out.close()

        val restored = KryoConverters.deserialize(VMessBean(), stream.toByteArray())
        assertEquals("legacy-vmess", restored.name)
        assertEquals(true, restored.enableECH)
        assertEquals("ech-config", restored.echConfig)
        assertEquals(false, restored.tlsFragment)
        assertEquals(false, restored.tlsRecordFragment)
        assertEquals("", restored.certPublicKeySha256)
        assertEquals("", restored.echQueryServerName)
    }

    // ------------------------------------------------------------------
    // TUIC / AnyTLS / Naive share the same TLS extras
    // ------------------------------------------------------------------

    @Test
    fun tuic_tlsExtras_jsonAndLegacyRoundTrip() {
        val bean = TuicBean().apply {
            initializeDefaultValues()
            serverAddress = "tuic.example.com"
            serverPort = 443
            uuid = "11111111-2222-3333-4444-555555555555"
            token = "token"
            enableECH = true
            echConfig = "ech-config"
            echQueryServerName = "ech.example.com"
            tlsFragment = true
            certPublicKeySha256 = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC="
        }
        val fromJson = KryoConverters.deserialize(
            TuicBean(), KryoConverters.serialize(bean)
        )
        assertEquals(true, fromJson.enableECH)
        assertEquals("ech-config", fromJson.echConfig)
        assertEquals("ech.example.com", fromJson.echQueryServerName)
        assertEquals(true, fromJson.tlsFragment)
        assertEquals(bean.certPublicKeySha256, fromJson.certPublicKeySha256)

        val fromLegacy = KryoConverters.deserialize(TuicBean(), legacyKryoBytes(bean))
        assertEquals(true, fromLegacy.enableECH)
        assertEquals(true, fromLegacy.tlsFragment)
        assertEquals(bean.certPublicKeySha256, fromLegacy.certPublicKeySha256)
    }

    @Test
    fun anytls_tlsExtras_jsonAndLegacyRoundTrip() {
        val bean = AnyTLSBean().apply {
            initializeDefaultValues()
            serverAddress = "anytls.example.com"
            serverPort = 443
            password = "secret"
            enableECH = true
            echConfig = "ech-config"
            echQueryServerName = "ech.example.com"
            tlsRecordFragment = true
            certPublicKeySha256 = "DDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDDD="
        }
        val fromJson = KryoConverters.deserialize(
            AnyTLSBean(), KryoConverters.serialize(bean)
        )
        assertEquals(true, fromJson.enableECH)
        assertEquals("ech.example.com", fromJson.echQueryServerName)
        assertEquals(true, fromJson.tlsRecordFragment)
        assertEquals(bean.certPublicKeySha256, fromJson.certPublicKeySha256)

        val fromLegacy = KryoConverters.deserialize(AnyTLSBean(), legacyKryoBytes(bean))
        assertEquals(true, fromLegacy.enableECH)
        assertEquals(true, fromLegacy.tlsRecordFragment)
        assertEquals(bean.certPublicKeySha256, fromLegacy.certPublicKeySha256)
    }

    @Test
    fun anytls_legacyEchConfigOnly_enablesECHByDefault() {
        // Hand-build a version 0 payload as 0.2.27 wrote it: no enableECH
        // field exists; a non-blank echConfig was the enable signal and
        // must keep working after the upgrade.
        val stream = ByteArrayOutputStream()
        val out = ByteBufferOutput(stream, 4096)
        out.writeInt(0) // AnyTLSBean version
        out.writeString("anytls.example.com") // AbstractBean serverAddress
        out.writeInt(443) // AbstractBean serverPort
        out.writeString("secret") // password
        out.writeString("") // sni
        out.writeString("") // alpn
        out.writeString("") // certificates
        out.writeString("") // utlsFingerprint
        out.writeBoolean(false) // allowInsecure
        out.writeString("legacy-ech-config") // echConfig
        out.writeInt(1) // AbstractBean tail version
        out.writeString("legacy-anytls") // name
        out.writeString("") // customOutboundJson
        out.writeString("") // customConfigJson
        out.flush()
        out.close()

        val restored = KryoConverters.deserialize(AnyTLSBean(), stream.toByteArray())
        assertEquals("legacy-ech-config", restored.echConfig)
        assertEquals(true, restored.enableECH)
        assertEquals("", restored.echQueryServerName)
        assertEquals(false, restored.tlsFragment)
    }

    @Test
    fun naive_tlsExtras_jsonAndLegacyRoundTrip() {
        val bean = NaiveBean().apply {
            initializeDefaultValues()
            serverAddress = "naive.example.com"
            serverPort = 443
            username = "user"
            password = "secret"
            enableECH = true
            echConfig = "ech-config"
            tlsFragment = true
            tlsRecordFragment = true
            certPublicKeySha256 = "EEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEEE="
        }
        val fromJson = KryoConverters.deserialize(
            NaiveBean(), KryoConverters.serialize(bean)
        )
        assertEquals(true, fromJson.enableECH)
        assertEquals(true, fromJson.tlsFragment)
        assertEquals(bean.certPublicKeySha256, fromJson.certPublicKeySha256)

        val fromLegacy = KryoConverters.deserialize(NaiveBean(), legacyKryoBytes(bean))
        assertEquals(true, fromLegacy.enableECH)
        assertEquals(true, fromLegacy.tlsRecordFragment)
        assertEquals(bean.certPublicKeySha256, fromLegacy.certPublicKeySha256)
    }

    // ------------------------------------------------------------------
    // Generation helpers (DataStore-free mapping into kernel options)
    // ------------------------------------------------------------------

    @Test
    fun tlsHelpers_mapFragmentPinAndECH() {
        val tls = SingBoxOptions.OutboundTLSOptions().apply {
            applyTlsFragmentAndPin(true, false, "pinA\npinB, pinC")
            ech = buildECHOptions(true, "ech-line", "query.example.com")
        }
        assertEquals(true, tls.fragment)
        assertNull(tls.record_fragment)
        assertEquals(listOf("pinA", "pinB", "pinC"), tls.certificate_public_key_sha256)
        assertEquals(true, tls.ech.enabled)
        assertEquals(listOf("ech-line"), tls.ech.config)
        assertEquals("query.example.com", tls.ech.query_server_name)

        assertNull(buildECHOptions(false, "ech-line", "query.example.com"))
        assertNull(buildECHOptions(null, null, null))
    }
}
