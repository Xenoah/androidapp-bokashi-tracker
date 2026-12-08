#!/usr/bin/env bash
# Run on a dedicated, unlocked AOSP emulator with the system file picker.
set -euo pipefail
cd "$(dirname "$0")/.."
device=${ANDROID_SERIAL:?Set ANDROID_SERIAL to the emulator serial from adb devices}
device_adb=(adb -s "$device")
test_dir=${1:-build/device-evidence}
mkdir -p "$test_dir/screenshots"
[[ "$("${device_adb[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || { echo '専用エミュレータで実行してください。'; exit 2; }
./gradlew -PtargetAbi=x86_64 testDebugUnitTest assembleDebug assembleDebugAndroidTest
"${device_adb[@]}" install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk
"${device_adb[@]}" install --no-streaming -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
"${device_adb[@]}" shell input keyevent KEYCODE_WAKEUP
"${device_adb[@]}" shell wm dismiss-keyguard
"${device_adb[@]}" shell cmd connectivity airplane-mode enable
"${device_adb[@]}" shell svc wifi disable
"${device_adb[@]}" shell svc data disable
{
  "${device_adb[@]}" shell getprop ro.build.fingerprint
  "${device_adb[@]}" shell getprop ro.product.cpu.abi
  "${device_adb[@]}" shell getprop ro.build.version.sdk
  "${device_adb[@]}" shell cmd connectivity airplane-mode
} > "$test_dir/environment.txt"
# The instrumentation publishes only synthetic fixtures in this emulator's Downloads.
run_id="run-$(date +%s)-$$"
"${device_adb[@]}" shell am instrument -w -r -e exerciseSystemTimeout true -e evidenceRun "$run_id" jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner | tee "$test_dir/android-test.txt"
grep -Eq '^OK \([0-9]+ tests\)' "$test_dir/android-test.txt"
for screen in home photo track review playback result; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$screen.png" "$test_dir/screenshots/$screen.png"
done
# Fast encoders may finish before UiAutomator sees a progress screen.
if "${device_adb[@]}" shell test -f "/sdcard/Download/BokashiTests/$run_id/export.png"; then
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/export.png" "$test_dir/screenshots/export.png"
fi
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/camera-export.mp4" "$test_dir/camera-export.mp4"
python3 tools/audit_movie.py "$test_dir/camera-export.mp4" | tee "$test_dir/frame-audit.json"
