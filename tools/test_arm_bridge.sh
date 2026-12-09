#!/usr/bin/env bash
# Exercise ARM-only OpenCV code on a dedicated Android system that advertises the ARM64 bridge.
set -euo pipefail
cd "$(dirname "$0")/.."
out=${1:-build/device-evidence/arm64}
device=(adb -s "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated test emulator}")
mkdir -p "$out"
abis=$("${device[@]}" shell getprop ro.product.cpu.abilist | tr -d '\r')
echo "Emulator ABIs: $abis"
page=$("${device[@]}" shell getconf PAGE_SIZE | tr -d '\r')
if [[ ",$abis," != *,arm64-v8a,* ]]; then
  python3 - "$abis" "$page" > "$out/result.json" <<'PY'
import json,sys
print(json.dumps(dict(status="unavailable", advertised_abis=sys.argv[1].split(","), page_size=int(sys.argv[2])), indent=2))
PY
  cat "$out/result.json"
  exit 0
fi
if [[ -n ${BOKASHI_TEST_ARM64_APK:-} ]]; then
  apk="$BOKASHI_TEST_ARM64_APK"
  variant=release
else
  ./gradlew -PtargetAbi=arm64-v8a assembleDebug
  apk=app/build/outputs/apk/debug/app-debug.apk
  variant=debug
fi
python3 - "$apk" <<'PY'
import sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert {p.split("/")[1] for p in z.namelist() if p.startswith("lib/") and p.endswith(".so")} == {"arm64-v8a"}
PY
# The preceding ordinary run has installed the matching instrumentation APK.
"${device[@]}" install --no-streaming -r --abi arm64-v8a "$apk" 2>&1 | tee "$out/install.txt"
"${device[@]}" shell dumpsys package jp.local.bokashi | grep -E 'primaryCpuAbi=|secondaryCpuAbi=|versionName=' | tee "$out/package.txt"
grep -Fq 'primaryCpuAbi=arm64-v8a' "$out/package.txt"
path=$("${device[@]}" shell pm path jp.local.bokashi | sed -n 's/^package://p' | tr -d '\r')
expected=$(sha256sum "$apk" | cut -d' ' -f1)
actual=$("${device[@]}" shell sha256sum "$path" | cut -d' ' -f1)
echo "Installed package SHA-256 $actual; expected $expected"
[[ "$expected" == "$actual" ]]
"${device[@]}" shell dumpsys connectivity | grep -Fi 'Active default network: none' | tee "$out/offline.txt"
id="arm64-$(date +%s)"
"${device[@]}" shell am instrument --abi arm64-v8a -w -r -e class jp.local.bokashi.DetectionTest,jp.local.bokashi.MultipleTracksTest,jp.local.bokashi.InitialFacesTest \
  -e evidenceRun "$id" jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee "$out/instrumentation.txt"
grep -Eq '^OK \(5 tests\)' "$out/instrumentation.txt"
"${device[@]}" pull "/sdcard/Download/BokashiTests/$id/." "$out/"
python3 tools/audit_initial_faces.py "$out" > "$out/initial-audit.json"
python3 - "$abis" "$page" "$actual" "$variant" > "$out/result.json" <<'PY'
import json,sys
print(json.dumps(dict(status="passed", advertised_abis=sys.argv[1].split(","), page_size=int(sys.argv[2]),
                      installed_arm64_only_apk_sha256=sys.argv[3], build_type=sys.argv[4], cases=5,
                      offline=True, independent_frame_and_audio_check=True), indent=2))
PY
cat "$out/result.json"
