package io.xenobox.android.fmt.bridge

/**
 * 解析器桥接层的中立数据结构：一份分享链接解析后的全部字段。
 *
 * 为什么不用现有 Bean 直接做接口类型：
 * 1. Bean（[io.nekohasekai.sagernet.fmt.AbstractBean] 及其子类）是带 Kryo 序列化、
 *    装箱类型与 Android 依赖的 Java 类，UniFFI 无法映射这类类型，Rust 实现没法以它为契约；
 * 2. 中立结构与存储层解耦，Kotlin 实现与未来的 Rust 实现输出同一形状，
 *    可以逐字段对拍（双实现比对），不一致即可回退；
 * 3. Bean 的默认值逻辑（initializeDefaultValues）留在 Bean 层，
 *    本结构只承载「链接里实际写了什么」。
 *
 * 字段约定：
 * - 所有字段可空，null 表示链接中未提供该项（或解析器未设置），
 *   转成 Bean 时不覆盖，由 Bean.initializeDefaultValues() 补默认值，
 *   与现有 parseProxies 的行为一致；
 * - 字段与 Bean 一一对应，对应关系见各数据类注释。
 */
sealed interface ParsedProfile {

    /** 链接 scheme，如 "ss"、"vless"，同时也是 [ParserRegistry] 的路由键。 */
    val scheme: String

    /** 对应 AbstractBean.name（链接 # 片段的备注名）。 */
    val name: String?

    /** 对应 AbstractBean.serverAddress。 */
    val serverAddress: String?

    /** 对应 AbstractBean.serverPort。 */
    val serverPort: Int?

    /**
     * 对应 [io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean]：
     * - [method]     ↔ ShadowsocksBean.method
     * - [password]   ↔ ShadowsocksBean.password
     * - [plugin]     ↔ ShadowsocksBean.plugin（完整插件串，如 "obfs-local;obfs=http"）
     * - [sUoT]       ↔ ShadowsocksBean.sUoT（UDP over TCP；现有 ss 解析器从不设置，保持 null）
     *
     * AbstractBean.customOutboundJson / customConfigJson 不是链接内容，不在本结构内。
     */
    data class Shadowsocks(
        override val name: String? = null,
        override val serverAddress: String? = null,
        override val serverPort: Int? = null,
        val method: String? = null,
        val password: String? = null,
        val plugin: String? = null,
        val sUoT: Boolean? = null,
    ) : ParsedProfile {
        override val scheme: String get() = SCHEME

        companion object {
            const val SCHEME = "ss"
        }
    }

    /**
     * 对应 [io.nekohasekai.sagernet.fmt.v2ray.VMessBean]（VLESS 形态，alterId == -1）：
     * - [uuid]              ↔ StandardV2RayBean.uuid
     * - [flow]              ↔ StandardV2RayBean.encryption（VLESS 时该字段存 flow，
     *                         链接参数 flow，解析时去掉 "-udp443" 后缀）
     * - [type]              ↔ StandardV2RayBean.type（传输类型 tcp/ws/http/grpc/httpupgrade/quic）
     * - [host]              ↔ StandardV2RayBean.host
     * - [path]              ↔ StandardV2RayBean.path（grpc 时为 serviceName）
     * - [security]          ↔ StandardV2RayBean.security（已归一化：reality 在解析时被改写为
     *                         "tls"，公钥/短 ID 另存下面两个字段，与现有 parseDuckSoft 行为一致）
     * - [sni]               ↔ StandardV2RayBean.sni
     * - [alpn]              ↔ StandardV2RayBean.alpn
     * - [utlsFingerprint]   ↔ StandardV2RayBean.utlsFingerprint（链接参数 fp）
     * - [allowInsecure]     ↔ StandardV2RayBean.allowInsecure
     * - [realityPubKey]     ↔ StandardV2RayBean.realityPubKey（链接参数 pbk）
     * - [realityShortId]    ↔ StandardV2RayBean.realityShortId（链接参数 sid）
     * - [wsMaxEarlyData]    ↔ StandardV2RayBean.wsMaxEarlyData（链接参数 ed）
     * - [earlyDataHeaderName] ↔ StandardV2RayBean.earlyDataHeaderName（链接参数 eh）
     * - [certificates]      ↔ StandardV2RayBean.certificates（链接参数 cert）
     * - [enableECH]         ↔ StandardV2RayBean.enableECH
     * - [echConfig]         ↔ StandardV2RayBean.echConfig
     * - [enableMux]         ↔ StandardV2RayBean.enableMux
     * - [muxPadding]        ↔ StandardV2RayBean.muxPadding
     * - [muxType]           ↔ StandardV2RayBean.muxType
     * - [muxConcurrency]    ↔ StandardV2RayBean.muxConcurrency
     * - [packetEncoding]    ↔ StandardV2RayBean.packetEncoding（1=packet，2=xudp）
     *
     * VMessBean.alterId 是 VLESS 的判别标记（-1），不是链接数据，
     * 转 Bean 时由映射层固定写入，见 [ParsedProfile.toBean] 说明（KotlinLinkParsers.kt）。
     */
    data class Vless(
        override val name: String? = null,
        override val serverAddress: String? = null,
        override val serverPort: Int? = null,
        val uuid: String? = null,
        val flow: String? = null,
        val type: String? = null,
        val host: String? = null,
        val path: String? = null,
        val security: String? = null,
        val sni: String? = null,
        val alpn: String? = null,
        val utlsFingerprint: String? = null,
        val allowInsecure: Boolean? = null,
        val realityPubKey: String? = null,
        val realityShortId: String? = null,
        val wsMaxEarlyData: Int? = null,
        val earlyDataHeaderName: String? = null,
        val certificates: String? = null,
        val enableECH: Boolean? = null,
        val echConfig: String? = null,
        val enableMux: Boolean? = null,
        val muxPadding: Boolean? = null,
        val muxType: Int? = null,
        val muxConcurrency: Int? = null,
        val packetEncoding: Int? = null,
    ) : ParsedProfile {
        override val scheme: String get() = SCHEME

        companion object {
            const val SCHEME = "vless"
        }
    }
}
