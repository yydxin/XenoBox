# 品质升级分支测试报告

## 环境与执行记录

- Linux x86_64 Cloud，Temurin JDK 21、Go 1.25.5、Android SDK 36、Build Tools 35.0.0、NDK 28.2.13676358、Gradle 8.13、AGP 8.12.3。Android 构建限制为 ARM64。
- `./run lib core` 生成了包含 arm64-v8a 的 libcore AAR。用 `javap` 确认 JNI 暴露配置校验入口。
- Android 源码验证点为 `937ae15f9d6b699f12a3dff98b8aa884e777752e`。ARM64 的 `:app:testOssDebugUnitTest`、`:app:assembleOssDebug` 和 `:app:assembleOssDebugAndroidTest` 均通过。JVM 共 46 项，失败、错误及跳过均为 0。设备测试 APK 已编译。
- `aapt` 核对包名为 `io.xenobox.android`、版本 0.2.6/8，ARM64，min SDK 23，target SDK 35。APK 中保留核心普通 Wi-Fi 状态权限，移除面板添加的粗略和精确定位权限。`apksigner` 验证了本机构建的 Debug 签名 v1/v2。
- `:app:lintOssDebug` 复查退出码 1，报告 114 个错误和 5 个提示。项目将警告按错误处理。首项是历史 `AssetsActivity.kt` 的 `MissingSuperCall`，其他高频项包括版本更新与 KTX 提示。Android 10 热状态常量的两项 `InlinedApi` 已通过版本守卫消除。按相对开发基线的新增或修改行定位，剩余报告只有 Haze 的版本升级提示落在变更行。1.6.10 为实际构建验证过的固定版本。
- Go 宿主测试通过，覆盖现有注册表接受合法出站、拒绝无效 JSON 和拒绝未注册出站类型。
- Cloud 手动端点检查获得 ipify IPv4 JSON、IPWhois 公开测试地址归属、Cloudflare 4,096 字节下载和上传 HTTP 200。此检查不等同应用端测速精度、原生 IPv6、Android VPN、STUN 或媒体下载测试。
- 设备无 `/dev/kvm`，没有可用 Android 真机。共享转场、预测性返回、分屏/横屏、系统模糊、动态壁纸、媒体库写入、加密恢复、协议连通性和实际功耗尚未做设备验证。
- 使用 Rust 1.100.1 运行 `cargo test --manifest-path rust/xenocore/Cargo.toml`，两项共享夹具测试通过。

历史报告保留在下方。其 Android 14 桌面截图及测试结果对应以前版本。

# XenoBox 0.2.0 测试报告

以下为 0.2.0 的历史验收。近期的编译、APK 检查及设备验收范围见 [0.2.2–0.2.3 交付检查](V2_022.md)。

0.2.1 的构建验收与未验证项见 [后续变更与验收](V2_FOLLOWUP.md)。

## 构建基线

| 测试 | 状态 | 说明 |
| --- | --- | --- |
| NekoBox 原版 `5768494` | 受环境限制 | 原 Gradle Wrapper 下载 8.10.2 时报告连接拒绝。配置代理、完整 JDK 和原 Go 构建 AAR 后重新运行，进入 buildSrc 和 classpath 处理。工作区磁盘耗尽，Gradle 8.10.2 无法创建 transforms 目录。 |
| 当前 XenoBox V1 `7538ef8` | 已通过 | 同一环境完成 ARM64 Debug 构建、JVM 用例及设备测试包编译。CI 也完成了多 ABI 构建。 |
| V2 第一轮 Android 编译 | 已通过 | 首次编译发现 Go 的 STUN API 返回 `StunResult`，已改为读取成功状态和实际内容，随后 Kotlin、Java、AIDL 和 Room 生成代码编译成功。 |
| V2 验收版 `6c0ce8a` | 已通过 | 本地 ARM64 应用及设备测试 APK 构建成功，8 项 JVM 测试全部通过。APK 包名 `io.xenobox.android`、versionCode 2、最低 API 23、目标 API 35。Android v1/v2 签名及 16 KiB ZIP 对齐通过，签名证书与 V1 Release ARM64 APK 相同。 |
| Go 核心 | 已通过 | ARM64 AAR 由 Go 1.25.5、NDK 28.2.13676358 实际生成。Android 层复用 Go 核心与其绑定。 |

## 验收项

| 验收项 | 状态 | 说明 |
| --- | --- | --- |
| JVM IP 测试 | 已通过 | 5 项，覆盖双栈数据、信誉查询可选、离线、限流、超时及错误响应。HTTP 测试服务直接返回约定响应。 |
| JVM 订阅配额 | 已通过 | 3 项，覆盖真实响应头字段、缺失数据与整型溢出。 |
| 启动、四页与返回 | 已通过 | Android 14（API 34）x86_64 模拟器实际启动并通过四页导航和详情返回用例。 |
| 深浅色切换及标题 | 已通过 | 模拟器从浅色切换至深色并返回主页。完整主题对比见截图。 |
| 纸飞机状态 | 已通过（注入状态） | 模拟器用例验证按钮等待服务状态回调、启动与停止动画状态、失败后重试。真实 VPN/AIDL 全流程未测。两枚矢量与上游逐字节一致。 |
| 整张连接测试卡 | 已通过（断开状态） | 模拟器点击整张卡片，应用显示「请先连接」。真实延迟与实际网络异常未测。 |
| 分组、订阅及节点重命名、切换 | 已通过（本地持久化） | 模拟器验证同一 Room 分组新增、选择与重命名，DataStore 别名保留原节点名称及稳定 ID，并执行分组清空。实际订阅服务器更新未测。 |
| 菜单、搜索、导入导出、确认操作 | 已通过（入口） | 模拟器打开添加、更多菜单及排序入口。搜索、文档选择器、相机和各协议导入导出未全面测试。 |
| 壁纸参数保存、动态壁纸暂停 | 已通过（偏好） | 模拟器验证外观/壁纸与胶囊偏好在新建仓储实例后恢复。系统照片选择与 GIF 后台渲染未测。 |
| 胶囊开关与权限、后台服务生命周期 | 未测试 | 权限拒绝、跨进程恢复和厂商后台限制需真实设备。 |
| 原版设置、路由、资产及备份 | 未测试 | 功能迁移及当前范围见迁移表。 |
| 数据库 v1→v6 与 V1 原地升级 | 已通过（Room 迁移） | 模拟器验证原 Room v1→v6 保留记录。V2 未更改 schema。V1/V2 安装器升级路径未在手机实测。 |
| 无旧界面跳转 | 源码已检查 | 主 Compose 入口、深链接、扫描快捷方式及通知切换都接入 XenoActivity。系统权限和选择器由系统显示。 |
| 底部导航不遮挡 | 已通过（模拟器主页） | 在深色主页滚动至「今日流量」，界面断言通过并保留截图。高字体比例、三键导航和其他设备尺寸尚未分别验证。 |
| 隐私 | 源码已检查 | Compose 运行日志仅保留通用状态和时间，检查了订阅更新输出。未做整个 Go 核心及各协议的日志泄露动态测试。 |

本地构建使用 Gradle 8.13、JDK 21、Android SDK 36。GitHub Actions 首轮 V2 多 ABI 构建及 4 项设备测试成功；加入分组与节点持久化后，第二轮通过 5 项设备测试。验收版完成多 ABI 构建及 5 项设备测试，并在独立导航场景采集 6 张截图。Android Lint 首轮为 119 项错误，验收版为 108 项错误及 5 项提示。工程将警告视为错误。已修复通知权限、广播接收器标志及协程成员冲突等问题。剩余事项包含旧界面、依赖版本建议、KTX 迁移提示、备份配置和原版图标规则。

模拟器环境为 Android 14（API 34）x86_64，1080 × 1920 像素，440 dpi。真实 VPN 服务、系统照片选择和 OEM 悬浮窗的设备结果以对应测试项为准。

- [V1 CI](https://github.com/yydxin/XenoBox/actions/runs/47130207667)
- [V2 首轮设备测试报告](https://github.com/yydxin/XenoBox/actions/runs/47146882347/artifacts/15746573734)
- [V2 第二轮设备测试报告](https://github.com/yydxin/XenoBox/actions/runs/47148700760/artifacts/15747653773)
- [V2 验收版设备报告与原始截图](https://github.com/yydxin/XenoBox/actions/runs/47151809896/artifacts/15750521225)
- [V2 验收版 Lint 报告](https://github.com/yydxin/XenoBox/actions/runs/47151809896/artifacts/15749911776)
- [截图索引](screenshots/README.md)
- [V2 CI](https://github.com/yydxin/XenoBox/actions/workflows/android.yml)
