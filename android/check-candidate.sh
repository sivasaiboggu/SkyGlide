#!/usr/bin/env bash
# Run only on a new, disposable CI emulator before installing the test APK.
set -euo pipefail
cd candidate
sha256sum -c SkyGlide-rc.apk.sha256
adb install SkyGlide-rc.apk
adb shell am start -W -n dev.glidecue/.Main | tee launch.txt
grep -q 'Status: ok' launch.txt
sleep 2
adb shell pidof dev.glidecue
adb shell dumpsys package dev.glidecue > package.txt
grep -q 'versionName=0.12.0' package.txt
# The optional Gemini client needs Internet. Reject sensitive unrelated grants.
grep -q "android.permission.INTERNET" package.txt
if grep -Eq 'android.permission.(READ_CONTACTS|READ_SMS|CAMERA|ACCESS_FINE_LOCATION|MANAGE_EXTERNAL_STORAGE)' package.txt; then
  echo "Unexpected permission in the preview"
  exit 1
fi
if grep -Eq 'android.permission.RECORD_AUDIO: granted=true|DEBUGGABLE' package.txt; then
  echo 'Unexpected grant or debug flag on first launch'
  exit 1
fi
# Remove this CI package so instrumentation can install its own signed build.
adb uninstall dev.glidecue
