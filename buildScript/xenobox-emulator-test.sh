#!/usr/bin/env bash
set -euo pipefail

# Use the same display metrics for all screenshots captured by the device tests.
adb shell wm size 1080x2400
adb shell wm density 440
adb shell cmd uimode night no

result=0
./gradlew --no-daemon --max-workers=3 -Pkotlin.compiler.execution.strategy=in-process \
  -Pxeno.abis=x86_64 :app:connectedOssDebugAndroidTest || result=$?
mkdir -p device-screenshots
adb pull /sdcard/Android/data/io.xenobox.android/files/. device-screenshots/ || true
exit "$result"
