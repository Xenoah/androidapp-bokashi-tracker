#!/usr/bin/env bash
# Restart an actual in-flight synthetic export on a dedicated test emulator.
set -euo pipefail
cd "$(dirname "$0")/.."
serial=${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated emulator}
out=${1:-build/process-recovery}
mkdir -p "$out"
adb_device=(adb -s "$serial")
[[ "$("${adb_device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
runner=jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner
case_name=jp.local.bokashi.ProcessLossTest
run="loss-$(date +%s)-$$"
"${adb_device[@]}" shell input keyevent KEYCODE_WAKEUP
"${adb_device[@]}" shell wm dismiss-keyguard
"${adb_device[@]}" shell am instrument -w -r -e exerciseProcessLoss prepare \
  -e class "$case_name#startActualExportAndWaitForHostProcessStop" "$runner" > "$out/before-stop.txt" &
driver=$!
# Do not touch the app until its test has confirmed a partially encoded, hidden MediaStore row.
for ((i=0; i<600; i++)); do
  if grep -q '^INSTRUMENTATION_STATUS_CODE: 2' "$out/before-stop.txt"; then break; fi
  if ! kill -0 "$driver" 2>/dev/null; then cat "$out/before-stop.txt"; exit 1; fi
  sleep 1
done
get_status() { sed -n "s/^INSTRUMENTATION_STATUS: $1=//p" "$out/before-stop.txt" | tail -1 | tr -d '\r'; }
pending=$(get_status pendingOutput)
project=$(get_status projectBeforeStop)
[[ "$pending" =~ ^content://media/(external|external_primary)/video/media/[0-9]+$ && "$project" =~ ^[a-f0-9-]{36}$ ]]
"${adb_device[@]}" shell am force-stop jp.local.bokashi
wait "$driver" || true
"${adb_device[@]}" shell am instrument -w -r -e exerciseProcessLoss recover -e pendingOutput "$pending" \
  -e projectBeforeStop "$project" -e evidenceRun "$run" \
  -e class "$case_name#reopenTheSavedEditAndRetryAfterARealProcessStop" "$runner" > "$out/after-restart.txt"
grep -Eq '^OK \(1 test\)' "$out/after-restart.txt"
for asset in process-loss.json recovered-export.mp4; do
  "${adb_device[@]}" pull "/sdcard/Download/BokashiTests/$run/$asset" "$out/$asset"
done
python3 tools/audit_movie.py --full-hd app/src/androidTest/assets/camera-1080.mp4 "$out/recovered-export.mp4" | tee "$out/frame-audit.json"
