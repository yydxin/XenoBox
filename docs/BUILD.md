# 构建 XenoBox

要求 JDK 21、Go 1.25.5、Git 和 Bash。Gradle Wrapper 为 8.13。安装 Android SDK Platform 36、Build Tools 35.0.0、NDK 28.2.13676358 和 Platform Tools。APK 的最低 Android 版本为 6.0（API 23），目标 API 为 35。

构建脚本会在 XenoBox 同级目录检出固定的 sing-box 和 libneko 源码。请在允许写入同级目录的路径运行。首次构建需要正常访问 Google Maven、Maven Central、JitPack、GitHub 和 Go 依赖源。

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
sdkmanager 'platforms;android-36' 'build-tools;35.0.0' 'ndk;28.2.13676358'
./run lib core
./gradlew :app:testOssDebugUnitTest :app:assembleOssDebug :app:assembleOssDebugAndroidTest :app:lintOssDebug
```

调试 APK 位于 `app/build/outputs/apk/oss/debug/`，使用标准 Android 调试签名。正式发行需要独立的签名密钥与签名流程。

## 低磁盘空间的 ARM64 构建

```bash
XENO_GO_TARGET=android/arm64 ./run lib core
./gradlew -Pxeno.abis=arm64-v8a :app:testOssDebugUnitTest :app:assembleOssDebug
```

连接设备后可使用 `./gradlew :app:connectedOssDebugAndroidTest` 运行设备测试。GitHub Actions 按各 ABI 生成 APK，也支持 Pull Request 和手动触发。工作流的 artifacts 分别保存 APK、JVM 测试结果、Lint 报告、设备测试结果及已捕获的模拟器截图。模拟器使用 API 34、x86_64 和固定分辨率。跑真机用例时需匹配 ABI。

V2 保持 V1 应用 ID，版本号为 `0.2.0`，versionCode 为 `2`。用于原地升级的 Debug APK 需要与已安装版本使用同一个调试证书。请通过 `apksigner verify --print-certs` 核对 APK，签名私钥不属于源码或 artifacts。

0.2.1 起推送分支时运行 APK 构建。打开 Actions 的手动运行入口并选中 `run_checks` 可额外执行 JVM 测试、Android Lint 和模拟器；Pull Request 也会运行这些检查。Release 的本地 ARM64 APK 使用此前验收版的签名，CI 构建仍使用自己的调试密钥。
