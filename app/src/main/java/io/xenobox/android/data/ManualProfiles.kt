package io.xenobox.android.data

import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.http.HttpBean
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.internal.ChainBean
import io.nekohasekai.sagernet.fmt.internal.InternalBean
import io.nekohasekai.sagernet.fmt.mieru.MieruBean
import io.nekohasekai.sagernet.fmt.naive.NaiveBean
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.fmt.ssh.SSHBean
import io.nekohasekai.sagernet.fmt.trojan.TrojanBean
import io.nekohasekai.sagernet.fmt.trojan_go.TrojanGoBean
import io.nekohasekai.sagernet.fmt.tuic.TuicBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
import java.lang.reflect.Modifier
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean
import moe.matsuri.nb4a.proxy.config.ConfigBean
import moe.matsuri.nb4a.proxy.shadowtls.ShadowTLSBean

enum class ManualProtocol(val title: String, private val factory: () -> AbstractBean) {
    Socks("SOCKS", ::SOCKSBean), Http("HTTP", ::HttpBean), Shadowsocks("Shadowsocks", ::ShadowsocksBean),
    VMess("VMess", ::VMessBean), VLess("VLESS", ::VMessBean), Trojan("Trojan", ::TrojanBean),
    TrojanGo("Trojan-Go", ::TrojanGoBean), Mieru("Mieru", ::MieruBean), Naive("Naïve", ::NaiveBean),
    Hysteria("Hysteria", ::HysteriaBean), Tuic("TUIC", ::TuicBean), Ssh("SSH", ::SSHBean),
    WireGuard("WireGuard", ::WireGuardBean), ShadowTls("ShadowTLS", ::ShadowTLSBean),
    AnyTls("AnyTLS", ::AnyTLSBean), Custom("自定义配置", ::ConfigBean), Chain("链式代理", ::ChainBean);

    private fun prototype() = factory().apply { initializeDefaultValues() }
    private fun fields(bean: AbstractBean) = bean.javaClass.fields.filter { field ->
        !Modifier.isStatic(field.modifiers) && !Modifier.isTransient(field.modifiers) &&
            field.type in supportedTypes && !(bean is InternalBean && field.name in setOf("serverAddress", "serverPort")) &&
            !(this == VLess && field.name == "alterId")
    }.sortedWith(compareBy({ preferredOrder.indexOf(it.name).let { index -> if (index < 0) Int.MAX_VALUE else index } }, { it.name }))

    fun form(bean: AbstractBean = prototype()): List<ManualField> {
        return fields(bean).map { field ->
            val id = field.name
            ManualField(id, labels[id] ?: id, field.get(bean)?.toString().orEmpty(),
                field.type == Boolean::class.javaObjectType,
                id.contains("password", true) || id.contains("privateKey", true) || id == "uuid")
        }
    }

    fun make(values: Map<String, String>, chains: List<Long>, bean: AbstractBean = prototype()): AbstractBean {
        fields(bean).forEach { field ->
            val raw = values[field.name] ?: return@forEach
            when (field.type) {
                String::class.java -> field.set(bean, raw)
                Boolean::class.javaObjectType -> field.set(bean, raw.toBooleanStrict())
                Int::class.javaObjectType -> field.set(bean, raw.toIntOrNull().also {
                    require(raw.isBlank() || it != null)
                })
                Long::class.javaObjectType -> field.set(bean, raw.toLongOrNull().also {
                    require(raw.isBlank() || it != null)
                })
                Double::class.javaObjectType -> field.set(bean, raw.toDoubleOrNull().also {
                    require(raw.isBlank() || it != null)
                })
            }
        }
        if (this == VLess) (bean as VMessBean).alterId = -1
        if (bean is ChainBean) {
            require(chains.isNotEmpty())
            bean.proxies = chains
        } else if (bean is ConfigBean) {
            require(bean.config.isNotBlank())
        } else {
            require(bean.serverAddress.isNotBlank() && bean.serverPort in 1..65535)
        }
        bean.initializeDefaultValues()
        return bean
    }

    companion object {
        fun of(bean: AbstractBean): ManualProtocol? = when (bean) {
            is VMessBean -> if (bean.alterId == -1) VLess else VMess
            else -> entries.firstOrNull { it.factory().javaClass == bean.javaClass }
        }

        private val supportedTypes = setOf(String::class.java, Boolean::class.javaObjectType,
            Int::class.javaObjectType, Long::class.javaObjectType, Double::class.javaObjectType)
        private val preferredOrder = listOf("name", "serverAddress", "serverPort", "username", "password",
            "uuid", "security", "sni", "method", "type", "config")
        private val labels = mapOf(
            "name" to "名称", "serverAddress" to "服务器地址", "serverPort" to "端口",
            "username" to "用户名", "password" to "密码", "privateKey" to "私钥",
            "method" to "加密方法", "sni" to "SNI", "allowInsecure" to "放宽 TLS 校验",
            "config" to "配置 JSON", "customConfigJson" to "自定义配置覆写",
            "customOutboundJson" to "自定义出站覆写", "protocolVersion" to "协议版本",
            // TLS extras unified in 0.2.28 (fragment / pinning / ECH)
            "tlsFragment" to "TLS 分片", "tlsRecordFragment" to "TLS 记录分片",
            "certPublicKeySha256" to "证书公钥 SHA256 锁定",
            "enableECH" to "启用 ECH", "echConfig" to "ECH 配置",
            "echQueryServerName" to "ECH 查询域名",
            // Hysteria2 additions in 0.2.28 (gecko / hop max / BBR / realm)
            "obfsType" to "混淆类型（salamander / gecko）",
            "obfsMinPacketSize" to "Gecko 最小包大小", "obfsMaxPacketSize" to "Gecko 最大包大小",
            "hopIntervalMax" to "端口跳跃最大间隔（秒）",
            "bbrProfile" to "BBR 配置（standard / conservative / aggressive）",
            "disableChromeParrot" to "禁用 Chrome QUIC 指纹模仿",
            "realmServerUrl" to "Realm 服务器 URL", "realmToken" to "Realm 令牌",
            "realmId" to "Realm ID", "realmStunServers" to "Realm STUN 服务器",
            "realmIpVersion" to "Realm IP 版本（0/4/6）",
        )
    }
}

data class ManualField(val id: String, val label: String, val initial: String,
    val toggle: Boolean, val sensitive: Boolean)
