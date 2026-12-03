# 测试报告

## 构建基线与修复

| 阶段 | 实际结果 |
| --- | --- |
| 原版 Gradle Wrapper | 下载 Gradle 8.10.2 时连接被拒绝。 |
| 原版构建经 Cloud 代理重试 | Gradle 能进入 buildSrc 配置。Cloud 预装的 Java 21 缺少 Java 编译器。改用完整 JDK 的第一次重试发现缺少 Cloud 信任根证书，之后给构建 JDK 配置了系统 CA。 |
| 原版 Go 入口 | 纯净环境先缺少 NDK；随后上游 gomobile init 安装滚动的 x/mobile 时返回 503。XenoBox 由固定提交直接构建 gomobile 和 gobind。 |
| XenoBox Go 核心 | 四 ABI 并行编译耗尽 Cloud 磁盘。使用 NDK 28.2.13676358 和 Go 1.25.5 成功构建 ARM64 AAR。 |
| XenoBox 首次 Android 编译 | 修复新版 Kotlin 的编译选项 DSL、采样协程作用域，以及 Material 3 1.4.0 的内部 Expressive API。编译保留了已公开 Expressive API 的官方 1.5.0-alpha04。 |

## 设备验证范围

Cloud 环境没有连接 Android 真机。设备测试源码、APK 编译和签名结果与真机运行分开记录。

| 功能 | 设备验证 |
| --- | --- |
| 启动与 Compose 四页导航 | 待设备运行，已编写导航测试 |
| 系统动态取色、深浅色切换与状态恢复 | 待设备运行 |
| Photo Picker、壁纸保存、GIF 后台暂停 | 待设备运行，已编写壁纸与偏好恢复测试 |
| 胶囊后台显示、权限拒绝与移除 | 待设备运行 |
| VPN 权限拒绝、核心连接、停止、重连和应用切换 | 待设备运行 |
| Room 旧版本升级 | 待设备运行，已编写 v1→v6 数据保留测试。SQLite 宿主机检查通过，验证实际迁移 SQL 保留配置字节、流量字段和分组记录 |
| IP 服务异常、有无信誉密钥与部分结果 | JVM 使用本地 HTTP 测试接口，真实第三方联网仍需设备复测 |

## 已验证的交付检查

- Kotlin、Java、AIDL、Room 生成代码与 Compose 编译通过。Room 2.6 的 KSP2 Java 生成器曾为订阅 DAO 生成不匹配的协程类型，已将数据库查询放在 IO 调度器上，保持异步调用并通过 javac。
- ARM64 Debug 应用 APK 与 Android 测试 APK 均已构建。应用标识为 io.xenobox.android、版本 0.1.0、最低 API 23、目标 API 35。APK 通过 apksigner v1/v2 校验，内置 ARM64 libgojni.so 的 ELF LOAD 对齐为 16 KiB。
- 核对最终合并 Manifest。移除 zxing-lite 传递声明的旧通用存储权限，保留二维码图片的系统文件选择。Photo Picker 只授予选中 URI 的访问权。
- 5 个 JVM 用例全部通过，涵盖离线、成功的双栈与信誉查询、可选信誉调用、接口不可用、限流、错误地址族及超时。
- 使用导出的 Room v1 SQL 和生成的迁移 SQL 在 SQLite 上重放到 v6，核对全部表的字段并验证样本分组、配置字节和流量记录保留。
- 通过公开示例地址验证 IPWhois 的国家、地区、ASN 和运营商字段。AbuseIPDB 使用模拟响应测试，未使用真实 API 密钥。
- 测试环境没有连接设备、USB 路径或 KVM。ADB 服务初始化也受到 Cloud 用户目录的写入限制。APK 的安装、启动与设备交互未实测。
- GitHub Actions 工作流已随源码交付。GitHub 集成凭据收到仓库创建 HTTP 403，因此没有远程工作流运行记录。

## 连接按钮复验

- `ic_service_idle.xml` 和 `ic_service_busy.xml` 与上游提交 `5768494` 中的资源逐字节一致。
- 新增 Compose 设备测试，通过注入服务状态覆盖启动或取消操作后等待服务回调、已连接和断开中的按钮状态，以及失败后恢复可重试状态。
- ARM64 Debug APK 与设备测试 APK 已构建，签名校验通过。原有 5 项 JVM 测试全部通过。
- 设备测试、加载效果、形变过渡和实体触感需要在 Android 设备上实测。
