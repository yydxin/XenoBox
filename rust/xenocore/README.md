# xenocore

XenoBox 的 Rust 辅助核心（叶子模块）。第一期只做一件事：**分享链接解析**
（Shadowsocks、VLESS），作为 Kotlin 侧解析器桥接层
`io.xenobox.android.fmt.bridge.LinkParser` 的可替换实现。

设计约束：

- 接口先行：Kotlin 侧已有 `LinkParser` / `ParserRegistry` / 中立结构
  `ParsedProfile`，默认实现是包装现有解析函数的 Kotlin 版；
  本 crate 输出与中立结构一一对应的类型，经 UniFFI 生成 Kotlin 绑定后，
  按 scheme 逐个替换进 `ParserRegistry`，对拍（双实现逐字段比对）不一致
  就撤下替换回退 Kotlin 实现，不影响主流程。
- 粗粒度调用：字符串进、结构出，避免高频小调用跨 FFI 边界。
- 纯逻辑：不依赖 Android API，桌面端（将来 Windows）可直接复用同一 crate。

## 接口（UniFFI proc-macro 模式，无 .udl）

接口由 Rust 类型与 `#[uniffi::export]` 定义，见 `src/lib.rs`、`src/types.rs`：

| 函数 | 说明 |
|---|---|
| `parse_link(link) -> ParsedProfile` | 按 scheme 路由，对齐 Kotlin `ParserRegistry.parse` |
| `parse_shadowsocks(link) -> ShadowsocksProfile` | ss:// 解析（SIP002 + v2rayN 两种风格） |
| `parse_vless(link) -> VlessProfile` | vless:// 解析（DuckSoft 标准格式） |
| `build_uri(profile) -> String` | 按类型导出链接 |
| `build_shadowsocks_uri(profile) -> String` | 对齐 Kotlin `ShadowsocksBean.toUri` |
| `build_vless_uri(profile) -> String` | 对齐 Kotlin `toUriVMessVLESSTrojan(false)` |

类型 `ShadowsocksProfile` / `VlessProfile` / `ParsedProfile` / `ParseError`
与 Kotlin `ParsedProfile` 的字段对应关系见 `src/types.rs` 注释及 Kotlin 侧
`ParsedProfile.kt` 的映射表。解析语义逐分支对齐 Kotlin 现有实现
（`parseShadowsocks`、`parseDuckSoft`），包括 reality→tls 归一化、
simple-obfs→obfs-local 修正、justmysocks 畸形链接兜底等。

## 构建步骤（大致）

前置：`rustup`、Android NDK（与 app 相同的 NDK 版本）、JDK。

```bash
# 1. 安装 Android 交叉编译目标
rustup target add aarch64-linux-android armv7-linux-androideabi \
    x86_64-linux-android i686-linux-android

# 2. 交叉编译（推荐 cargo-ndk，它会处理好各 ABI 的 linker）
cargo install cargo-ndk
cd rust/xenocore
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -t x86 \
    build --release
# 产物：target/<target-triple>/release/libxenocore.so
# 不用 cargo-ndk 时，需在 .cargo/config.toml 里为每个 target 配
# linker = "<NDK>/toolchains/llvm/prebuilt/<host>/bin/<triple>-clang" 并设置 CC/AR。

# 3. 生成 Kotlin 绑定（proc-macro 模式，从 .so 提取接口元数据）
cargo run --bin uniffi-bindgen -- generate \
    --library target/aarch64-linux-android/release/libxenocore.so \
    --language kotlin \
    --out-dir ../../app/src/main/java
# 生成 uniffi/xenocore/xenocore.kt（包名 uniffi.xenocore）

# 4. 放置 native 库
# 把各 ABI 的 libxenocore.so 放到 app/src/main/jniLibs/<abi>/ 下
```

Kotlin 侧接入（后续阶段做，本期不动构建脚本）：

- app 需要 JNA 依赖：`implementation("net.java.dev.jna:jna:5.14.0@aar")`；
- 写一个实现 `LinkParser` 的适配类，内部调 UniFFI 生成的
  `parseLink` / `buildUri` 并做 UniFFI 类型 ↔ `ParsedProfile` 的转换；
- 用 `ParserRegistry.default().replacing(RustShadowsocksParser())`
  逐个 scheme 替换，先对拍再上线。

## 对拍测试建议

`types.rs` 上的 serde 派生就是为此准备的：同一批链接样本分别喂给
Kotlin 实现与本 crate，把两侧 `ParsedProfile` 序列化成 JSON 逐字段比对，
全绿才允许替换对应 scheme。
