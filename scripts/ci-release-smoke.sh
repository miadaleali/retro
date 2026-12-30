#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]]
cd signed
sha256sum -c *.sha256
adb shell svc wifi disable
adb shell svc data disable
adb install ./*.apk
package=com.shahsara.segaclub
adb shell am start -W -n "$package/.MainActivity" | grep 'Status: ok'
sleep 6
adb shell pidof "$package"
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am start -W -n "$package/.MainActivity" | grep 'Status: ok'
sleep 3
adb shell pidof "$package"
adb shell dumpsys activity activities | grep -E "(ResumedActivity|topResumedActivity).*com.shahsara.segaclub" > /dev/null
