#!/usr/bin/env bash
# Only run on the disposable GitHub Actions emulator, never a developer phone.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" = true ]]
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]]
[[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 35 ]]
adb install -t -r android/build/outputs/apk/debug/*-debug.apk
adb install -t -r android/build/outputs/apk/androidTest/debug/*-androidTest.apk
adb shell am instrument -w -e gallery yes -e class dev.glidecue.GalleryDeviceTest \
  dev.glidecue.test/androidx.test.runner.AndroidJUnitRunner | tee gallery-result.txt
grep -q 'OK (1 test)' gallery-result.txt
mkdir -p gallery
for view in home review tools settings bar options models; do
  adb exec-out run-as dev.glidecue cat "files/$view.png" > "gallery/$view.png"
  file "gallery/$view.png" | grep -q 'PNG image data'
done
