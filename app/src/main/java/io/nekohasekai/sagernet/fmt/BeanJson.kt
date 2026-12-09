package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.fmt.http.HttpBean
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.internal.ChainBean
import io.nekohasekai.sagernet.fmt.mieru.MieruBean
import io.nekohasekai.sagernet.fmt.naive.NaiveBean
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.fmt.ssh.SSHBean
import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.fmt.trojan_go.TrojanGoBean
import io.nekohasekai.sagernet.fmt.tuic.TuicBean
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean
import moe.matsuri.nb4a.proxy.config.ConfigBean
import moe.matsuri.nb4a.proxy.neko.NekoBean
import moe.matsuri.nb4a.proxy.shadowtls.ShadowTLSBean

/**
 * JSON storage format for profile beans, based on kotlinx.serialization.
 *
 * The bean classes are Java classes with public mutable fields, so the
 * kotlinx.serialization compiler plugin cannot generate serializers for
 * them. Instead, every bean type has a hand-written [KSerializer] here
 * (see the `*Serializer` objects below). Each serializer converts a bean
 * to/from a [JsonObject] whose keys are the Java field names; all fields
 * are written unconditionally (unlike the legacy binary layout, the JSON
 * form does not need transport/security-conditional field blocks), and
 * absent keys decode as null, after which the existing
 * `initializeDefaultValues()` pass fills in defaults — exactly like the
 * legacy read path in [KryoConverters].
 *
 * Wire layout produced by [BeanJson.encode]:
 *   4-byte magic "XBJ" + 0x01, followed by the UTF-8 JSON document.
 * Legacy Kryo streams always start with a small varint version int
 * (0x00..0x07 for every bean type), so the magic can never collide with
 * an old payload; [KryoConverters.deserialize] uses [BeanJson.isJsonFormat]
 * to pick the right reader and keeps the Kryo reader as a read-only
 * fallback for data written by older versions.
 */

// ---------------------------------------------------------------------------
// JsonObject field helpers (nulls are omitted on write, missing == null on read)
// ---------------------------------------------------------------------------

private fun JsonObjectBuilder.putStringField(key: String, value: String?) {
    if (value != null) put(key, JsonPrimitive(value))
}

private fun JsonObjectBuilder.putIntField(key: String, value: Int?) {
    if (value != null) put(key, JsonPrimitive(value))
}

private fun JsonObjectBuilder.putLongField(key: String, value: Long?) {
    if (value != null) put(key, JsonPrimitive(value))
}

private fun JsonObjectBuilder.putBooleanField(key: String, value: Boolean?) {
    if (value != null) put(key, JsonPrimitive(value))
}

private fun JsonObject.primitiveField(key: String): JsonPrimitive? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return element as? JsonPrimitive
}

private fun JsonObject.stringField(key: String): String? {
    val primitive = primitiveField(key) ?: return null
    return if (primitive.isString) primitive.content else null
}

private fun JsonObject.intField(key: String): Int? = primitiveField(key)?.intOrNull

private fun JsonObject.longField(key: String): Long? = primitiveField(key)?.longOrNull

private fun JsonObject.booleanField(key: String): Boolean? = primitiveField(key)?.booleanOrNull

private fun JsonObject.objectField(key: String): JsonObject? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return element as? JsonObject
}

private fun JsonObject.longListField(key: String): List<Long>? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    val array = element as? JsonArray ?: return null
    return array.mapNotNull { (it as? JsonPrimitive)?.longOrNull }
}

private fun JsonObject.stringListField(key: String): List<String>? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    val array = element as? JsonArray ?: return null
    return array.mapNotNull { item ->
        (item as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}

// ---------------------------------------------------------------------------
// Shared field blocks
// ---------------------------------------------------------------------------

private fun JsonObjectBuilder.putAbstractBean(bean: AbstractBean) {
    putStringField("serverAddress", bean.serverAddress)
    putIntField("serverPort", bean.serverPort)
    // Honor the same name-omission contract as the Kryo writer so that
    // AbstractBean.equals/hashCode stay name-insensitive.
    if (!bean.isSerializeWithoutName) putStringField("name", bean.name)
    putStringField("customOutboundJson", bean.customOutboundJson)
    putStringField("customConfigJson", bean.customConfigJson)
}

private fun fillAbstractBean(bean: AbstractBean, json: JsonObject) {
    bean.serverAddress = json.stringField("serverAddress")
    bean.serverPort = json.intField("serverPort")
    bean.name = json.stringField("name")
    bean.customOutboundJson = json.stringField("customOutboundJson")
    bean.customConfigJson = json.stringField("customConfigJson")
}

private fun JsonObjectBuilder.putStandardV2RayBean(bean: StandardV2RayBean) {
    putAbstractBean(bean)
    putStringField("uuid", bean.uuid)
    putStringField("encryption", bean.encryption)
    putStringField("type", bean.type)
    putStringField("host", bean.host)
    putStringField("path", bean.path)
    putStringField("security", bean.security)
    putStringField("sni", bean.sni)
    putStringField("alpn", bean.alpn)
    putStringField("utlsFingerprint", bean.utlsFingerprint)
    putBooleanField("allowInsecure", bean.allowInsecure)
    putStringField("realityPubKey", bean.realityPubKey)
    putStringField("realityShortId", bean.realityShortId)
    putIntField("wsMaxEarlyData", bean.wsMaxEarlyData)
    putStringField("earlyDataHeaderName", bean.earlyDataHeaderName)
    putStringField("certificates", bean.certificates)
    putBooleanField("enableECH", bean.enableECH)
    putStringField("echConfig", bean.echConfig)
    putStringField("echQueryServerName", bean.echQueryServerName)
    putBooleanField("tlsFragment", bean.tlsFragment)
    putBooleanField("tlsRecordFragment", bean.tlsRecordFragment)
    putStringField("certPublicKeySha256", bean.certPublicKeySha256)
    putBooleanField("enableMux", bean.enableMux)
    putBooleanField("muxPadding", bean.muxPadding)
    putIntField("muxType", bean.muxType)
    putIntField("muxConcurrency", bean.muxConcurrency)
    putIntField("packetEncoding", bean.packetEncoding)
}

private fun fillStandardV2RayBean(bean: StandardV2RayBean, json: JsonObject) {
    fillAbstractBean(bean, json)
    bean.uuid = json.stringField("uuid")
    bean.encryption = json.stringField("encryption")
    bean.type = json.stringField("type")
    bean.host = json.stringField("host")
    bean.path = json.stringField("path")
    bean.security = json.stringField("security")
    bean.sni = json.stringField("sni")
    bean.alpn = json.stringField("alpn")
    bean.utlsFingerprint = json.stringField("utlsFingerprint")
    bean.allowInsecure = json.booleanField("allowInsecure")
    bean.realityPubKey = json.stringField("realityPubKey")
    bean.realityShortId = json.stringField("realityShortId")
    bean.wsMaxEarlyData = json.intField("wsMaxEarlyData")
    bean.earlyDataHeaderName = json.stringField("earlyDataHeaderName")
    bean.certificates = json.stringField("certificates")
    bean.enableECH = json.booleanField("enableECH")
    bean.echConfig = json.stringField("echConfig")
    bean.echQueryServerName = json.stringField("echQueryServerName")
    bean.tlsFragment = json.booleanField("tlsFragment")
    bean.tlsRecordFragment = json.booleanField("tlsRecordFragment")
    bean.certPublicKeySha256 = json.stringField("certPublicKeySha256")
    bean.enableMux = json.booleanField("enableMux")
    bean.muxPadding = json.booleanField("muxPadding")
    bean.muxType = json.intField("muxType")
    bean.muxConcurrency = json.intField("muxConcurrency")
    bean.packetEncoding = json.intField("packetEncoding")
}

// ---------------------------------------------------------------------------
// Serializer base: bridges KSerializer <-> JsonObject extract/fill functions.
// The descriptor carries no elements on purpose: encoding/decoding goes
// through JsonObject directly, never through the composite machinery.
// ---------------------------------------------------------------------------

@OptIn(ExperimentalSerializationApi::class)
abstract class BeanJsonSerializer<T : Serializable>(
    serialName: String,
    private val newInstance: () -> T,
) : KSerializer<T> {

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor(serialName)

    abstract fun extract(value: T): JsonObject

    abstract fun fill(value: T, json: JsonObject)

    final override fun serialize(encoder: Encoder, value: T) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: throw SerializationException("BeanJson serializers only work with the JSON format")
        jsonEncoder.encodeJsonElement(extract(value))
    }

    final override fun deserialize(decoder: Decoder): T {
        val jsonDecoder = decoder as? JsonDecoder
            ?: throw SerializationException("BeanJson serializers only work with the JSON format")
        val json = jsonDecoder.decodeJsonElement() as? JsonObject
            ?: throw SerializationException("Expected a JSON object for bean data")
        return newInstance().also { fill(it, json) }
    }
}

// ---------------------------------------------------------------------------
// Per-type serializers
// ---------------------------------------------------------------------------

object SOCKSBeanSerializer : BeanJsonSerializer<SOCKSBean>(
    "io.nekohasekai.sagernet.fmt.socks.SOCKSBean", ::SOCKSBean
) {
    override fun extract(value: SOCKSBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putIntField("protocol", value.protocol)
        putStringField("username", value.username)
        putStringField("password", value.password)
        putBooleanField("sUoT", value.sUoT)
    }

    override fun fill(value: SOCKSBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.protocol = json.intField("protocol")
        value.username = json.stringField("username")
        value.password = json.stringField("password")
        value.sUoT = json.booleanField("sUoT")
    }
}

object HttpBeanSerializer : BeanJsonSerializer<HttpBean>(
    "io.nekohasekai.sagernet.fmt.http.HttpBean", ::HttpBean
) {
    override fun extract(value: HttpBean): JsonObject = buildJsonObject {
        putStandardV2RayBean(value)
        putStringField("username", value.username)
        putStringField("password", value.password)
    }

    override fun fill(value: HttpBean, json: JsonObject) {
        fillStandardV2RayBean(value, json)
        value.username = json.stringField("username")
        value.password = json.stringField("password")
    }
}

object ShadowsocksBeanSerializer : BeanJsonSerializer<ShadowsocksBean>(
    "io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean", ::ShadowsocksBean
) {
    override fun extract(value: ShadowsocksBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("method", value.method)
        putStringField("password", value.password)
        putStringField("plugin", value.plugin)
        putBooleanField("sUoT", value.sUoT)
    }

    override fun fill(value: ShadowsocksBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.method = json.stringField("method")
        value.password = json.stringField("password")
        value.plugin = json.stringField("plugin")
        value.sUoT = json.booleanField("sUoT")
    }
}

object VMessBeanSerializer : BeanJsonSerializer<VMessBean>(
    "io.nekohasekai.sagernet.fmt.v2ray.VMessBean", ::VMessBean
) {
    override fun extract(value: VMessBean): JsonObject = buildJsonObject {
        putStandardV2RayBean(value)
        putIntField("alterId", value.alterId)
    }

    override fun fill(value: VMessBean, json: JsonObject) {
        fillStandardV2RayBean(value, json)
        value.alterId = json.intField("alterId")
    }
}

object TrojanBeanSerializer : BeanJsonSerializer<TrojanBean>(
    "io.nekohasekai.sagernet.fmt.trojan.TrojanBean", ::TrojanBean
) {
    override fun extract(value: TrojanBean): JsonObject = buildJsonObject {
        putStandardV2RayBean(value)
        putStringField("password", value.password)
    }

    override fun fill(value: TrojanBean, json: JsonObject) {
        fillStandardV2RayBean(value, json)
        value.password = json.stringField("password")
    }
}

object ShadowTLSBeanSerializer : BeanJsonSerializer<ShadowTLSBean>(
    "moe.matsuri.nb4a.proxy.shadowtls.ShadowTLSBean", ::ShadowTLSBean
) {
    override fun extract(value: ShadowTLSBean): JsonObject = buildJsonObject {
        putStandardV2RayBean(value)
        putIntField("version", value.version)
        putStringField("password", value.password)
    }

    override fun fill(value: ShadowTLSBean, json: JsonObject) {
        fillStandardV2RayBean(value, json)
        value.version = json.intField("version")
        value.password = json.stringField("password")
    }
}

object TrojanGoBeanSerializer : BeanJsonSerializer<TrojanGoBean>(
    "io.nekohasekai.sagernet.fmt.trojan_go.TrojanGoBean", ::TrojanGoBean
) {
    override fun extract(value: TrojanGoBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("password", value.password)
        putStringField("sni", value.sni)
        putStringField("type", value.type)
        putStringField("host", value.host)
        putStringField("path", value.path)
        putStringField("encryption", value.encryption)
        putStringField("plugin", value.plugin)
        putBooleanField("allowInsecure", value.allowInsecure)
    }

    override fun fill(value: TrojanGoBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.password = json.stringField("password")
        value.sni = json.stringField("sni")
        value.type = json.stringField("type")
        value.host = json.stringField("host")
        value.path = json.stringField("path")
        value.encryption = json.stringField("encryption")
        value.plugin = json.stringField("plugin")
        value.allowInsecure = json.booleanField("allowInsecure")
    }
}

object MieruBeanSerializer : BeanJsonSerializer<MieruBean>(
    "io.nekohasekai.sagernet.fmt.mieru.MieruBean", ::MieruBean
) {
    override fun extract(value: MieruBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("protocol", value.protocol)
        putStringField("username", value.username)
        putStringField("password", value.password)
        putIntField("mtu", value.mtu)
    }

    override fun fill(value: MieruBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.protocol = json.stringField("protocol")
        value.username = json.stringField("username")
        value.password = json.stringField("password")
        value.mtu = json.intField("mtu")
    }
}

object NaiveBeanSerializer : BeanJsonSerializer<NaiveBean>(
    "io.nekohasekai.sagernet.fmt.naive.NaiveBean", ::NaiveBean
) {
    override fun extract(value: NaiveBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("proto", value.proto)
        putStringField("username", value.username)
        putStringField("password", value.password)
        putStringField("extraHeaders", value.extraHeaders)
        putStringField("sni", value.sni)
        putStringField("certificates", value.certificates)
        putIntField("insecureConcurrency", value.insecureConcurrency)
        putBooleanField("sUoT", value.sUoT)
        putBooleanField("enableECH", value.enableECH)
        putStringField("echConfig", value.echConfig)
        putStringField("echQueryServerName", value.echQueryServerName)
        putBooleanField("tlsFragment", value.tlsFragment)
        putBooleanField("tlsRecordFragment", value.tlsRecordFragment)
        putStringField("certPublicKeySha256", value.certPublicKeySha256)
    }

    override fun fill(value: NaiveBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.proto = json.stringField("proto")
        value.username = json.stringField("username")
        value.password = json.stringField("password")
        value.extraHeaders = json.stringField("extraHeaders")
        value.sni = json.stringField("sni")
        value.certificates = json.stringField("certificates")
        value.insecureConcurrency = json.intField("insecureConcurrency")
        value.sUoT = json.booleanField("sUoT")
        value.enableECH = json.booleanField("enableECH")
        value.echConfig = json.stringField("echConfig")
        value.echQueryServerName = json.stringField("echQueryServerName")
        value.tlsFragment = json.booleanField("tlsFragment")
        value.tlsRecordFragment = json.booleanField("tlsRecordFragment")
        value.certPublicKeySha256 = json.stringField("certPublicKeySha256")
    }
}

object HysteriaBeanSerializer : BeanJsonSerializer<HysteriaBean>(
    "io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean", ::HysteriaBean
) {
    override fun extract(value: HysteriaBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putIntField("protocolVersion", value.protocolVersion)
        putStringField("serverPorts", value.serverPorts)
        putIntField("authPayloadType", value.authPayloadType)
        putStringField("authPayload", value.authPayload)
        putIntField("protocol", value.protocol)
        putStringField("obfuscation", value.obfuscation)
        putStringField("sni", value.sni)
        putStringField("alpn", value.alpn)
        putIntField("uploadMbps", value.uploadMbps)
        putIntField("downloadMbps", value.downloadMbps)
        putBooleanField("allowInsecure", value.allowInsecure)
        putStringField("caText", value.caText)
        putIntField("streamReceiveWindow", value.streamReceiveWindow)
        putIntField("connectionReceiveWindow", value.connectionReceiveWindow)
        putBooleanField("disableMtuDiscovery", value.disableMtuDiscovery)
        putIntField("hopInterval", value.hopInterval)
        putStringField("obfsType", value.obfsType)
        putIntField("obfsMinPacketSize", value.obfsMinPacketSize)
        putIntField("obfsMaxPacketSize", value.obfsMaxPacketSize)
        putIntField("hopIntervalMax", value.hopIntervalMax)
        putStringField("bbrProfile", value.bbrProfile)
        putBooleanField("disableChromeParrot", value.disableChromeParrot)
        putStringField("realmServerUrl", value.realmServerUrl)
        putStringField("realmToken", value.realmToken)
        putStringField("realmId", value.realmId)
        putStringField("realmStunServers", value.realmStunServers)
        putIntField("realmIpVersion", value.realmIpVersion)
        putBooleanField("tlsFragment", value.tlsFragment)
        putBooleanField("tlsRecordFragment", value.tlsRecordFragment)
        putStringField("certPublicKeySha256", value.certPublicKeySha256)
        putBooleanField("enableECH", value.enableECH)
        putStringField("echConfig", value.echConfig)
        putStringField("echQueryServerName", value.echQueryServerName)
    }

    override fun fill(value: HysteriaBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.protocolVersion = json.intField("protocolVersion")
        value.serverPorts = json.stringField("serverPorts")
        value.authPayloadType = json.intField("authPayloadType")
        value.authPayload = json.stringField("authPayload")
        value.protocol = json.intField("protocol")
        value.obfuscation = json.stringField("obfuscation")
        value.sni = json.stringField("sni")
        value.alpn = json.stringField("alpn")
        value.uploadMbps = json.intField("uploadMbps")
        value.downloadMbps = json.intField("downloadMbps")
        value.allowInsecure = json.booleanField("allowInsecure")
        value.caText = json.stringField("caText")
        value.streamReceiveWindow = json.intField("streamReceiveWindow")
        value.connectionReceiveWindow = json.intField("connectionReceiveWindow")
        value.disableMtuDiscovery = json.booleanField("disableMtuDiscovery")
        value.hopInterval = json.intField("hopInterval")
        value.obfsType = json.stringField("obfsType")
        value.obfsMinPacketSize = json.intField("obfsMinPacketSize")
        value.obfsMaxPacketSize = json.intField("obfsMaxPacketSize")
        value.hopIntervalMax = json.intField("hopIntervalMax")
        value.bbrProfile = json.stringField("bbrProfile")
        value.disableChromeParrot = json.booleanField("disableChromeParrot")
        value.realmServerUrl = json.stringField("realmServerUrl")
        value.realmToken = json.stringField("realmToken")
        value.realmId = json.stringField("realmId")
        value.realmStunServers = json.stringField("realmStunServers")
        value.realmIpVersion = json.intField("realmIpVersion")
        value.tlsFragment = json.booleanField("tlsFragment")
        value.tlsRecordFragment = json.booleanField("tlsRecordFragment")
        value.certPublicKeySha256 = json.stringField("certPublicKeySha256")
        value.enableECH = json.booleanField("enableECH")
        value.echConfig = json.stringField("echConfig")
        value.echQueryServerName = json.stringField("echQueryServerName")
    }
}

object SSHBeanSerializer : BeanJsonSerializer<SSHBean>(
    "io.nekohasekai.sagernet.fmt.ssh.SSHBean", ::SSHBean
) {
    override fun extract(value: SSHBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("username", value.username)
        putIntField("authType", value.authType)
        putStringField("password", value.password)
        putStringField("privateKey", value.privateKey)
        putStringField("privateKeyPassphrase", value.privateKeyPassphrase)
        putStringField("publicKey", value.publicKey)
    }

    override fun fill(value: SSHBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.username = json.stringField("username")
        value.authType = json.intField("authType")
        value.password = json.stringField("password")
        value.privateKey = json.stringField("privateKey")
        value.privateKeyPassphrase = json.stringField("privateKeyPassphrase")
        value.publicKey = json.stringField("publicKey")
    }
}

object WireGuardBeanSerializer : BeanJsonSerializer<WireGuardBean>(
    "io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean", ::WireGuardBean
) {
    override fun extract(value: WireGuardBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("localAddress", value.localAddress)
        putStringField("privateKey", value.privateKey)
        putStringField("peerPublicKey", value.peerPublicKey)
        putStringField("peerPreSharedKey", value.peerPreSharedKey)
        putIntField("mtu", value.mtu)
        putStringField("reserved", value.reserved)
    }

    override fun fill(value: WireGuardBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.localAddress = json.stringField("localAddress")
        value.privateKey = json.stringField("privateKey")
        value.peerPublicKey = json.stringField("peerPublicKey")
        value.peerPreSharedKey = json.stringField("peerPreSharedKey")
        value.mtu = json.intField("mtu")
        value.reserved = json.stringField("reserved")
    }
}

object TuicBeanSerializer : BeanJsonSerializer<TuicBean>(
    "io.nekohasekai.sagernet.fmt.tuic.TuicBean", ::TuicBean
) {
    override fun extract(value: TuicBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("token", value.token)
        putStringField("caText", value.caText)
        putStringField("udpRelayMode", value.udpRelayMode)
        putStringField("congestionController", value.congestionController)
        putStringField("alpn", value.alpn)
        putBooleanField("disableSNI", value.disableSNI)
        putBooleanField("reduceRTT", value.reduceRTT)
        putIntField("mtu", value.mtu)
        putStringField("sni", value.sni)
        putBooleanField("fastConnect", value.fastConnect)
        putBooleanField("allowInsecure", value.allowInsecure)
        putStringField("customJSON", value.customJSON)
        putIntField("protocolVersion", value.protocolVersion)
        putStringField("uuid", value.uuid)
        putBooleanField("enableECH", value.enableECH)
        putStringField("echConfig", value.echConfig)
        putStringField("echQueryServerName", value.echQueryServerName)
        putBooleanField("tlsFragment", value.tlsFragment)
        putBooleanField("tlsRecordFragment", value.tlsRecordFragment)
        putStringField("certPublicKeySha256", value.certPublicKeySha256)
    }

    override fun fill(value: TuicBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.token = json.stringField("token")
        value.caText = json.stringField("caText")
        value.udpRelayMode = json.stringField("udpRelayMode")
        value.congestionController = json.stringField("congestionController")
        value.alpn = json.stringField("alpn")
        value.disableSNI = json.booleanField("disableSNI")
        value.reduceRTT = json.booleanField("reduceRTT")
        value.mtu = json.intField("mtu")
        value.sni = json.stringField("sni")
        value.fastConnect = json.booleanField("fastConnect")
        value.allowInsecure = json.booleanField("allowInsecure")
        value.customJSON = json.stringField("customJSON")
        value.protocolVersion = json.intField("protocolVersion")
        value.uuid = json.stringField("uuid")
        value.enableECH = json.booleanField("enableECH")
        value.echConfig = json.stringField("echConfig")
        value.echQueryServerName = json.stringField("echQueryServerName")
        value.tlsFragment = json.booleanField("tlsFragment")
        value.tlsRecordFragment = json.booleanField("tlsRecordFragment")
        value.certPublicKeySha256 = json.stringField("certPublicKeySha256")
    }
}

object AnyTLSBeanSerializer : BeanJsonSerializer<AnyTLSBean>(
    "moe.matsuri.nb4a.proxy.anytls.AnyTLSBean", ::AnyTLSBean
) {
    override fun extract(value: AnyTLSBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("password", value.password)
        putStringField("sni", value.sni)
        putStringField("alpn", value.alpn)
        putStringField("certificates", value.certificates)
        putStringField("utlsFingerprint", value.utlsFingerprint)
        putBooleanField("allowInsecure", value.allowInsecure)
        putStringField("echConfig", value.echConfig)
        putBooleanField("enableECH", value.enableECH)
        putStringField("echQueryServerName", value.echQueryServerName)
        putBooleanField("tlsFragment", value.tlsFragment)
        putBooleanField("tlsRecordFragment", value.tlsRecordFragment)
        putStringField("certPublicKeySha256", value.certPublicKeySha256)
    }

    override fun fill(value: AnyTLSBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.password = json.stringField("password")
        value.sni = json.stringField("sni")
        value.alpn = json.stringField("alpn")
        value.certificates = json.stringField("certificates")
        value.utlsFingerprint = json.stringField("utlsFingerprint")
        value.allowInsecure = json.booleanField("allowInsecure")
        value.echConfig = json.stringField("echConfig")
        value.enableECH = json.booleanField("enableECH")
        value.echQueryServerName = json.stringField("echQueryServerName")
        value.tlsFragment = json.booleanField("tlsFragment")
        value.tlsRecordFragment = json.booleanField("tlsRecordFragment")
        value.certPublicKeySha256 = json.stringField("certPublicKeySha256")
    }
}

object ChainBeanSerializer : BeanJsonSerializer<ChainBean>(
    "io.nekohasekai.sagernet.fmt.internal.ChainBean", ::ChainBean
) {
    override fun extract(value: ChainBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        // The legacy layout never stored serverAddress/serverPort for
        // ChainBean; JSON keeps them too (a superset — old readers of new
        // data do not exist, and new readers accept both).
        value.proxies?.let { proxies ->
            put("proxies", JsonArray(proxies.map { JsonPrimitive(it) }))
        }
    }

    override fun fill(value: ChainBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.proxies = json.longListField("proxies")?.let { ArrayList(it) }
    }
}

object ConfigBeanSerializer : BeanJsonSerializer<ConfigBean>(
    "moe.matsuri.nb4a.proxy.config.ConfigBean", ::ConfigBean
) {
    override fun extract(value: ConfigBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putIntField("type", value.type)
        putStringField("config", value.config)
    }

    override fun fill(value: ConfigBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.type = json.intField("type")
        value.config = json.stringField("config")
    }
}

object NekoBeanSerializer : BeanJsonSerializer<NekoBean>(
    "moe.matsuri.nb4a.proxy.neko.NekoBean", ::NekoBean
) {
    override fun extract(value: NekoBean): JsonObject = buildJsonObject {
        putAbstractBean(value)
        putStringField("plgId", value.plgId)
        putStringField("protocolId", value.protocolId)
        // sharedStorage is an org.json.JSONObject; stored as its JSON text,
        // mirroring the legacy writer which stored sharedStorage.toString().
        putStringField("sharedStorage", value.sharedStorage?.toString())
    }

    override fun fill(value: NekoBean, json: JsonObject) {
        fillAbstractBean(value, json)
        value.plgId = json.stringField("plgId")
        value.protocolId = json.stringField("protocolId")
        json.stringField("sharedStorage")?.let { value.sharedStorage = NekoBean.tryParseJSON(it) }
    }
}

object SubscriptionBeanSerializer : BeanJsonSerializer<SubscriptionBean>(
    "io.nekohasekai.sagernet.database.SubscriptionBean", ::SubscriptionBean
) {
    override fun extract(value: SubscriptionBean): JsonObject = buildJsonObject {
        putIntField("type", value.type)
        putStringField("link", value.link)
        // The legacy layout silently dropped token/bytesUsed/bytesRemaining/
        // username/expiryDate/protocols on every round-trip. JSON keeps all
        // fields; old payloads simply lack these keys and decode to defaults.
        putStringField("token", value.token)
        putBooleanField("forceResolve", value.forceResolve)
        putBooleanField("deduplication", value.deduplication)
        putBooleanField("updateWhenConnectedOnly", value.updateWhenConnectedOnly)
        putStringField("customUserAgent", value.customUserAgent)
        putStringField("customHeaders", value.customHeaders)
        putBooleanField("postUpdatePipeline", value.postUpdatePipeline)
        putBooleanField("autoUpdate", value.autoUpdate)
        putIntField("autoUpdateDelay", value.autoUpdateDelay)
        putIntField("lastUpdated", value.lastUpdated)
        putLongField("bytesUsed", value.bytesUsed)
        putLongField("bytesRemaining", value.bytesRemaining)
        putStringField("username", value.username)
        putIntField("expiryDate", value.expiryDate)
        value.protocols?.let { protocols ->
            put("protocols", JsonArray(protocols.map { JsonPrimitive(it) }))
        }
        putStringField("subscriptionUserinfo", value.subscriptionUserinfo)
    }

    override fun fill(value: SubscriptionBean, json: JsonObject) {
        value.type = json.intField("type")
        value.link = json.stringField("link")
        value.token = json.stringField("token")
        value.forceResolve = json.booleanField("forceResolve")
        value.deduplication = json.booleanField("deduplication")
        value.updateWhenConnectedOnly = json.booleanField("updateWhenConnectedOnly")
        value.customUserAgent = json.stringField("customUserAgent")
        value.customHeaders = json.stringField("customHeaders")
        value.postUpdatePipeline = json.booleanField("postUpdatePipeline")
        value.autoUpdate = json.booleanField("autoUpdate")
        value.autoUpdateDelay = json.intField("autoUpdateDelay")
        value.lastUpdated = json.intField("lastUpdated")
        value.bytesUsed = json.longField("bytesUsed")
        value.bytesRemaining = json.longField("bytesRemaining")
        value.username = json.stringField("username")
        value.expiryDate = json.intField("expiryDate")
        value.protocols = json.stringListField("protocols")?.let { ArrayList(it) }
        value.subscriptionUserinfo = json.stringField("subscriptionUserinfo")
    }

    /** Field subset written by the legacy `serializeForShare`. */
    fun extractForShare(value: SubscriptionBean): JsonObject = buildJsonObject {
        putIntField("type", value.type)
        putStringField("link", value.link)
        putBooleanField("forceResolve", value.forceResolve)
        putBooleanField("deduplication", value.deduplication)
        putBooleanField("updateWhenConnectedOnly", value.updateWhenConnectedOnly)
        putStringField("customUserAgent", value.customUserAgent)
    }

    /** Counterpart of the legacy `deserializeFromShare`. */
    fun fillFromShare(value: SubscriptionBean, json: JsonObject) {
        value.type = json.intField("type")
        value.link = json.stringField("link")
        value.forceResolve = json.booleanField("forceResolve")
        value.deduplication = json.booleanField("deduplication")
        value.updateWhenConnectedOnly = json.booleanField("updateWhenConnectedOnly")
        value.customUserAgent = json.stringField("customUserAgent")
    }
}

object ProxyGroupSerializer : BeanJsonSerializer<ProxyGroup>(
    "io.nekohasekai.sagernet.database.ProxyGroup", ::ProxyGroup
) {
    override fun extract(value: ProxyGroup): JsonObject = buildJsonObject {
        if (value.export) {
            // Share form, mirroring the legacy export branch: no ids, and
            // the subscription is reduced to its share fields.
            putStringField("name", value.name)
            putIntField("type", value.type)
            value.subscription?.let {
                put("subscription", SubscriptionBeanSerializer.extractForShare(it))
            }
        } else {
            putLongField("id", value.id)
            putLongField("userOrder", value.userOrder)
            putBooleanField("ungrouped", value.ungrouped)
            putStringField("name", value.name)
            putIntField("type", value.type)
            value.subscription?.let {
                put("subscription", SubscriptionBeanSerializer.extract(it))
            }
            putIntField("order", value.order)
            // isSelector/frontProxy/landingProxy were never part of the
            // legacy stream (Room keeps them as plain columns); JSON keeps
            // them so parcel round-trips no longer reset them.
            putBooleanField("isSelector", value.isSelector)
            putLongField("frontProxy", value.frontProxy)
            putLongField("landingProxy", value.landingProxy)
        }
    }

    override fun fill(value: ProxyGroup, json: JsonObject) {
        if (value.export) {
            value.name = json.stringField("name")
            json.intField("type")?.let { value.type = it }
            // The legacy export reader always materializes a SubscriptionBean.
            val subscription = SubscriptionBean()
            json.objectField("subscription")?.let {
                SubscriptionBeanSerializer.fillFromShare(subscription, it)
            }
            value.subscription = subscription
        } else {
            value.id = json.longField("id") ?: 0L
            value.userOrder = json.longField("userOrder") ?: 0L
            value.ungrouped = json.booleanField("ungrouped") ?: false
            value.name = json.stringField("name")
            json.intField("type")?.let { value.type = it }
            value.subscription = json.objectField("subscription")?.let { subJson ->
                SubscriptionBean().also { SubscriptionBeanSerializer.fill(it, subJson) }
            }
            value.order = json.intField("order") ?: value.order
            value.isSelector = json.booleanField("isSelector") ?: false
            value.frontProxy = json.longField("frontProxy") ?: -1L
            value.landingProxy = json.longField("landingProxy") ?: -1L
        }
    }
}

// ---------------------------------------------------------------------------
// Registry used by KryoConverters
// ---------------------------------------------------------------------------

object BeanJson {

    /** "XBJ" + format version 0x01. */
    private val MAGIC = byteArrayOf(0x58, 0x42, 0x4A, 0x01)

    val format: Json = Json {
        ignoreUnknownKeys = true
    }

    @JvmStatic
    fun isJsonFormat(bytes: ByteArray): Boolean =
        bytes.size > MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }

    /**
     * Encodes [bean] as magic + UTF-8 JSON, or returns null when the type
     * has no registered JSON serializer (currently only ProxyEntity, whose
     * own buffer layout stays on the legacy writer in KryoConverters).
     */
    @JvmStatic
    fun encode(bean: Serializable): ByteArray? {
        val json = extractJson(bean) ?: return null
        val text = format.encodeToString(JsonObject.serializer(), json)
        return MAGIC + text.toByteArray(Charsets.UTF_8)
    }

    /** Fills [bean] from a payload previously produced by [encode]. */
    @JvmStatic
    fun decodeInto(bean: Serializable, bytes: ByteArray) {
        val text = String(bytes, MAGIC.size, bytes.size - MAGIC.size, Charsets.UTF_8)
        fillJson(bean, format.parseToJsonElement(text).jsonObject)
    }

    private fun extractJson(bean: Serializable): JsonObject? = when (bean) {
        is SOCKSBean -> SOCKSBeanSerializer.extract(bean)
        is HttpBean -> HttpBeanSerializer.extract(bean)
        is ShadowsocksBean -> ShadowsocksBeanSerializer.extract(bean)
        is VMessBean -> VMessBeanSerializer.extract(bean)
        is TrojanBean -> TrojanBeanSerializer.extract(bean)
        is ShadowTLSBean -> ShadowTLSBeanSerializer.extract(bean)
        is TrojanGoBean -> TrojanGoBeanSerializer.extract(bean)
        is MieruBean -> MieruBeanSerializer.extract(bean)
        is NaiveBean -> NaiveBeanSerializer.extract(bean)
        is HysteriaBean -> HysteriaBeanSerializer.extract(bean)
        is SSHBean -> SSHBeanSerializer.extract(bean)
        is WireGuardBean -> WireGuardBeanSerializer.extract(bean)
        is TuicBean -> TuicBeanSerializer.extract(bean)
        is AnyTLSBean -> AnyTLSBeanSerializer.extract(bean)
        is ChainBean -> ChainBeanSerializer.extract(bean)
        is ConfigBean -> ConfigBeanSerializer.extract(bean)
        is NekoBean -> NekoBeanSerializer.extract(bean)
        is SubscriptionBean -> SubscriptionBeanSerializer.extract(bean)
        is ProxyGroup -> ProxyGroupSerializer.extract(bean)
        else -> null
    }

    private fun fillJson(bean: Serializable, json: JsonObject) {
        when (bean) {
            is SOCKSBean -> SOCKSBeanSerializer.fill(bean, json)
            is HttpBean -> HttpBeanSerializer.fill(bean, json)
            is ShadowsocksBean -> ShadowsocksBeanSerializer.fill(bean, json)
            is VMessBean -> VMessBeanSerializer.fill(bean, json)
            is TrojanBean -> TrojanBeanSerializer.fill(bean, json)
            is ShadowTLSBean -> ShadowTLSBeanSerializer.fill(bean, json)
            is TrojanGoBean -> TrojanGoBeanSerializer.fill(bean, json)
            is MieruBean -> MieruBeanSerializer.fill(bean, json)
            is NaiveBean -> NaiveBeanSerializer.fill(bean, json)
            is HysteriaBean -> HysteriaBeanSerializer.fill(bean, json)
            is SSHBean -> SSHBeanSerializer.fill(bean, json)
            is WireGuardBean -> WireGuardBeanSerializer.fill(bean, json)
            is TuicBean -> TuicBeanSerializer.fill(bean, json)
            is AnyTLSBean -> AnyTLSBeanSerializer.fill(bean, json)
            is ChainBean -> ChainBeanSerializer.fill(bean, json)
            is ConfigBean -> ConfigBeanSerializer.fill(bean, json)
            is NekoBean -> NekoBeanSerializer.fill(bean, json)
            is SubscriptionBean -> SubscriptionBeanSerializer.fill(bean, json)
            is ProxyGroup -> ProxyGroupSerializer.fill(bean, json)
            else -> throw SerializationException(
                "No JSON serializer registered for ${bean.javaClass.name}"
            )
        }
    }
}
