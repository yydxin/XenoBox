# 构建 XenoBox 0.2.6

## 获取指定源码

使用 Muse 交接信息中的 40 位提交 ID。本次交付分支为 `develop/xenobox-quality`。分支可能继续更新，构建记录应使用实际检出的提交。

```bash
git clone --branch develop/xenobox-quality https://github.com/yydxin/XenoBox.git
cd XenoBox
read -r -p 'Codex 交付的 40 位提交 ID：' XENO_COMMIT
[[ "$XENO_COMMIT" =~ ^[0-9a-f]{40}$ ]] || exit 1
git switch --detach "$XENO_COMMIT" || exit 1
test "$(git rev-parse HEAD)" = "$XENO_COMMIT" || exit 1
git log -1 --format='%H %s'
```

## 环境

| 组件 | 版本或要求 |
| --- | --- |
| 主机 | Linux x86_64、Git、Bash、可写的工程上级目录 |
| Java | JDK 21 |
| Go | 1.25.5，使用本机工具链 |
| Gradle | Wrapper 8.13，Android Gradle Plugin 8.12.3，Kotlin 2.2.21，KSP 2.3.4 |
| Android SDK | Command-line Tools、Platform 36、Build Tools 35.0.0、Platform Tools |
| Android NDK | 28.2.13676358 |
| 应用 | `io.xenobox.android`，versionName `0.2.6`，versionCode `8`，minSdk 23，targetSdk 35 |

仓库没有 Git submodules。构建脚本在 XenoBox 上级目录检出固定提交的 `sing-box` 和 `libneko`，并构建项目指定版本的 gobind 和 gomobile。首次构建需要访问 Gradle 发行源、Google Maven、Maven Central、JitPack、GitHub 和 Go 依赖源。分配空间时应计入 SDK、NDK、Gradle、Go 缓存和各架构的中间产物。

```bash
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
export GOTOOLCHAIN=local
java -version
go version
sdkmanager --licenses
sdkmanager 'platform-tools' 'platforms;android-36' 'build-tools;35.0.0' 'ndk;28.2.13676358'
test -f "$ANDROID_NDK_HOME/source.properties"
```

## 构建与检查

下面的示例构建四种 ABI 和通用 APK。每次构建均应检查任务退出状态。Muse 可使用 Bash 的 `pipefail` 在保存日志时保留失败退出状态。

```bash
set -o pipefail
./run lib core 2>&1 | tee ../xenobox-native-build.log
./gradlew --no-daemon --max-workers=3 -Pkotlin.compiler.execution.strategy=in-process \
  :app:testOssDebugUnitTest :app:assembleOssDebug :app:assembleOssDebugAndroidTest \
  2>&1 | tee ../xenobox-android-build.log
./gradlew --no-daemon --max-workers=3 :app:lintOssDebug 2>&1 | tee ../xenobox-lint.log
```

如只需常见的 ARM64 手机 APK，可限制 Go 和 Android 构建的 ABI。

```bash
set -o pipefail
XENO_GO_TARGET=android/arm64 ./run lib core 2>&1 | tee ../xenobox-native-build.log
./gradlew --no-daemon --max-workers=3 -Pkotlin.compiler.execution.strategy=in-process \
  -Pxeno.abis=arm64-v8a :app:testOssDebugUnitTest :app:assembleOssDebug \
  2>&1 | tee ../xenobox-android-build.log
```

调试 APK 位于 `app/build/outputs/apk/oss/debug/`，JVM 测试报告位于 `app/build/test-results/testOssDebugUnitTest/`，Lint 报告位于 `app/build/reports/`。请交付设备 ABI 对应的 APK、两个构建日志和实际检出的提交 ID。

Lint 单独运行。项目将 Lint 警告按错误处理，旧代码和依赖仍有报告项。Cloud Debug 构建出现旧翻译字符串位置参数、Java 8 编译目标和原生符号剥离警告。请保留 Lint 日志及其退出状态，用构建日志确认 APK 是否成功生成。

连接设备并确认 ABI 匹配后，运行 `./gradlew :app:connectedOssDebugAndroidTest`。只构建 ARM64 时，附加 `-Pxeno.abis=arm64-v8a`。Rust 辅助模块的独立回归命令为 `cargo test --manifest-path rust/xenocore/Cargo.toml`，它需要稳定版 Rust 工具链。

现有 GitHub Actions 自动推送规则覆盖工作流文件所列分支。Pull Request 和手动运行可执行更多检查。模拟器使用 API 34、x86_64。

## 签名与升级

本地默认使用 Android 调试签名。若需覆盖安装到已有 0.2.5，请使用与该安装相同的证书。项目继续支持通过现有的 `XENO_KEYSTORE_PATH`、`XENO_KEYSTORE_PASSWORD`、`XENO_KEY_ALIAS` 和 `XENO_KEY_PASSWORD` 环境变量注入授权签名。用 SDK Build Tools 的 `apksigner verify --print-certs APK路径` 对比证书 SHA-256，并将证书指纹随交付提供。签名私钥和密码留在构建者的密钥存储中。

本分支使用 0.2.6 / 8，Room 表结构和版本保持一致。原地升级保留分组、配置、订阅配额、路由与偏好。双 Wi-Fi 没有持久化数据。Haze 依赖由 Maven Central 解析。重新构建 native AAR 再启动 Android 构建，以包含新配置校验的 JNI 绑定。

此分支不会由现有 push 过滤规则自动发布 APK。正式交接使用 Git 提交和构建日志。
