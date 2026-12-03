# 构建 XenoBox

要求 JDK 21、Go 1.25.5、Git 和 Bash。Gradle Wrapper 为 8.13。安装 Android SDK Platform 36、Build Tools 35.0.0、NDK 28.2.13676358 和 Platform Tools。APK 的最低 Android 版本为 6.0（API 23），目标 API 为 35。

构建脚本会在 XenoBox 同级目录检出固定的 sing-box 和 libneko 源码。请在允许写入同级目录的路径运行。首次构建需要正常访问 Google Maven、Maven Central、JitPack、GitHub 和 Go 依赖源。

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
sdkmanager 'platforms;android-36' 'build-tools;35.0.0' 'ndk;28.2.13676358'
./run lib core
./gradlew :app:testOssDebugUnitTest :app:assembleOssDebug :app:assembleOssDebugAndroidTest
```

调试 APK 位于 `app/build/outputs/apk/oss/debug/`，使用标准 Android 调试签名。正式发行需要独立的签名密钥与签名流程。

## 低磁盘空间的 ARM64 构建

```bash
XENO_GO_TARGET=android/arm64 ./run lib core
./gradlew -Pxeno.abis=arm64-v8a :app:testOssDebugUnitTest :app:assembleOssDebug
```

连接设备后可使用 `./gradlew :app:connectedOssDebugAndroidTest` 运行设备测试。GitHub Actions 默认构建各 ABI，支持 main 更新、Pull Request 与手动触发，在工作流运行详情中提供 APK 和测试结果。
