#!/usr/bin/env bash
set -euo pipefail
apk=${1:?APK required}
build_tools=$(find "${ANDROID_HOME:-/usr/local/lib/android/sdk}/build-tools" -type f -name apksigner | sort -V | tail -1)
# Compatibility pin from the published build 174. This legacy certificate
# does not establish exclusive publisher identity.
cert=b2875af9127ab2ee3f7633f7958af0503850063cd707ee1a6ce8bd306d656cb2
result=$("$build_tools" verify --print-certs "$apk")
grep -Fq "certificate SHA-256 digest: $cert" <<< "$result"
badging=$("$(dirname "$build_tools")/aapt" dump badging "$apk")
code=$(sed -n 's/^VERSION_CODE=//p' version.properties)
name=$(awk -F'"' '/^[[:space:]]*versionName = "/ {print $2; exit}' app/build.gradle.kts)
grep -Fq "package: name='com.socialindia' versionCode='$code' versionName='$name'" <<< "$badging"
if grep -q '^application-debuggable' <<< "$badging"; then
  echo "Refusing to distribute a debuggable APK" >&2
  exit 1
fi
echo "Validated com.socialindia $name ($code), non-debuggable and matching build 174 certificate"
