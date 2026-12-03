# XenoBox

XenoBox 是基于 NekoBox for Android 和 SagerNet 的独立 Android 网络管理工具。0.1.0 使用 Kotlin、Jetpack Compose、Material 3 Expressive 和上游 Go 网络核心，支持 Android 6.0（API 23）及以上。[上游源码](https://github.com/MatsuriDayo/NekoBoxForAndroid)

## 安装与使用

GitHub Actions 的 **XenoBox Android** 工作流成功后提供 **XenoBox-Debug-APK**。ARM64 适用于大多数近年的安卓手机。工作流生成标准 Android 调试签名的包，来自不同构建环境的调试签名可能不同。

初次启动后，在 **配置** 中导入自己的网络配置，或进入 **高级配置** 编辑配置、订阅与路由。选择配置后，在 **主页** 启动连接并确认系统 VPN 授权。**统计** 展示 sing-box 核心计量的流量与历史。**设置** 提供主题、壁纸、应用分类、VPN 应用路由及桌面胶囊。

**IP 质量检测** 只在点击检测时运行。ipify 识别 IPv4 和 IPv6，IPWhois 查询归属，AbuseIPDB 提供可选的社区滥用报告。各服务会收到对应的网络地址或必要凭据。AbuseIPDB 密钥每次单独输入。应用使用本地诊断，未集成广告或分析追踪 SDK。

## 开发与验证

- [构建与 CI](docs/BUILD.md)
- [上游源码审查](docs/SOURCE_AUDIT.md)
- [模块和数据流](docs/ARCHITECTURE.md)
- [测试报告](docs/TEST_REPORT.md)
- [已知问题](docs/KNOWN_ISSUES.md)
- [更新记录](CHANGELOG.md)

## 许可证与署名

XenoBox 根据 GPL-3.0-or-later 发布，保留原有作者署名和许可声明。[GPL 全文](LICENSE) · [原项目声明](docs/UPSTREAM_NOTICE.txt) · [作者及贡献者](AUTHORS) · [第三方说明](THIRD_PARTY_NOTICES.md)
