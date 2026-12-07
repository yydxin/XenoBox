# 第三方版权与来源

| 组件 | 来源、版权与许可 |
| --- | --- |
| NekoBox for Android / SagerNet | 基于 [NekoBox 1.4.2 源码](https://github.com/MatsuriDayo/NekoBoxForAndroid/tree/5768494d8ae3c74a057bb6d46c0f8dc071b0d821)。保留 [nekohasekai 授权声明](docs/UPSTREAM_NOTICE.txt) 与 [贡献者署名](AUTHORS)。GPL-3.0-or-later。 |
| sing-box | [MatsuriDayo/sing-box 固定提交](https://github.com/MatsuriDayo/sing-box/tree/aed32ee3066cdbc7d471e3e0415c5134088962df)，版权 © nekohasekai 及贡献者。适用 [原授权](https://github.com/MatsuriDayo/sing-box/blob/aed32ee3066cdbc7d471e3e0415c5134088962df/LICENSE)。 |
| libneko | [MatsuriDayo/libneko 固定提交](https://github.com/MatsuriDayo/libneko/tree/1c47a3af71990a7b2192e03292b4d246c308ef0b)，由原 Go 核心依赖。该固定提交缺少独立许可文件，公开再分发范围需依据权利人的授权。 |
| gomobile / gobind | [MatsuriDayo gomobile 固定提交](https://github.com/MatsuriDayo/gomobile/tree/17d6af34f6bd6d7e1e428e0c652c8b54a46bda4f) 包含 Go Authors 的 [BSD 三条款许可代码](https://github.com/MatsuriDayo/gomobile/blob/17d6af34f6bd6d7e1e428e0c652c8b54a46bda4f/LICENSE)。 |
| AndroidX、Compose、Material 3、Navigation Compose、DataStore、Room、Palette | [Android Open Source Project](https://github.com/androidx/androidx)，Apache-2.0。 |
| Coil、OkHttp、Guava、Gson | [Coil Contributors](https://github.com/coil-kt/coil)、[Square](https://github.com/square/okhttp) 与 [Google](https://github.com/google/guava)，Apache-2.0。 |
| Haze | [Haze 1.6.10，923d799f47a1bd3a400a034ffc49e07a10542511](https://github.com/chrisbanes/haze/tree/923d799f47a1bd3a400a034ffc49e07a10542511)，© Christopher Banes 与贡献者，[Apache-2.0 许可副本](docs/licenses/Haze-Apache-2.0.txt)。 |
| Miuix | [Miuix 0.9.3](https://github.com/compose-miuix-ui/miuix/tree/v0.9.3)（top.yukonga.miuix.kmp:miuix-ui / miuix-preference），© Yukonga 与贡献者，Apache-2.0。用于可选的 MIUI 界面风格。 |
| Glasmio | [Glasmio 0.1.6](https://github.com/neoruaa/glasmio)（io.github.neoruaa.glasmio:glasmio-ui / glasmio-glass / glasmio-core / glasmio-icons），© NEORUAA 与贡献者，Apache-2.0。用于可选的 iOS 液态玻璃风格与「液态玻璃 + MIUI」组合风格；其传递依赖 Kyant capsule / shapes 同为 Apache-2.0。 |
| 其余依赖 | 详见 [Gradle](app/build.gradle.kts)、[go.mod](libcore/go.mod) 与 [go.sum](libcore/go.sum)，各组件适用各自的许可证与版权。 |

IP 查询使用 [ipify](https://www.ipify.org/)、[IPWhois](https://ipwhois.io/terms) 和可选 [AbuseIPDB](https://www.abuseipdb.com/legal) 接口，受各服务条款约束。

V2 应用标志与连接按钮使用原项目的 `ic_launcher`、`ic_service_idle` 和 `ic_service_busy`。对应源码路径随原项目 GPL 授权与作者署名分发。

0.2.1 的悬浮背景采样使用 Android 与 Jetpack Compose 现有 API。HDify 仅作源码审查，直链下载实现使用 Android DownloadManager 和项目已有 OkHttp、Coil，未引入 HDify 代码或其平台提取器。[审查记录](docs/HDIFY_MAPPING.md)
