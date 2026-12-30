#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
mkdir -p evidence
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
adb shell getprop ro.product.cpu.abilist
pkg=com.socialindia
inspect_start(){
  local code=$1
  adb shell dumpsys package "$pkg" > /tmp/installed-package.txt
  grep -F "versionCode=$code " /tmp/installed-package.txt
  adb shell am start -W -n "$pkg/com.example.MainActivity" | tee /tmp/launch-result
  grep -q 'Status: ok' /tmp/launch-result
  sleep 12
  for step in 1 2 3 4; do
    adb shell dumpsys activity activities >/tmp/activities.txt
    grep -E '(mResumedActivity|topResumedActivity|ResumedActivity)' /tmp/activities.txt | head -4 || true
    if grep -E '(mResumedActivity|topResumedActivity|ResumedActivity).*GrantPermissionsActivity' /tmp/activities.txt >/dev/null; then
      adb exec-out screencap -p > "evidence/$2-permission-$step.png"
      adb shell input keyevent KEYCODE_BACK
      sleep 3
    else
      break
    fi
  done
  adb exec-out screencap -p > "evidence/$2.png"
  adb shell pidof "$pkg"
  adb shell dumpsys activity activities > /tmp/activities.txt
  grep -E '(mResumedActivity|topResumedActivity|ResumedActivity).*com.socialindia' /tmp/activities.txt
}
trap 'adb logcat -b crash -d | grep -E "FATAL EXCEPTION|Process: com.socialindia|Exception:|at com.example" | head -30 || true' EXIT
adb install previous.apk
inspect_start 188 previous
uid=$(adb shell pm list packages -U "$pkg" | tr -d '\r')
[[ -n "$uid" ]]
marker=/sdcard/Android/data/com.socialindia/files/upgrade-qa.txt
before=$(grep -m1 firstInstallTime= /tmp/installed-package.txt)
saved=false
if adb shell mkdir -p /sdcard/Android/data/com.socialindia/files && adb shell "echo qa188 > $marker"; then saved=true; fi
adb install -r candidate.apk
inspect_start 189 upgraded
[[ "$uid" == "$(adb shell pm list packages -U "$pkg" | tr -d '\r')" ]]
[[ "$before" == "$(grep -m1 firstInstallTime= /tmp/installed-package.txt)" ]]
echo "Upgrade preserved UID and original install time"
if $saved; then
  [[ "$(adb shell cat "$marker" | tr -d '\r')" == qa188 ]]
  echo "Upgrade preserved app external file"
else
  echo "::warning::Storage marker unavailable"
fi
adb shell am force-stop "$pkg"
adb shell wm size 720x1440
inspect_start 189 restarted
adb logcat -b crash -d >/tmp/crashes
if grep -Fq 'Process: com.socialindia,' /tmp/crashes; then exit 1; fi
echo "Both launches and cold restart passed"
