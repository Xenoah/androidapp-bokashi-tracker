#!/usr/bin/env bash
# Verify a previously installed pair of release and instrumentation APKs on a disposable guest.
set -euo pipefail
cd "$(dirname "$0")/.."
serial=${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated Android 15+ emulator}
out=${1:?Supply a destination for the instrumented results and decoded movie}
mkdir -p "$out"
device=(adb -s "$serial")
[[ "$("${device[@]}" shell getprop ro.boot.qemu | tr -d '\r')" == 1 ]]
api=$("${device[@]}" shell getprop ro.build.version.sdk | tr -d '\r')
(( api >= 35 ))
"${device[@]}" shell dumpsys connectivity | grep -Fi 'Active default network: none' > "$out/offline.txt"
"${device[@]}" shell pm grant jp.local.bokashi android.permission.POST_NOTIFICATIONS
run="background-$(date +%s)"
classes=jp.local.bokashi.ScreenOffTest,jp.local.bokashi.TimeoutFlowTest
"${device[@]}" shell am instrument -w -r -e exerciseSystemTimeout true -e exerciseScreenOff true \
  -e evidenceRun "$run" -e class "$classes" jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner \
  | tee "$out/instrumentation.txt"
grep -Eq '^OK \(2 tests\)' "$out/instrumentation.txt"
python3 tools/summarize_tests.py "$out/instrumentation.txt" > "$out/summary.json"
python3 - "$out/summary.json" <<'PY'
import json, sys
from pathlib import Path
assert json.loads(Path(sys.argv[1]).read_text())['latest_counts'] == {'passed': 2}
PY
for name in screen-off.json screen-off-export.mp4; do
  "${device[@]}" pull "/sdcard/Download/BokashiTests/$run/$name" "$out/$name"
done
python3 tools/audit_movie.py --full-hd app/src/androidTest/assets/camera-1080.mp4 \
  "$out/screen-off-export.mp4" | tee "$out/screen-audit.json"
bash tools/test_process_loss.sh "$out/process-loss"
