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

## 第二版重构审计

基线为现有 XenoBox 主分支 `7538ef8` 和原版 NekoBox `5768494`。V1 ARM64 应用 APK、JUnit 任务和设备测试 APK 构建均成功，编译使用 Gradle 8.13、AGP 8.12.3、Kotlin 2.2.21、JDK 21、compile SDK 36、target SDK 35、min SDK 23、NDK 28.2.13676358 和 Go 1.25.5。原版尝试在独立的原版工作树中使用 Gradle 8.10.2 和同一套兼容的、此前按原 Go 源码构建的 AAR。具体结果见测试报告。

| 范围 | 源码发现及现有问题 |
| --- | --- |
| 启动与主题 | V1 `XenoActivity` 启动 `XenoApp`。透明 Scaffold 外的背景使用 Box，上层没有显式向无容器文字提供 `LocalContentColor`。部分标题因此可继承默认黑色。 |
| 界面入口 | V1 配置页将高级配置回调指向 NekoBox 的 `MainActivity`。Manifest 深链接、系统快捷方式及通知还有各自的旧 Activity 路径。 |
| 主题与尺寸 | V1 使用绿色回退色、普通圆角、不同的各页面边距与独立统计页。V2 原型为蓝色回退、四个项目（主页、配置、工具、设置）、16dp 横向间距、浮动导航与同套连续轮廓。 |
| Insets 与导航 | V1 配置页使用普通滚动列汇集所有节点，切页统一重置位置。导航和内容共用 Scaffold inset，但页分支分散滚动布局与边距。 |
| VPN 和连接测试 | `SagerConnection` 监听 `:bg` 的 BaseService AIDL。已运行连接的探测由 `ISagerNetService.urlTest` 调用核心。原版分组 URL Test 使用 `bg/proto/UrlTest`；TCPing 在 `ConfigurationFragment.pingTest` 绑定底层网络 socket。 |
| 配置和分组 | `ProxyEntity`、`ProxyGroup`、`SubscriptionBean` 与 `RuleEntity` 由 Room 和 Kryo 保存。V1 `ProfileRepository` 把全部分组扁平化，缺少编辑、分组订阅和导出。既有数据库文件名与版本继续沿用。 |
| 订阅统计与更新 | `GroupUpdater` 和 `RawUpdater` 执行下载合并，订阅匹配使用服务端名称、序列化 bean 和协议。配额字段来自 `Subscription-Userinfo`。原版没有统一重置周期字段。不得通过节点名称猜测配额或批量删除节点。 |
| 导出和排序 | 分享订阅使用 `ProxyGroup.toUniversalLink`，导出节点使用标准节点链接列表。排序为原始、名称、延迟；不可用配置取自已测且失败的状态。 |
| 原版设置 | `global_preferences.xml` 提供设置键、文案和可用值，`SettingsPreferenceFragment` 负责配置的重载及权限等副作用。规则、资产和选应用另有 Activity。 |
| 品牌资源 | 原版仓库包含 `mipmap/ic_launcher` 及纸飞机 `ic_service_idle`、`ic_service_busy`。已核对原版提交和项目 GPL 授权声明，未找到图标路径专属许可文件。V2 沿用原图和版权署名。独立的 `libneko` 许可情况见第三方说明。 |
| 工具与个性化 | V1 的 IP 仓储、系统照片选择、Coil 壁纸、系统悬浮胶囊、流量历史和应用分类已有真实数据或持久化。新页面应复用这些服务。 |

V2 新的文件导入、系统链接和扫描快捷方式接入 XenoActivity。通知的切换动作打开 Compose 配置列表。历史 Android Views 仍留在源码，便于核对原行为和未迁移选项。
