#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]]
cd signed
sha256sum -c *.sha256
adb shell svc wifi disable
adb shell svc data disable
package=com.shahsara.segaclub
if [[ "${1:-false}" == true ]]; then
  old=(../previous/*.apk)
  [[ ${#old[@]} == 1 ]]
  echo "0fb1e805745568c23fafd8a7e9ceef612a6f9a41c0dbb65a7df0a04107f69112  ${old[0]}" | sha256sum -c -
  adb install "${old[0]}"
  adb shell am start -W -n "$package/.MainActivity" | grep 'Status: ok'
  sleep 6
  adb shell pidof "$package"
  adb shell am force-stop "$package"
  adb install -r ./*.apk
  echo 'In-place upgrade from version 49 succeeded'
else
  adb install ./*.apk
fi
adb shell am start -W -n "$package/.MainActivity" | grep 'Status: ok'
sleep 6
adb shell pidof "$package"
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am start -W -n "$package/.MainActivity" | grep 'Status: ok'
sleep 3
adb shell pidof "$package"
adb shell dumpsys activity activities | grep -E "(ResumedActivity|topResumedActivity).*com.shahsara.segaclub" > /dev/null
