#!/usr/bin/env bash
set -euo pipefail

if ! command -v gradle >/dev/null 2>&1; then
  echo "Gradle 8.9 is required. Install Android Studio or Gradle 8.9, then retry." >&2
  exit 1
fi
if [[ -z "${ANDROID_HOME:-}" && -z "${ANDROID_SDK_ROOT:-}" ]]; then
  echo "Android SDK is not configured. Set ANDROID_HOME or ANDROID_SDK_ROOT." >&2
  exit 1
fi

 gradle --no-daemon clean assembleDebug
APK="app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -s "$APK" ]]; then
  echo "Build finished but APK was not found at $APK" >&2
  exit 1
fi
echo "APK created: $APK"
