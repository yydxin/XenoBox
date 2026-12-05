# 网络协议兼容性

核心以 `libcore/box_include.go`、`libcore/build.sh` 和 Android 的 `fmt/ConfigBuilder.kt` 为准。注册和可生成配置属于源码核对。以下协议尚需实际连接验证。

| 类型 | 现有注册及 Android 路径 | 集成判断 |
| --- | --- | --- |
| VPN / TUN | Android VpnService 通过 gomobile 把 TUN 交给 Go。 | 保持现有服务、授权和网络切换机制。 |
| WireGuard | Go 编译启用 `with_wireguard`，注册出站和 endpoint。Android 已有 WireGuard Bean 和配置转换。 | 使用现有核心。以配置导入、密钥和局域网/公网真机握手确定兼容范围。 |
| OpenVPN | Go 注册表和 UI 未找到实现。 | 暂不加入第二个原生核心和相关 APK 体积、升级维护成本。 |
| IKEv2/IPsec | 未发现当前应用的配置、绑定或通道。 | 后续独立考虑 Android API 30 起的 Ikev2VpnProfile，需评估系统管理通道与现有 VpnService 的互斥和证书生命周期。 |
| DoH / DoT | Go 解析器注册 HTTPS、TLS 两种 DNS 传输。Android `ConfigBuilder` 构造 DNS 参数。 | 属于加密 DNS。后续针对用户 DNS 设置、证书和 bootstrap 验证。 |
| 其他 | 注册 SOCKS、HTTP、Shadowsocks、VMess、VLESS、Trojan、Tor、SSH、ShadowTLS、AnyTLS、Hysteria、Hysteria2、TUIC 等。 | UI 导入、协议选项及外置插件可用性与 Go 注册表分开验证。 |

参考应用的已核对快照为 [WG Tunnel，MIT](https://github.com/wgtunnel/wgtunnel/tree/67a5098d0a20da7ede9082d7aa406e667e2b414e)、[IVPN Android，GPL-3.0](https://github.com/ivpn/android-app/tree/adb07c7198e4c04737582d9972a01265f7353be8)、[RethinkDNS，Apache-2.0](https://github.com/celzero/rethink-app/tree/ad53bebe6ebbc87a06afb141f91d356ab750bcb5) 及 [Hiddify](https://github.com/hiddify/hiddify-app/tree/7f962b18af622fed2eb9f6e4b997e72b9252721f)。GitHub 对 Hiddify 的许可标签返回 NOASSERTION，未从该项目迁移源码。实际 CPU、内存、APK 和电池影响仍需同负载测量。
