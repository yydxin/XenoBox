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

### 已解析的 Android 运行时组件

Cloud 的 OSS Debug 打包依赖图解析出 163 个 Maven 产物。Compose UI 解析到 1.9.0，Animation 解析到 1.8.1。生成的 `app/libs/libcore.aar` 为本地文件，其输入版本见 Go 和原生构建清单。此列表仅对应 APK 的 Android 打包依赖，设备测试与 Rust 辅助模块有各自的清单。

<details>
<summary>展开 OSS Debug 产物坐标</summary>

```text
androidx.activity:activity-compose:1.10.1@aar
androidx.activity:activity-ktx:1.10.1@aar
androidx.activity:activity:1.10.1@aar
androidx.annotation:annotation-experimental:1.4.1@aar
androidx.annotation:annotation-jvm:1.9.1@jar
androidx.appcompat:appcompat-resources:1.6.1@aar
androidx.appcompat:appcompat:1.6.1@aar
androidx.arch.core:core-common:2.2.0@jar
androidx.arch.core:core-runtime:2.2.0@aar
androidx.autofill:autofill:1.0.0@aar
androidx.browser:browser:1.5.0@aar
androidx.camera:camera-camera2:1.0.1@aar
androidx.camera:camera-core:1.0.1@aar
androidx.camera:camera-lifecycle:1.0.1@aar
androidx.camera:camera-view:1.0.0-alpha27@aar
androidx.cardview:cardview:1.0.0@aar
androidx.collection:collection-jvm:1.5.0@jar
androidx.collection:collection-ktx:1.5.0@jar
androidx.compose.animation:animation-android:1.8.1@aar
androidx.compose.animation:animation-core-android:1.8.1@aar
androidx.compose.foundation:foundation-android:1.8.1@aar
androidx.compose.foundation:foundation-layout-android:1.8.1@aar
androidx.compose.material3:material3-android:1.5.0-alpha04@aar
androidx.compose.material:material-icons-core-android:1.7.8@aar
androidx.compose.material:material-ripple-android:1.8.1@aar
androidx.compose.runtime:runtime-android:1.9.0@aar
androidx.compose.runtime:runtime-annotation-android:1.9.0@aar
androidx.compose.runtime:runtime-saveable-android:1.9.0@aar
androidx.compose.ui:ui-android:1.9.0@aar
androidx.compose.ui:ui-geometry-android:1.9.0@aar
androidx.compose.ui:ui-graphics-android:1.9.0@aar
androidx.compose.ui:ui-text-android:1.9.0@aar
androidx.compose.ui:ui-unit-android:1.9.0@aar
androidx.compose.ui:ui-util-android:1.9.0@aar
androidx.concurrent:concurrent-futures:1.1.0@jar
androidx.constraintlayout:constraintlayout-core:1.0.4@jar
androidx.constraintlayout:constraintlayout:2.1.4@aar
androidx.coordinatorlayout:coordinatorlayout:1.1.0@aar
androidx.core:core-ktx:1.15.0@aar
androidx.core:core-viewtree:1.0.0@aar
androidx.core:core:1.15.0@aar
androidx.cursoradapter:cursoradapter:1.0.0@aar
androidx.customview:customview-poolingcontainer:1.0.0@aar
androidx.customview:customview:1.1.0@aar
androidx.databinding:viewbinding:8.12.3@aar
androidx.datastore:datastore-android:1.1.7@aar
androidx.datastore:datastore-core-android:1.1.7@aar
androidx.datastore:datastore-core-okio-jvm:1.1.7@jar
androidx.datastore:datastore-preferences-android:1.1.7@aar
androidx.datastore:datastore-preferences-core-android:1.1.7@aar
androidx.datastore:datastore-preferences-external-protobuf:1.1.7@jar
androidx.datastore:datastore-preferences-proto:1.1.7@jar
androidx.documentfile:documentfile:1.0.0@aar
androidx.drawerlayout:drawerlayout:1.1.1@aar
androidx.dynamicanimation:dynamicanimation:1.0.0@aar
androidx.emoji2:emoji2-views-helper:1.4.0@aar
androidx.emoji2:emoji2:1.4.0@aar
androidx.exifinterface:exifinterface:1.3.7@aar
androidx.fragment:fragment-ktx:1.6.2@aar
androidx.fragment:fragment:1.6.2@aar
androidx.graphics:graphics-path:1.0.1@aar
androidx.graphics:graphics-shapes-android:1.0.1@aar
androidx.interpolator:interpolator:1.0.0@aar
androidx.legacy:legacy-support-core-utils:1.0.0@aar
androidx.lifecycle:lifecycle-common-java8:2.9.4@jar
androidx.lifecycle:lifecycle-common-jvm:2.9.4@jar
androidx.lifecycle:lifecycle-livedata-core-ktx:2.9.4@aar
androidx.lifecycle:lifecycle-livedata-core:2.9.4@aar
androidx.lifecycle:lifecycle-livedata:2.9.4@aar
androidx.lifecycle:lifecycle-process:2.9.4@aar
androidx.lifecycle:lifecycle-runtime-android:2.9.4@aar
androidx.lifecycle:lifecycle-runtime-compose-android:2.9.4@aar
androidx.lifecycle:lifecycle-runtime-ktx-android:2.9.4@aar
androidx.lifecycle:lifecycle-service:2.9.4@aar
androidx.lifecycle:lifecycle-viewmodel-android:2.9.4@aar
androidx.lifecycle:lifecycle-viewmodel-compose-android:2.9.4@aar
androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4@aar
androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.9.4@aar
androidx.lifecycle:lifecycle-viewmodel:2.9.4@aar
androidx.loader:loader:1.0.0@aar
androidx.localbroadcastmanager:localbroadcastmanager:1.0.0@aar
androidx.navigation:navigation-common-android:2.9.4@aar
androidx.navigation:navigation-compose-android:2.9.4@aar
androidx.navigation:navigation-fragment-ktx:2.9.4@aar
androidx.navigation:navigation-fragment:2.9.4@aar
androidx.navigation:navigation-runtime-android:2.9.4@aar
androidx.navigation:navigation-ui-ktx:2.9.4@aar
androidx.navigation:navigation-ui:2.9.4@aar
androidx.palette:palette-ktx:1.0.0@aar
androidx.palette:palette:1.0.0@aar
androidx.preference:preference-ktx:1.2.0@aar
androidx.preference:preference:1.2.0@aar
androidx.print:print:1.0.0@aar
androidx.profileinstaller:profileinstaller:1.4.0@aar
androidx.recyclerview:recyclerview:1.3.0@aar
androidx.resourceinspection:resourceinspection-annotation:1.0.1@jar
androidx.room:room-common:2.6.1@jar
androidx.room:room-ktx:2.6.1@aar
androidx.room:room-runtime:2.6.1@aar
androidx.savedstate:savedstate-android:1.3.1@aar
androidx.savedstate:savedstate-compose-android:1.3.1@aar
androidx.savedstate:savedstate-ktx:1.3.1@aar
androidx.slidingpanelayout:slidingpanelayout:1.2.0@aar
androidx.sqlite:sqlite-framework:2.4.0@aar
androidx.sqlite:sqlite:2.4.0@aar
androidx.startup:startup-runtime:1.1.1@aar
androidx.swiperefreshlayout:swiperefreshlayout:1.1.0@aar
androidx.tracing:tracing-android:1.3.0@aar
androidx.tracing:tracing-ktx:1.3.0@aar
androidx.transition:transition:1.4.1@aar
androidx.vectordrawable:vectordrawable-animated:1.1.0@aar
androidx.vectordrawable:vectordrawable:1.1.0@aar
androidx.versionedparcelable:versionedparcelable:1.1.1@aar
androidx.viewpager2:viewpager2:1.0.0@aar
androidx.viewpager:viewpager:1.0.0@aar
androidx.window:window:1.0.0@aar
androidx.work:work-multiprocess:2.8.1@aar
androidx.work:work-runtime-ktx:2.8.1@aar
androidx.work:work-runtime:2.8.1@aar
com.blacksquircle.ui:editorkit:2.6.0@aar
com.blacksquircle.ui:language-base:2.6.0@jar
com.blacksquircle.ui:language-json:2.6.0@jar
com.esotericsoftware:kryo:5.2.1@jar
com.esotericsoftware:minlog:1.3.1@jar
com.esotericsoftware:reflectasm:1.11.9@jar
com.github.daniel-stoneuk:material-about-library:3.2.0-rc01@aar
com.github.jenly1314:zxing-lite:2.1.1@aar
com.google.accompanist:accompanist-drawablepainter:0.32.0@aar
com.google.android.material:material:1.8.0@aar
com.google.auto.value:auto-value-annotations:1.6.3@jar
com.google.code.findbugs:jsr305:3.0.2@jar
com.google.code.gson:gson:2.9.0@jar
com.google.errorprone:error_prone_annotations:2.15.0@jar
com.google.guava:failureaccess:1.0.1@jar
com.google.guava:guava:31.0.1-android@jar
com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava@jar
com.google.j2objc:j2objc-annotations:1.3@jar
com.google.zxing:core:3.3.3@jar
com.jakewharton:process-phoenix:2.1.2@aar
com.simplecityapps:recyclerview-fastscroll:2.0.1@aar
com.squareup.okhttp3:okhttp:5.0.0-alpha.3@jar
com.squareup.okio:okio-jvm:3.9.0@jar
dev.chrisbanes.haze:haze-android:1.6.10@aar
io.coil-kt:coil-base:2.7.0@aar
io.coil-kt:coil-compose-base:2.7.0@aar
io.coil-kt:coil-compose:2.7.0@aar
io.coil-kt:coil-gif:2.7.0@aar
io.coil-kt:coil:2.7.0@aar
org.checkerframework:checker-compat-qual:2.5.5@jar
org.checkerframework:checker-qual:3.12.0@jar
org.ini4j:ini4j:0.5.4@jar
org.jetbrains.kotlin:kotlin-parcelize-runtime:2.2.21@jar
org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.9.0@jar
org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.9.0@jar
org.jetbrains.kotlin:kotlin-stdlib:2.2.21@jar
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0@jar
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.9.0@jar
org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.9.0@jar
org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.9.0@jar
org.jetbrains:annotations:23.0.0@jar
org.jspecify:jspecify:1.0.0@jar
org.objenesis:objenesis:3.2@jar
org.yaml:snakeyaml:1.30@jar
```

</details>
