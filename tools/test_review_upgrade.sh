#!/usr/bin/env bash
# Run on a dedicated emulator containing a clean, older signed video build.
set -euo pipefail
cd "$(dirname "$0")/.."
device=(adb -s "${ANDROID_SERIAL:?Set ANDROID_SERIAL to a dedicated emulator}")
old=${BOKASHI_PREVIOUS_APK:?Supply the expected installed APK}
new=${BOKASHI_UPGRADE_APK:?Supply the signed APK carrying the new review rules}
driver=${BOKASHI_SIGNED_TEST_APK:?Supply the matching instrumentation APK signed by the same key}
out="${1:-build/review-upgrade}"
mkdir -p "$out"
if [[ "$("${device[@]}" shell getprop ro.boot.qemu | tr -d '\r')" != 1 ]]; then
  [[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
fi
installed_hash() {
  local installed
  installed=$("${device[@]}" shell pm path jp.local.bokashi | sed -n 's/^package://p' | tr -d '\r')
  "${device[@]}" shell sha256sum "$installed" | cut -d' ' -f1
}
installation() {
  "${device[@]}" shell dumpsys package jp.local.bokashi | sed -n 's/^[[:space:]]*firstInstallTime=//p' | head -1
}
old_sha=$(sha256sum "$old" | cut -d' ' -f1)
[[ "$(installed_hash)" == "$old_sha" ]]
first=$(installation)
sdk=$("${device[@]}" shell getprop ro.build.version.sdk | tr -d '\r')
# This scenario starts a foreground job on the previous app, then observes it after updating.
if (( sdk >= 33 )); then
  "${device[@]}" shell pm grant jp.local.bokashi android.permission.POST_NOTIFICATIONS
fi
[[ -n "$first" ]]
"${device[@]}" install --no-streaming -r "$driver" > "$out/install-test.txt"
"${device[@]}" shell input keyevent KEYCODE_WAKEUP
"${device[@]}" shell wm dismiss-keyguard
scenario=${BOKASHI_UPGRADE_SCENARIO:-initial}
[[ "$scenario" == initial || "$scenario" == tracking || "$scenario" == wide-pose ]]
stage() {
  "${device[@]}" shell am instrument -w -r -e exerciseReviewUpgrade "$1" \
    -e upgradeScenario "$scenario" -e class jp.local.bokashi.ReviewUpgradeTest#reopenAProjectAcrossAnInstalledUpdate \
    jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner > "$out/$1.txt"
  if ! grep -Eq '^OK \(1 test\)' "$out/$1.txt"; then
    cat "$out/$1.txt"
    "${device[@]}" shell dumpsys activity activities | grep -m1 'mResumedActivity\|topResumedActivity' || true
    return 1
  fi
}
stage prepare
"${device[@]}" install --no-streaming -r "$new" > "$out/install-update.txt"
new_sha=$(sha256sum "$new" | cut -d' ' -f1)
[[ "$(installed_hash)" == "$new_sha" && "$(installation)" == "$first" ]]
stage recover
python3 - "$old_sha" "$new_sha" "$scenario" > "$out/result.json" <<'PY'
import json, sys
details = (dict(old_auto_plan_invalidated=True, first_three_frames_reviewed_after_analysis=True)
           if sys.argv[3] != "tracking" else dict(old_smart_tracking_plan_invalidated=True,
                                                  crossing_frames_12_and_13_reviewed_after_analysis=True))
print(json.dumps(dict(prior_apk_sha256=sys.argv[1], updated_apk_sha256=sys.argv[2],
                      scenario=sys.argv[3], first_install_time_unchanged=True, saved_project_id_preserved=True,
                      manual_anchor_preserved=True, **details), indent=2))
PY
