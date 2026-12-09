package io.xenobox.android.ui.form

import io.xenobox.android.data.ManualProtocol

/**
 * Schemas for the four main protocols. Field keys are bean field names and
 * the field sets mirror the legacy preference screens:
 *
 *  - Shadowsocks: `res/xml/shadowsocks_preferences.xml` +
 *    `ShadowsocksSettingsActivity` (the bean's single `plugin` string is
 *    edited as the pluginName / pluginConfig pair, like the legacy screen).
 *  - VMess / VLESS / Trojan: `res/xml/standard_v2ray_preferences.xml` +
 *    `StandardV2RaySettingsActivity`, including its visibility rules
 *    (host/path/ws section per transport, TLS sections per security) and its
 *    per-protocol differences (alterId VMess only, encryption is the
 *    encryption menu for VMess and the flow menu for VLESS, packetEncoding
 *    VMess/VLESS only, Trojan's credential is the bean's `password` field).
 *
 * Option values are copied from the string arrays the legacy screens use
 * (`ss_enc_method_value`, `networks_value`, `vmess_encryption_value`,
 * `xtls_flow_value`, `transport_layer_encryption_value`,
 * `utls_fingerprint_entry`, `box_shadowsocks_plugins`, and
 * `packet_encoding_entry` / `mux_type` over `int_array_3`).
 */
object FormSchemas {

    fun forProtocol(protocol: ManualProtocol): FormSchema? = when (protocol) {
        ManualProtocol.Shadowsocks -> Shadowsocks
        ManualProtocol.VMess -> VMess
        ManualProtocol.VLess -> VLess
        ManualProtocol.Trojan -> Trojan
        else -> null
    }

    // ------------------------------------------------------------------
    // Shadowsocks
    // ------------------------------------------------------------------

    val Shadowsocks: FormSchema = FormSchema(
        protocol = ManualProtocol.Shadowsocks,
        title = "Shadowsocks",
        sections = listOf(
            FormSection(null, listOf(
                FormField("name", "名称", FormFieldType.Text),
            )),
            FormSection("服务器", listOf(
                FormField("serverAddress", "服务器地址", FormFieldType.Text, required = true),
                FormField("serverPort", "端口", FormFieldType.Number, required = true, intRange = 1..65535),
                FormField(
                    "method", "加密方法", FormFieldType.Menu,
                    defaultValue = "aes-256-gcm",
                    options = listOf(
                        "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm",
                        "2022-blake3-chacha20-poly1305", "none",
                        "aes-128-gcm", "aes-192-gcm", "aes-256-gcm",
                        "chacha20-ietf-poly1305", "xchacha20-ietf-poly1305",
                        "aes-128-ctr", "aes-192-ctr", "aes-256-ctr",
                        "aes-128-cfb", "aes-192-cfb", "aes-256-cfb",
                        "rc4-md5", "chacha20-ietf", "xchacha20",
                    ).map { FormOption(it) },
                ),
                FormField("password", "密码", FormFieldType.Password),
            )),
            FormSection("插件", listOf(
                FormField(
                    "pluginName", "插件", FormFieldType.Menu,
                    options = listOf(
                        FormOption("", "无"),
                        FormOption("obfs-local"),
                        FormOption("v2ray-plugin"),
                    ),
                ),
                FormField("pluginConfig", "插件配置", FormFieldType.Text),
            )),
            FormSection("sing-box", listOf(
                FormField("sUoT", "UDP over TCP", FormFieldType.Switch, defaultValue = "false"),
            )),
            overrideSection(),
        ),
        readTransform = { values ->
            val plugin = values["plugin"].orEmpty()
            values["pluginName"] = plugin.substringBefore(";")
            // The legacy screen used substringAfter(";"), which returns the
            // whole string when the plugin has no config part; "" is the
            // correct config for a bare plugin name.
            values["pluginConfig"] = plugin.substringAfter(";", "")
        },
        writeTransform = { values ->
            val pluginName = values.remove("pluginName").orEmpty()
            val pluginConfig = values.remove("pluginConfig").orEmpty()
            values["plugin"] = if (pluginName.isBlank()) "" else "$pluginName;$pluginConfig"
        },
    )

    // ------------------------------------------------------------------
    // VMess / VLESS / Trojan (StandardV2RayBean family)
    // ------------------------------------------------------------------

    val VMess: FormSchema = standardV2Ray(
        protocol = ManualProtocol.VMess,
        title = "VMess",
        credential = FormField("uuid", "用户 ID (UUID)", FormFieldType.Password),
        extraServerFields = listOf(
            FormField("alterId", "Alter ID", FormFieldType.Number, defaultValue = "0", intRange = 0..65535),
            FormField(
                "encryption", "加密方式", FormFieldType.Menu,
                defaultValue = "auto",
                options = listOf("chacha20-poly1305", "aes-128-gcm", "auto", "none", "zero")
                    .map { FormOption(it) },
            ),
            packetEncodingField(),
        ),
    )

    val VLess: FormSchema = standardV2Ray(
        protocol = ManualProtocol.VLess,
        title = "VLESS",
        credential = FormField("uuid", "用户 ID (UUID)", FormFieldType.Password),
        extraServerFields = listOf(
            FormField(
                "encryption", "Flow", FormFieldType.Menu,
                options = listOf(FormOption("", "无"), FormOption("xtls-rprx-vision")),
            ),
            packetEncodingField(),
        ),
    )

    val Trojan: FormSchema = standardV2Ray(
        protocol = ManualProtocol.Trojan,
        title = "Trojan",
        // The legacy screen binds its single credential preference to the
        // TrojanBean.password field (the inherited uuid field stays unused).
        credential = FormField("password", "密码", FormFieldType.Password),
        extraServerFields = emptyList(),
    )

    private fun packetEncodingField() = FormField(
        "packetEncoding", "数据包编码", FormFieldType.Menu,
        defaultValue = "0",
        options = listOf(FormOption("0", "none"), FormOption("1", "packet"), FormOption("2", "xudp")),
    )

    private fun overrideSection() = FormSection("覆写", listOf(
        FormField("customOutboundJson", "自定义出站覆写", FormFieldType.Multiline),
        FormField("customConfigJson", "自定义配置覆写", FormFieldType.Multiline),
    ))

    private fun standardV2Ray(
        protocol: ManualProtocol,
        title: String,
        credential: FormField,
        extraServerFields: List<FormField>,
    ): FormSchema {
        val tlsOn: (Map<String, String>) -> Boolean = { "tls" in it["security"].orEmpty() }
        return FormSchema(
            protocol = protocol,
            title = title,
            sections = listOf(
                FormSection(null, listOf(
                    FormField("name", "名称", FormFieldType.Text),
                )),
                FormSection("服务器", listOf(
                    FormField("serverAddress", "服务器地址", FormFieldType.Text, required = true),
                    FormField("serverPort", "端口", FormFieldType.Number, required = true, intRange = 1..65535),
                    credential,
                ) + extraServerFields + listOf(
                    FormField(
                        "type", "传输协议", FormFieldType.Menu,
                        defaultValue = "tcp",
                        options = listOf("tcp", "ws", "http", "quic", "grpc", "httpupgrade")
                            .map { FormOption(it) },
                    ),
                    FormField(
                        "host", "HTTP 主机", FormFieldType.Text,
                        dynamicLabel = { values ->
                            when (values["type"]) {
                                "ws" -> "WebSocket 主机"
                                "httpupgrade" -> "HTTPUpgrade 主机"
                                else -> "HTTP 主机"
                            }
                        },
                        visibleWhen = { it["type"] in HOST_TYPES },
                    ),
                    FormField(
                        "path", "HTTP 路径", FormFieldType.Text,
                        dynamicLabel = { values ->
                            when (values["type"]) {
                                "ws" -> "WebSocket 路径"
                                "grpc" -> "gRPC 服务名"
                                "httpupgrade" -> "HTTPUpgrade 路径"
                                else -> "HTTP 路径"
                            }
                        },
                        visibleWhen = { it["type"] in PATH_TYPES },
                    ),
                    FormField(
                        "security", "传输层加密", FormFieldType.Menu,
                        defaultValue = if (protocol == ManualProtocol.Trojan) "tls" else "none",
                        options = listOf(FormOption("none"), FormOption("tls")),
                    ),
                )),
                FormSection("WebSocket", listOf(
                    FormField("wsMaxEarlyData", "最大早期数据", FormFieldType.Number, defaultValue = "0"),
                    FormField("earlyDataHeaderName", "早期数据头名称", FormFieldType.Text),
                ), visibleWhen = { it["type"] == "ws" }),
                FormSection("安全设置", listOf(
                    FormField("sni", "SNI", FormFieldType.Text),
                    FormField("alpn", "ALPN", FormFieldType.Text),
                    FormField("certificates", "证书", FormFieldType.Multiline),
                    FormField("allowInsecure", "放宽 TLS 校验", FormFieldType.Switch, defaultValue = "false"),
                    FormField("tlsFragment", "TLS 分片", FormFieldType.Switch, defaultValue = "false"),
                    FormField("tlsRecordFragment", "TLS 记录分片", FormFieldType.Switch, defaultValue = "false"),
                    FormField("certPublicKeySha256", "证书公钥 SHA256 锁定", FormFieldType.Text),
                ), visibleWhen = tlsOn),
                FormSection("TLS 伪装", listOf(
                    FormField(
                        "utlsFingerprint", "uTLS 指纹", FormFieldType.Menu,
                        options = listOf(
                            FormOption("", "无"), FormOption("chrome"), FormOption("firefox"),
                            FormOption("edge"), FormOption("safari"), FormOption("360"),
                            FormOption("qq"), FormOption("ios"), FormOption("android"),
                            FormOption("random"), FormOption("randomized"),
                        ),
                    ),
                    FormField("realityPubKey", "Reality 公钥", FormFieldType.Text),
                    FormField("realityShortId", "Reality Short ID", FormFieldType.Text),
                ), visibleWhen = tlsOn),
                FormSection("多路复用", listOf(
                    FormField("enableMux", "启用多路复用", FormFieldType.Switch, defaultValue = "false"),
                    FormField(
                        "muxType", "Mux 协议", FormFieldType.Menu,
                        defaultValue = "0",
                        options = listOf(
                            FormOption("0", "h2mux"), FormOption("1", "smux"), FormOption("2", "yamux"),
                        ),
                    ),
                    FormField("muxConcurrency", "Mux 并发连接数", FormFieldType.Number, defaultValue = "1"),
                    FormField("muxPadding", "填充 (Padding)", FormFieldType.Switch, defaultValue = "false"),
                )),
                FormSection("ECH", listOf(
                    FormField("enableECH", "启用 ECH", FormFieldType.Switch, defaultValue = "false"),
                    FormField("echConfig", "ECH 配置", FormFieldType.Text),
                    FormField("echQueryServerName", "ECH 查询域名", FormFieldType.Text),
                ), visibleWhen = tlsOn),
                overrideSection(),
            ),
        )
    }

    private val HOST_TYPES = setOf("http", "ws", "httpupgrade")
    private val PATH_TYPES = setOf("http", "ws", "grpc", "httpupgrade")
}
