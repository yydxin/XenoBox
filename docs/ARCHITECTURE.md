# 架构

## Kotlin 应用和 Go 核心

应用保留一个 Gradle 模块。Compose 启动入口是 `XenoActivity`。`XenoViewModel` 汇总各 Repository 的 StateFlow，将 I/O 和业务操作交给对应数据层。Compose 在页面可见时订阅状态。原有 VPN 与本地代理仍运行在 `:bg` 进程，通过 AIDL 发布连接状态、配置和速率。服务使用 Android 单调时钟记录连接时间。

`libcore` 使用固定版本的 gomobile 生成 AAR，内含 JNI、Java 绑定及各 ABI 的共享库。Android 提供 VPN 权限、套接字保护、DNS 和 TUN 文件描述符，Go 负责协议、路由与数据转发。AIDL、Repository 与本地核心之间的接口允许后续增加新的原生模块，包括 Rust。高级配置保留原上游 Views/Fragments 和数据库，以覆盖现有协议字段、订阅、路由和插件。

## 本地数据

- 配置库使用上游 Room schema v6。迁移从 1 连续到 6，v1→v2 使用显式 SQL，后续使用 Room 自动迁移。两个独立应用之间可通过导入、导出迁移配置。
- 主题、壁纸、胶囊开关和分类写入本地偏好。Photo Picker 选择的单个图片复制到应用私有目录，最大 32 MB。GIF 在界面可见时播放。Android 12+ 使用 RenderEffect 实时模糊。
- Go 提供标签计数器。Kotlin 为每种标签去重，汇总代理流量，排除独立的 bypass 标签。采用设备当地日期，每约 15 秒和正常停止时写入 SQLite WAL 数据库。清除事务同时记录清除时间，之前采集的待写样本不会再次增加历史。跨午夜的单次采样按结束时的日期归档。
- 应用管理使用 Android Launcher 包可见性，读取应用标签、图标和系统分类。分类和 VPN 应用列表存储在设备本地。VPN 应用规则在重新连接时应用。前台应用切换不触发 VPN 重建。

## 权限与服务

用户点击启动时使用 Android VPN 授权。胶囊需要悬浮窗权限和有明确停止动作的前台服务。胶囊在应用退到后台时显示，关闭开关时移除窗口并停止服务。服务使用 `START_NOT_STICKY`。设备系统保留对强制停止及安全界面的管理。小米超级岛留待确认官方集成方式。

IP 查询并行检测 IPv4 与 IPv6，以优先可用的 IPv4 查询归属及信誉。网络类型来源为 Android 网络能力。信誉项目直接展示 AbuseIPDB 置信度与 30 天报告数。请求限制超时和响应体，按类型显示离线、超时、限流及接口异常。取消检测或离开应用会取消请求。
