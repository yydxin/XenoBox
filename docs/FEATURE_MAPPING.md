# XenoBox V2 功能迁移对照

表中“源码”表示已完成静态核对。实际设备结果以 [测试报告](TEST_REPORT.md) 为准。

| 原版能力 | 原实现位置 | V2 入口 | 复用方式 | 验证 |
| --- | --- | --- | --- | --- |
| 启动、停止、VPN 同意、VPN/代理服务模式 | `MainActivity`、`VpnRequestActivity`、`BaseService` | 主页纸飞机；高级配置 | 保留 Go、AIDL、原服务及 Android 权限 | 源码；真实 VPN 未测 |
| 状态与实时上传下载 | `SagerConnection`、`StatsBar` | 主页；数据管理；灵动胶囊 | AIDL 状态与流速回调 | 源码；实际吞吐未测 |
| 开机启动、快捷开关、系统磁贴 | `BootReceiver`、`QuickToggleShortcut`、`TileService` | 系统入口；高级配置 | 保留系统组件，设置沿用原键 | 未测 |
| 通知切换配置、停止、重置连接 | `ServiceNotification`、`SwitchActivity` | 服务通知与配置页 | Compose 路由选择；运行中复用 reload | 未测 |
| 当前配置连接测试 | `ISagerNetService.urlTest`、`BaseService` | 主页连接测试及网络诊断 | 实际运行核心，失败和超时状态 | 源码；已连接未测 |
| 分组创建、改名、删除、切换 | `GroupFragment`、`GroupSettingsActivity` | 配置页标签；高级配置 → 分组管理 | 同一 Room 数据库和 GroupManager | 源码 |
| 订阅链接、订阅更新、流量配额、定时更新 | `GroupUpdater`、`RawUpdater`、`SubscriptionBean` | 配置页订阅卡；分组管理 | 沿用合并、旧订阅字段和真实请求响应头 | 配额有单元测试；在线更新未测 |
| 清空分组流量、重复项、清空分组 | `GroupFragment`、`GroupManager`、`Protocols.Deduplication` | 配置页两个更多菜单 | 复用去重语义；批量清除前确认 | 源码 |
| TCPing、URL Test、清理测试及失败节点 | `ConfigurationFragment`、`UrlTest` | 配置页更多菜单 | 原 Go URL Test 及底层 socket 探测 | 源码；服务器测试未测 |
| 原始、名称、延迟排序 | `ConfigurationFragment`、`ProxyGroup.order` | 配置页 → 排序 | 原顺序与排序字段 | 源码 |
| 节点选择、搜索、别名和删除 | `ConfigurationFragment`、`ProfileManager` | 配置列表、顶部搜索 | 订阅节点稳定 ID；DataStore 保存别名；Room 收集变化 | 源码 |
| 深链接、剪贴板、文件、扫码 | `MainActivity`、`ConfigurationFragment`、`ScannerActivity` | 系统链接/快捷方式、配置页添加 | 保留原链接解析和二维码解码；Android 相机和文件选择 | 源码；实际相机未测 |
| 手动导入各协议 | `ProfileSettingsActivity` 及各协议 Activity | 配置页 → 手动输入 | 原协议 bean；Compose 表单 | 部分协议专有选择器及插件参数尚未覆盖 |
| 既有节点参数编辑 | `ProfileSettingsActivity` 及各协议 Activity | 高级配置 → 节点参数编辑 | 更新现有 bean，保留未编辑字段、节点 ID 和流量 | 源码；仍缺部分插件专有编辑能力 |
| 订阅分享与标准链接导出 | `GroupFragment` | 订阅卡菜单 | 原通用订阅链接、标准节点链接；文件由系统写入 | 源码 |
| 路由规则 | `RouteFragment`、`RouteSettingsActivity` | 设置 → 高级配置 → 路由规则 | 使用原 `RuleEntity` 和 `ProfileManager` | CRUD、上移/下移和恢复默认已实现；设备交互未测 |
| 路由规则资产 | `AssetsActivity` | 设置 → 高级配置 → 路由规则 → 规则资产 | 原下载服务、路径与四组上游来源 | 源码；下载和导入未测 |
| 应用允许、排除和本地分类 | `AppManagerActivity`、V1 `ApplicationRepository` | 主页、工具、设置 → 智能应用管理 | 使用现有应用分流键、同一 VPN 列表及 V1 分类 | 源码；真机应用可见范围未测 |
| DNS、入站、路由及其他全局设置 | `global_preferences.xml`、`SettingsPreferenceFragment` | 设置 → 高级配置 | 沿用原配置键和资源选项 | 源码；部分配置需重连，见已知问题 |
| 本地备份 | `BackupFragment` | 设置 → 数据管理 → 本地备份 | 提取原版本 1 JSON 格式及类型化 Parcel | 源码；兼容恢复未进行真机测试 |
| NAT 检测 | `StunActivity`、`Libcore.stunTest` | 工具 → 网络诊断 | 原 Go STUN；需明确服务器和用户操作 | 未测 |
| Web 控制面板 | `WebviewFragment`、Clash API | 设置 → 数据管理 → 活动连接 | Compose 调用本机 API 列表，支持断开单项或全部 | 未测；完整 yacd 功能尚未迁移 |
| 诊断与日志 | `LogcatFragment`、V1 诊断页、Go 核心日志 | 工具 → 运行日志、设置 → 日志与诊断、主页失败入口 | 展示本地运行事件、脱敏的启动阶段和调用栈、上游日志的安全摘要 | 本版设备未测 |
| IP、壁纸、胶囊、每日及历史流量 | V1 各数据仓储及 `CapsuleService` | 工具、主页、设置各入口 | 沿用 V1 持久化和运行时实现 | IP 错误路径有单元测试；真机流程未测 |
| 关于、贡献者、许可证 | 上游 `AUTHORS`、`LICENSE`、V1 关于页 | 设置 → 关于 | 保留原图标和署名；显示实际版本 | 源码 |

迁移余项和设备验收范围见 [已知问题](KNOWN_ISSUES.md)。

## 高级配置的原始设置键

这些项目继续使用 `global_preferences.xml` 的键及选项。用户现有的配置值由原 Room 偏好库读取。

| 选项 | 原设置键 | V2 路径及实现 | 状态 |
| --- | --- | --- | --- |
| 开机连接、服务模式、TUN 实现、MTU | `isAutoConnect`、`serviceMode`、`tunImplementation`、`mtu` | 高级配置 → 通用；由原启动接收器和核心读取 | 未测 |
| 通知速率、配置流量、直连速率、通知分组 | `speedInterval`、`profileTrafficStatistics`、`showDirectSpeed`、`showGroupInNotification` | 高级配置 → 通用；沿用原计量和通知偏好 | 未测 |
| 附加连接信息、计费网络、唤醒锁 | `alwaysShowAddress`、`meteredNetwork`、`acquireWakeLock` | 高级配置 → 通用；连接或通知读取已有配置 | 未测 |
| 日志级别、全局 JSON | `logLevel`、`globalCustomConfig` | 高级配置 → 通用；保存日志级别与核心 JSON 选项 | 未测；原长按编辑日志缓冲大小尚未迁移 |
| 分应用路由 | `proxyApps`、`bypass`、`individual` | 智能应用管理；VPN 构建应用列表 | 未测 |
| 绕过局域网、流量嗅探、解析目标及 IPv6 | `bypassLan`、`bypassLanInCore`、`trafficSniffing`、`resolveDestination`、`ipv6Mode` | 高级配置 → 路由；复用核心路由设置 | 未测 |
| 规则提供方 | `rulesProvider` | 高级配置 → 路由；规则资产页按实际来源更新 | 未测 |
| 远程、直连 DNS 与地址策略 | `remoteDns`、`directDns`、`domain_strategy_for_remote`、`domain_strategy_for_direct`、`domain_strategy_for_server` | 高级配置 → DNS | 未测 |
| DNS 路由、FakeDNS | `enableDnsRouting`、`enableFakeDns` | 高级配置 → DNS | 未测 |
| 混合端口、系统代理、局域网访问 | `mixedPort`、`appendHttpProxy`、`allowAccess` | 高级配置 → 入站 | 未测 |
| 测试地址、Clash API | `connectionTestURL`、`enableClashAPI` | 高级配置 → 其他；连接测试与本机活动连接 | 未测 |
| 网络变化及唤醒时重置连接 | `networkChangeResetConnections`、`wakeResetConnections` | 高级配置 → 其他；沿用上游系统事件处理 | 未测 |
| TLS 和证书验证选项 | `globalAllowInsecure`、`allowInsecureOnRequest`、`appTLSVersion` | 高级配置 → 其他 | 未测 |
| 原主题及导航样式 | `appTheme`、`nightTheme`、`showBottomBar` | 外观与主题读取 V1/V2 偏好。新版导航有文字、纯图标两种模式 | 历史版本验证了主题切换。本版设备未测 |

手动输入和节点参数编辑覆盖 SOCKS、HTTP、Shadowsocks、VMess、VLESS、Trojan、Trojan-Go、Mieru、Naïve、Hysteria、TUIC、SSH、WireGuard、ShadowTLS、AnyTLS、自定义配置及链式代理。各协议专有选项界面的对等性和服务器连通性仍需验收。

0.2.1 更新了工具和导航实现。对应改动、未验证项与独立下载模块记录于 [后续变更与验收](V2_FOLLOWUP.md) 及 [HDify 下载模块核查](HDIFY_MAPPING.md)。
