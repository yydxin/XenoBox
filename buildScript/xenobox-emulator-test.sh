#!/usr/bin/env bash
set -euo pipefail

# Use the same display metrics for all screenshots captured by the device tests.
adb shell wm size 1080x1920
adb shell wm density 440
adb shell cmd uimode night no

result=0
./gradlew --no-daemon --max-workers=3 -Pkotlin.compiler.execution.strategy=in-process \
  -Pxeno.abis=x86_64 :app:connectedOssDebugAndroidTest || result=$?
mkdir -p device-screenshots
if (( result == 0 )); then
  # The Gradle Connected test runner may uninstall the target APK before returning.
  # Run the screenshot scenario again with an installation owned by this script.
  shopt -s nullglob
  apks=(app/build/outputs/apk/oss/debug/*-x86_64-debug.apk)
  tests=(app/build/outputs/apk/androidTest/oss/debug/*-androidTest.apk)
  [[ ${#apks[@]} == 1 && ${#tests[@]} == 1 ]]
  adb install -r "${apks[0]}"
  adb install -r "${tests[0]}"
  adb shell pm clear io.xenobox.android
  adb shell am instrument -w -r -e class io.xenobox.android.XenoNavigationTest \
    io.xenobox.android.test/androidx.test.runner.AndroidJUnitRunner | tee device-screenshots/instrumentation.txt
  grep -F 'OK (1 test)' device-screenshots/instrumentation.txt
  for page in 01-home 02-configuration 03-tools 04-settings 05-home-dark 06-home-scrolled; do
    adb exec-out run-as io.xenobox.android cat "files/screenshots/$page.png" > "device-screenshots/$page.png"
    test -s "device-screenshots/$page.png"
  done
fi
exit "$result"
