#!/usr/bin/env bash
# Exercise ARM-only OpenCV code on a dedicated Android guest with native or translated ARM64.
set -euo pipefail
cd "$(dirname "$0")/.."
out=${1:-build/device-evidence/arm64}
device=(adb -s "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated test emulator}")
mkdir -p "$out"
if [[ "$("${device[@]}" shell getprop ro.boot.qemu | tr -d '\r')" != 1 ]]; then
  [[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
fi
abis=$("${device[@]}" shell getprop ro.product.cpu.abilist | tr -d '\r')
echo "Emulator ABIs: $abis"
page=$("${device[@]}" shell getconf PAGE_SIZE | tr -d '\r')
if [[ ",$abis," != *,arm64-v8a,* ]]; then
  python3 - "$abis" "$page" > "$out/result.json" <<'PY'
import json,sys
print(json.dumps(dict(status="unavailable", advertised_abis=sys.argv[1].split(","), page_size=int(sys.argv[2])), indent=2))
PY
  cat "$out/result.json"
  exit 2
fi
if [[ -n ${BOKASHI_TEST_ARM64_APK:-} ]]; then
  apk="$BOKASHI_TEST_ARM64_APK"
  variant=release
  driver=${BOKASHI_SIGNED_TEST_APK:?Supply the signed matching test APK}
else
  ./gradlew -PtargetAbi=arm64-v8a assembleDebug assembleDebugAndroidTest
  apk=app/build/outputs/apk/debug/app-debug.apk
  variant=debug
  driver=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
fi
python3 - "$apk" <<'PY'
import sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert {p.split("/")[1] for p in z.namelist() if p.startswith("lib/") and p.endswith(".so")} == {"arm64-v8a"}
PY
# Use a fresh offline guest for the CI ARM job, independently of the x86 test suite.
"${device[@]}" shell cmd connectivity airplane-mode enable
"${device[@]}" shell svc wifi disable
if "${device[@]}" shell service check phone | grep -q 'phone: found'; then "${device[@]}" shell svc data disable; fi
deadline=$((SECONDS + 45))
until "${device[@]}" shell dumpsys connectivity | grep -Fi 'Active default network: none' > /dev/null; do
  (( SECONDS < deadline )) || { echo "Offline state could not be established"; exit 1; }
  sleep 2
done
"${device[@]}" shell input keyevent KEYCODE_WAKEUP
"${device[@]}" shell wm dismiss-keyguard
"${device[@]}" install --no-streaming -r --abi arm64-v8a "$apk" 2>&1 | tee "$out/install.txt"
"${device[@]}" install --no-streaming -r "$driver" 2>&1 | tee "$out/driver.txt"
"${device[@]}" shell dumpsys package jp.local.bokashi | grep -E 'primaryCpuAbi=|secondaryCpuAbi=|versionName=' | tee "$out/package.txt"
grep -Fq 'primaryCpuAbi=arm64-v8a' "$out/package.txt"
path=$("${device[@]}" shell pm path jp.local.bokashi | sed -n 's/^package://p' | tr -d '\r')
expected=$(python3 - "$apk" <<'PYCODE'
import hashlib, sys
with open(sys.argv[1], "rb") as stream:
    print(hashlib.sha256(stream.read()).hexdigest())
PYCODE
)
actual=$("${device[@]}" shell sha256sum "$path" | cut -d' ' -f1)
echo "Installed package SHA-256 $actual; expected $expected"
[[ "$expected" == "$actual" ]]
"${device[@]}" shell dumpsys connectivity | grep -Fi 'Active default network: none' | tee "$out/offline.txt"
id="arm64-$(date +%s)"
"${device[@]}" shell am instrument --abi arm64-v8a -w -r -e class jp.local.bokashi.DetectionTest,jp.local.bokashi.MultipleTracksTest,jp.local.bokashi.InitialFacesTest \
  -e evidenceRun "$id" jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee "$out/instrumentation.txt"
if ! grep -Eq '^OK \(5 tests\)' "$out/instrumentation.txt"; then
  # Capture the ABI, native instruction or Java exception if the translation runtime exits.
  "${device[@]}" logcat -b crash -d -t 300 | tee "$out/crash.txt"
  "${device[@]}" shell dumpsys activity exit-info jp.local.bokashi | head -90 | tee "$out/exit-info.txt" || true
  exit 1
fi
"${device[@]}" pull "/sdcard/Download/BokashiTests/$id/." "$out/"
python3 tools/audit_initial_faces.py "$out" > "$out/initial-audit.json"
python3 - "$abis" "$page" "$actual" "$variant" > "$out/result.json" <<'PY'
import json,sys
print(json.dumps(dict(status="passed", advertised_abis=sys.argv[1].split(","), page_size=int(sys.argv[2]),
                      installed_arm64_only_apk_sha256=sys.argv[3], build_type=sys.argv[4], cases=5,
                      offline=True, independent_frame_and_audio_check=True), indent=2))
PY
cat "$out/result.json"
