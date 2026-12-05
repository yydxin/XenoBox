# 开源组件审计

仓库身份、许可标签和活动记录于 2026-12-05 从 GitHub 核对。以下提交用于审计。实际复制或分发仍以各文件许可与上游声明为准。

| 项目 | 许可及核对依据 | 选用与兼容性 |
| --- | --- | --- |
| Haze | Apache-2.0，[1.6.10，923d799f47a1bd3a400a034ffc49e07a10542511](https://github.com/chrisbanes/haze/tree/923d799f47a1bd3a400a034ffc49e07a10542511) | 已集成 1.6.10。AAR 清单声明 minSdk 21，基于 Compose 1.8.0、Kotlin 2.1.0 和 Activity 1.10.1。AAR 内容约 265 KB（未压缩），未包含 JNI 文件。使用 Android 原生图层，无外部服务或上报。 |
| Coil | Apache-2.0，[2.7.0](https://github.com/coil-kt/coil/tree/2.7.0) | 沿用现有 Compose/GIF 实现。壁纸文件来自本机，避免接入第二套解码、缓存或动画框架。 |
| Androidify 与 Now in Android | Apache-2.0，[Androidify](https://github.com/android/androidify/tree/8e5a0eafea3cc20ac7a3e3dd7675bb7dd7f9581e) · [Now in Android](https://github.com/android/nowinandroid/tree/2982e63cb691ad49cd009aab43dc206fee6699c2) | 参考 MotionScheme、共享元素和响应式布局。使用已有 AndroidX API。 |
| LibreSpeed Android | LGPL-3.0，[83d48385d59eb6431117b3cf15ffa29025d34eee](https://github.com/librespeed/speedtest-android/tree/83d48385d59eb6431117b3cf15ffa29025d34eee) | 提供成熟测速分阶段模型，同时需要兼容的 LibreSpeed 服务。其 Android 模板目前 minSdk 26。整套接入增加服务与依赖要求，保留已有 Cloudflare 端点及 OkHttp。云环境验证了小样本下传和上传响应。公共服务仍受供应商条款及地区可用性限制。 |
| OnlyPing | MIT，[0b29ac18f44a80995841d7f0cc00220f3b1293d2](https://github.com/Matin-Ar/OnlyPing/tree/0b29ac18f44a80995841d7f0cc00220f3b1293d2) | 最近提交在 2026 年 7 月。参考 DNS、TCP、HTTP 的诊断区分。项目已有 Android 与 OkHttp 等价能力。 |
| NetLens | AGPL-3.0，[efd98078b515fc8a4e768135cb3852b254bb25b0](https://github.com/bearyjd/netlens-android/tree/efd98078b515fc8a4e768135cb3852b254bb25b0) | 准确仓库为 bearyjd/netlens-android，2026-12-04 仍更新。GPLv3 与 AGPLv3 第 13 条允许在保留各自许可条件下组合，但直接集成需评估网络交互源码义务与传递依赖。本次未复制代码。 |
| HDify / Seal | [HDify 历史核查](HDIFY_MAPPING.md) · GPL-3.0，[Seal 5a4f5fb920e668424b4ffffa321d36f269c2e019](https://github.com/JunkFood02/Seal/tree/5a4f5fb920e668424b4ffffa321d36f269c2e019) | 未找到适于本项目、许可和实现均可核实的 HDify 组件。Seal 的任务设计可供参考。完整提取环境增加原生体积和平台限制，继续使用 Android DownloadManager 与 OkHttp。 |
| 性能分析 | Apache-2.0，[Perfetto](https://github.com/google/perfetto) · [Android Performance Samples](https://github.com/android/performance-samples) · [LeakCanary](https://github.com/square/leakcanary)。MIT，[E-MANAFA](https://github.com/greensoftwarelab/E-MANAFA) | Perfetto 和系统工具适合开发阶段采集，LeakCanary 适合 Debug。未引入发布版监控 SDK。Tencent Matrix 最近推送在 2024 年 7 月，GitHub 未识别其仓库级许可，未采用。[Matrix](https://github.com/Tencent/matrix) |

原有 Gradle 与 Go 依赖位置、上游版权及 libneko 授权现状见 [第三方说明](../THIRD_PARTY_NOTICES.md)。对设备开销的直接测量按 [测试报告](TEST_REPORT.md) 标记。

## 服务与组件清单

测速为用户主动触发的少量 Cloudflare HTTPS 样本。Cloudflare 将原测速引擎开放用于研究，公共端点可用性及测量条件受其服务影响。XenoBox 不调用样本上报 API。IPWhois 免费归属端点以单个来源 IP 每日 1,000 次为限。ipify 和 IPWhois 会看到实际出口地址，可选 AbuseIPDB 还会收到用户提供的会话密钥。服务详情以供应商公开条款为准。[Cloudflare 测速原理](https://blog.cloudflare.com/how-does-cloudflares-speed-test-really-work/) · [IPWhois API 文档](https://ipwhois.io/documentation) · [ipify](https://www.ipify.org/) · [AbuseIPDB](https://www.abuseipdb.com/legal)

完整的构建输入由 [Android 依赖声明](../app/build.gradle.kts)、[Gradle 插件](../build.gradle.kts)、[AGP 和 Kotlin 插件构建配置](../buildSrc/build.gradle.kts)、[Go 模块](../libcore/go.mod)、[Go 校验文件](../libcore/go.sum)、[Rust 辅助模块](../rust/xenocore/Cargo.toml) 及 [原生构建脚本](../buildScript/lib/core/get_source.sh) 定义。Haze 为本次新增的运行时依赖。Android SDK 的 Thermal、MediaStore、JCA、DownloadManager、PackageManager 功能无需额外运行时组件。现有依赖的版权说明见 [第三方说明](../THIRD_PARTY_NOTICES.md)。
