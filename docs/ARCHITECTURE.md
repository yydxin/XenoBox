# XenoBox V2 架构

## Android 层与 Go 核心

应用保留单个 Gradle 模块。XenoActivity 处理 Android 权限、文件/照片选择、系统链接及服务入口。Navigation Compose 管理四个顶层页面和详情栈。视图消费生命周期感知的 StateFlow。主视图模型执行配置、连接测试、外观、应用分类与统计操作；Repository 负责 Room、DataStore、Android 系统服务和网络访问。

```mermaid
flowchart TD
    Activity[XenoActivity] --> Compose[Compose 和 Navigation]
    Compose --> VM[XenoViewModel]
    VM --> Repositories[配置、网络、外观及其他 Repository]
    Repositories --> Databases[Room / DataStore / 本地文件]
    Repositories --> Binder[AIDL 接口]
    Binder --> Service[后台 VPN 或本地代理]
    Service --> JNI[gomobile JNI]
    JNI --> Go[sing-box 和 libneko]
```

`libcore` 使用固定版本的 gomobile 生成 AAR，内含 JNI、Java 绑定及各 ABI 的共享库。Android 负责 VPN 权限、套接字保护、DNS、通知和 TUN 文件描述符，Go 负责协议、路由与数据转发。AIDL 和 Repository 之间仍保留了可以扩展其他原生模块的边界。

## 数据兼容

- 配置、分组和路由继续使用 XenoBox V1 的 Room v6。DAO 新增观察和批量修改方法，实体 schema 及文件名保持兼容。原有 v1→v6 迁移仍在。应用包名沿用 `io.xenobox.android`。
- 订阅匹配优先复用上游稳定节点 ID。自定义名称在独立的 V2 Preferences DataStore 中保存。订阅端改名时，上游可能分配新 ID。配额来自 `Subscription-Userinfo`。
- 高级配置继续读写上游 PublicDatabase 的原始键。原格式 JSON 备份支持选择配置/分组、路由和网络设置，可从两个独立应用间导入导出。
- Photo Picker 选择的图片复制到应用私有目录，最大 32 MB。V1 的外观、壁纸、胶囊和应用分类偏好保持可读。GIF 根据 Activity 生命周期启动或停止，API 31+ 使用 RenderEffect 模糊。
- Go 提供标签计数器。Kotlin 统计代理标签流量，排除单列的直连计数，按设备当地日期持久化。样本按结束时间归日；清除令旧待写样本失效。
- 应用管理读取系统允许发现的 Launcher 应用。用户分类和 VPN 应用路由保持在本机。路由写入原有 Android VPN 配置，应用切换不会触发重建。

## 网络请求与隐私

VPN 与本地代理在 `:bg` 进程运行。连接状态和速率通过 AIDL 读取，运行时长使用单调时钟。胶囊为用户可选的独立前台服务，基于悬浮窗授权，仅在应用离开前台时展示。权限拒绝、关闭开关及用户停止时需要清理窗口和订阅。

IP 查询并行检测 IPv4 与 IPv6，以优先可用的 IPv4 查询归属及信誉。检测是用户触发的单次请求。可选密钥仅驻留当前输入和请求。界面运行日志仅保留时间和通用状态事件。与第三方的请求范围见应用中对应页面。
