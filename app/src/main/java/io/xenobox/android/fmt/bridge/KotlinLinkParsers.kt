package io.xenobox.android.fmt.bridge

import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.shadowsocks.parseShadowsocks
import io.nekohasekai.sagernet.fmt.shadowsocks.toUri
import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.fmt.v2ray.parseV2Ray
import io.nekohasekai.sagernet.fmt.v2ray.toUriVMessVLESSTrojan

/**
 * [LinkParser] 的 Kotlin 默认实现：把现有解析/导出函数包装成接口。
 *
 * 这是接口层的默认与回退实现——Rust 实现（rust/xenocore）接入后按 scheme 替换，
 * 对拍不一致时撤下替换即回到这里。包装只做类型适配，不改变解析行为：
 * - parse 走原函数（parseShadowsocks / parseV2Ray），拿到的是「未套默认值」的 Bean，
 *   字段原样搬进 [ParsedProfile]；
 * - buildUri 先把 [ParsedProfile] 还原成 Bean 并 initializeDefaultValues()，
 *   再调原导出函数（toUri / toUriVMessVLESSTrojan），
 *   因为原导出函数默认 Bean 字段已非空（应用内也总是先套默认值再导出）。
 */

class ShadowsocksKotlinParser : LinkParser {

    override val schemes: Set<String> = setOf(ParsedProfile.Shadowsocks.SCHEME)

    override fun parse(link: String): ParsedProfile {
        return parseShadowsocks(link).toParsedProfile()
    }

    override fun buildUri(profile: ParsedProfile): String {
        require(profile is ParsedProfile.Shadowsocks) {
            "ShadowsocksKotlinParser cannot build uri for ${profile.scheme}"
        }
        val bean = profile.toBean()
        bean.initializeDefaultValues()
        return bean.toUri()
    }
}

class VlessKotlinParser : LinkParser {

    override val schemes: Set<String> = setOf(ParsedProfile.Vless.SCHEME)

    override fun parse(link: String): ParsedProfile {
        require(link.startsWith("vless://")) { "not a vless link: $link" }
        val bean = parseV2Ray(link)
        require(bean.isVLESS) { "link did not parse as VLESS: $link" }
        return bean.toParsedProfile()
    }

    override fun buildUri(profile: ParsedProfile): String {
        require(profile is ParsedProfile.Vless) {
            "VlessKotlinParser cannot build uri for ${profile.scheme}"
        }
        val bean = profile.toBean()
        bean.initializeDefaultValues()
        return bean.toUriVMessVLESSTrojan(isTrojan = false)
    }
}

// ---------------------------------------------------------------------------
// Bean <-> ParsedProfile 映射。
//
// 约定：只搬运非空字段。toBean 不套默认值——把「链接没写什么」如实保留为
// Bean 的空字段，后续由调用方按现有流程 initializeDefaultValues()，
// 与 parseProxies 当前行为一致。
// ---------------------------------------------------------------------------

fun ShadowsocksBean.toParsedProfile(): ParsedProfile.Shadowsocks {
    return ParsedProfile.Shadowsocks(
        name = name,
        serverAddress = serverAddress,
        serverPort = serverPort,
        method = method,
        password = password,
        plugin = plugin,
        sUoT = sUoT,
    )
}

fun ParsedProfile.Shadowsocks.toBean(): ShadowsocksBean {
    val profile = this
    return ShadowsocksBean().apply {
        profile.name?.let { name = it }
        profile.serverAddress?.let { serverAddress = it }
        profile.serverPort?.let { serverPort = it }
        profile.method?.let { method = it }
        profile.password?.let { password = it }
        profile.plugin?.let { plugin = it }
        profile.sUoT?.let { sUoT = it }
    }
}

fun StandardV2RayBean.toParsedProfile(): ParsedProfile.Vless {
    return ParsedProfile.Vless(
        name = name,
        serverAddress = serverAddress,
        serverPort = serverPort,
        uuid = uuid,
        flow = encryption,
        type = type,
        host = host,
        path = path,
        security = security,
        sni = sni,
        alpn = alpn,
        utlsFingerprint = utlsFingerprint,
        allowInsecure = allowInsecure,
        realityPubKey = realityPubKey,
        realityShortId = realityShortId,
        wsMaxEarlyData = wsMaxEarlyData,
        earlyDataHeaderName = earlyDataHeaderName,
        certificates = certificates,
        enableECH = enableECH,
        echConfig = echConfig,
        enableMux = enableMux,
        muxPadding = muxPadding,
        muxType = muxType,
        muxConcurrency = muxConcurrency,
        packetEncoding = packetEncoding,
    )
}

fun ParsedProfile.Vless.toBean(): VMessBean {
    val profile = this
    return VMessBean().apply {
        // VLESS 的判别标记：alterId == -1（见 StandardV2RayBean.isVLESS）
        alterId = -1
        profile.name?.let { name = it }
        profile.serverAddress?.let { serverAddress = it }
        profile.serverPort?.let { serverPort = it }
        profile.uuid?.let { uuid = it }
        profile.flow?.let { encryption = it }
        profile.type?.let { type = it }
        profile.host?.let { host = it }
        profile.path?.let { path = it }
        profile.security?.let { security = it }
        profile.sni?.let { sni = it }
        profile.alpn?.let { alpn = it }
        profile.utlsFingerprint?.let { utlsFingerprint = it }
        profile.allowInsecure?.let { allowInsecure = it }
        profile.realityPubKey?.let { realityPubKey = it }
        profile.realityShortId?.let { realityShortId = it }
        profile.wsMaxEarlyData?.let { wsMaxEarlyData = it }
        profile.earlyDataHeaderName?.let { earlyDataHeaderName = it }
        profile.certificates?.let { certificates = it }
        profile.enableECH?.let { enableECH = it }
        profile.echConfig?.let { echConfig = it }
        profile.enableMux?.let { enableMux = it }
        profile.muxPadding?.let { muxPadding = it }
        profile.muxType?.let { muxType = it }
        profile.muxConcurrency?.let { muxConcurrency = it }
        profile.packetEncoding?.let { packetEncoding = it }
    }
}
