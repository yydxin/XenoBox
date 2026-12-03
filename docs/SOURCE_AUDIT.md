# 原始源码审查

基线为 MatsuriDayo/NekoBoxForAndroid 的 `main` 提交 `5768494d8ae3c74a057bb6d46c0f8dc071b0d821`（1.4.2）。初始工作区为空，直接从上游检出。XenoBox 独立使用新的 Android 应用 ID。

| 范围 | 上游实现 |
| --- | --- |
| 构建 | `settings.gradle.kts` 只声明 `:app`。Gradle 8.10.2、AGP 8.8.1、Kotlin 2.0.21、KSP 2.0.21-1.0.27。AGP 要求 JDK 17+，Java/Kotlin 字节码目标为 1.8。compile/target SDK 35、Build Tools 35.0.1、min SDK 21。存在 OSS、F-Droid、Play、Preview 四个变体，按四种 ABI 分包。 |
| Go 与 JNI | `libcore` 基于 sing-box 和 libneko。`run lib core` 克隆固定提交的两个相邻仓库，安装 MatsuriDayo gomobile/gobind，生成 `app/libs/libcore.aar`。Go 模块声明 1.23.1，原 CI 选 Go 1.25，NDK 脚本优先找 25.0.8775105。gomobile 生成 JNI、Java API 和每种 ABI 的共享库。Kotlin 通过 `Libcore`、`BoxInstance` 和平台回调调用 Go。 |
| 子模块和原生资源 | 该提交无 gitlink 或 `.gitmodules`。`buildScript/nkmr` 为可选外部目录的符号链接。`app/executableSo` 无追踪二进制。部分协议依赖单独安装的原生插件。GeoIP/Geosite 可选资产与 Web 面板由上游单独管理。 |
| 入口与 UI | Manifest 包含 XML MainActivity、配置导入 deep link、独立配置编辑器、二维码、快捷方式、Tile、启动接收器及 FileProvider。XML + ViewBinding + Fragment 管理配置、订阅、规则、网络、诊断和设置。应用与快捷方式原标识为 `moe.nb4a`。 |
| 网络生命周期 | `SagerNet` 按主进程及 `:bg` 初始化 gomobile。Android VPN/本地代理通过 `BaseService` 管理前台通知、启动、重载、停止。AIDL 提供状态、当前配置及速率。VPN 建立时通过 Builder 建立应用允许/排除列表，前台应用切换本身不需要重建 VPN。 |
| 数据 | Room 配置库版本 6，已导出 1–6 的 schema，自动迁移 3→4→5→6。更早版本原来会触发破坏性回退。PublicDatabase v1 存储偏好，TempDatabase v1 存储编辑缓存。Kryo/Gson 编解码配置，原有房间库开启多进程失效通知。上游配置用量在会话结束时写回，缺少跨配置每日统计。 |
| 权限与隐私 | 上游请求全包可见性、VPN、通知、唤醒、相机等权限，允许备份，诊断有原始日志分享。新入口需要限定应用可见范围、明确 IP 请求和移除原始诊断分享。 |
| 署名与许可证 | 上游 `LICENSE` 是 nekohasekai 的 GPL-3.0-or-later 授权声明，`AUTHORS` 指向 SagerNet 贡献者。Go 核心及第三方资源有独立声明。仓库跟踪上游 release.keystore；XenoBox 调试构建应使用 Android SDK 标准调试签名。 |
| 工作流 | `preview.yml` 和 `release.yml` 手动触发，根据源码缓存 AAR，分别构建预览、OSS 与 Play；原发布工作流可创建 Release，依赖原项目签名设置。无现成单元测试或设备测试工作流。 |

## 原版构建基线

1. 在未改动的 checkout 执行 `./gradlew --no-daemon :app:assembleDebug`。Gradle Wrapper 下载 8.10.2 时报告 `java.net.ConnectException: Connection refused`。
2. 使用 Cloud 网络权限下载并核对正确的 Gradle 版本，然后在未改动的 checkout 经 HTTPS 代理重试 `:app:assembleOssDebug`。详见 [测试报告](TEST_REPORT.md)。
3. 纯净检出中缺少 `app/libs/libcore.aar`，不会由 Android assemble 任务自动生成。单独执行原脚本的源码准备入口在 SDK 初始化前报告 `Error: NDK not found.`。用显式 SDK、NDK、Go 路径与固定依赖提交建立后续可复现构建。
