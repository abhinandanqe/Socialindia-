#!/usr/bin/env bash
set -euo pipefail
# Only run on a fresh CI emulator, never on a developer's connected phone.
[[ "${GITHUB_ACTIONS:-}" == true && "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class com.example.StudioDeviceTest \
    com.socialindia.test/com.example.StudioDeviceRunner | tee studio-device-results.txt
grep -Fq 'OK (10 tests)' studio-device-results.txt
for file in selection.png map-privacy.png create-card.png loop-test.mp4; do
  adb exec-out run-as com.socialindia cat "files/$file" > "$file"
  test -s "$file"
done
