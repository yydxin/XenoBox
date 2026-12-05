# XenoBox

XenoBox 是基于 NekoBox for Android 和 SagerNet 的独立 Android 网络管理工具。V2 使用 Kotlin、原生 Jetpack Compose、Material 3 Expressive 和上游 Go 网络核心。最低支持 Android 6.0（API 23）。[NekoBox for Android 源码](https://github.com/MatsuriDayo/NekoBoxForAndroid)

## 安装与使用

在 GitHub Releases 选择与你设备 ABI 对应的 Debug APK。多数近年发布的安卓手机使用 ARM64。已有安装需要同一个签名证书才能原地更新。GitHub Actions 的临时调试签名可能不同于 Release 附件。遇到签名不一致时，应先导出备份并保存需要保留的数据。[GitHub Releases](https://github.com/yydxin/XenoBox/releases)

1. 在 **配置** 导入或手动添加自己的网络配置，选择要使用的节点。
2. 在 **主页** 点击原版纸飞机启动连接，按 Android 系统提示授权。点击整张 **连接测试** 卡片检查当前连接。
3. 在 **工具** 查看 IP 信息、网络诊断、测速和运行日志。
4. 在 **设置** 管理主题、壁纸、灵动胶囊、应用分流和高级配置。**数据管理** 汇总本地流量历史，并可在 Android 8.0 及以上选择密码加密的本地备份。

IP 检测由用户主动触发。ipify 返回公网 IPv4 和 IPv6，IPWhois 读取检测地址的归属，AbuseIPDB 接收用户可选提供的密钥以查询社区报告。检测页面会说明外部请求。应用未集成广告或分析追踪 SDK。

## 项目文档

- [源码审查](docs/SOURCE_AUDIT.md)
- [开源组件审计](docs/OPEN_SOURCE_AUDIT.md)
- [协议兼容性](docs/PROTOCOL_COMPATIBILITY.md)
- [高斯模糊](docs/BLUR_SYSTEM.md) · [连续动画](docs/ANIMATION_SYSTEM.md) · [自身资源优化](docs/POWER_OPTIMIZATION.md)
- [模块与数据流](docs/ARCHITECTURE.md)
- [界面规格](docs/UI_SPEC.md)
- [原版功能迁移对照](docs/FEATURE_MAPPING.md)
- [本地构建与 GitHub Actions](docs/BUILD.md)
- [0.2.2–0.2.3 VPN 排查、悬浮界面和交付检查](docs/V2_022.md)
- [0.2.1 变更、修复与验收范围](docs/V2_FOLLOWUP.md)
- [HDify 下载模块核查](docs/HDIFY_MAPPING.md)
- [测试报告](docs/TEST_REPORT.md)
- [0.2.0 Android 14 模拟器截图](docs/screenshots/README.md)
- [已知问题](docs/KNOWN_ISSUES.md)
- [配置页面专项修复报告](docs/CONFIG_PAGE_FIX.md)
- [更新记录](CHANGELOG.md)

## 许可证与署名

XenoBox 根据 GPL-3.0-or-later 发布，保留原有作者署名和许可声明。应用标志和两枚纸飞机矢量沿用原版资源。[GPL 全文](LICENSE) · [原项目声明](docs/UPSTREAM_NOTICE.txt) · [作者及贡献者](AUTHORS) · [第三方说明](THIRD_PARTY_NOTICES.md)
