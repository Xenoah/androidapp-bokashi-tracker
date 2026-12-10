#!/usr/bin/env bash
# Run on a dedicated, unlocked AOSP emulator with the system file picker.
set -euo pipefail
cd "${BOKASHI_TEST_PROJECT:-$(dirname "$0")/..}"
device=${ANDROID_SERIAL:?Set ANDROID_SERIAL to the emulator serial from adb devices}
device_adb=(adb -s "$device")
test_dir=${1:-build/device-evidence}
mkdir -p "$test_dir/screenshots"
# Android 10 reports the legacy property; modern emulator images set ro.boot.qemu.
boot_qemu="$("${device_adb[@]}" shell getprop ro.boot.qemu | tr -d '\r')"
kernel_qemu="$("${device_adb[@]}" shell getprop ro.kernel.qemu | tr -d '\r')"
[[ "$boot_qemu" == 1 || "$kernel_qemu" == 1 ]] || { echo '専用エミュレータで実行してください。'; exit 2; }
app_apk=app/build/outputs/apk/debug/app-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
if [[ -n ${BOKASHI_SIGNED_TEST_APK:-} ]]; then
  : "${BOKASHI_TEST_RELEASE_APK:?Supply the matching signed production APK}"
  test_apk="$BOKASHI_SIGNED_TEST_APK"
else
  ./gradlew -PtargetAbi=x86_64 testDebugUnitTest assembleDebug assembleDebugAndroidTest
fi
if [[ -n ${BOKASHI_TEST_RELEASE_APK:-} ]]; then
  app_apk="$BOKASHI_TEST_RELEASE_APK"
  signer="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?}}/build-tools/35.0.0/apksigner"
  if [[ -z ${BOKASHI_SIGNED_TEST_APK:-} ]]; then
    : "${BOKASHI_KEYSTORE:?Use the private signing key for the selected release APK}"
    : "${BOKASHI_KEY_PASSWORD:?Set the signing password}"
    private_dir="$(mktemp -d)"
    trap 'rm -rf "$private_dir"' EXIT
    "$signer" sign --ks "$BOKASHI_KEYSTORE" --ks-key-alias bokashi \
      --ks-pass env:BOKASHI_KEY_PASSWORD --key-pass env:BOKASHI_KEY_PASSWORD \
      --out "$private_dir/test.apk" "$test_apk"
    test_apk="$private_dir/test.apk"
  fi
  app_signature="$("$signer" verify --print-certs "$app_apk" | grep 'certificate SHA-256 digest')"
  test_signature="$("$signer" verify --print-certs "$test_apk" | grep 'certificate SHA-256 digest')"
  [[ -n "$app_signature" && "$app_signature" == "$test_signature" ]]
fi
previous_packages=$("${device_adb[@]}" shell pm list packages jp.local.bokashi | tr -d '\r')
"${device_adb[@]}" shell input keyevent KEYCODE_WAKEUP
"${device_adb[@]}" shell wm dismiss-keyguard
sdk="$("${device_adb[@]}" shell getprop ro.build.version.sdk | tr -d '\r')"
if (( sdk >= 30 )); then "${device_adb[@]}" shell cmd connectivity airplane-mode enable; fi
"${device_adb[@]}" shell svc wifi disable
# Wi-Fi-only images have no telephony service. Verify the actual network state below.
if "${device_adb[@]}" shell service check phone | grep -q 'phone: found'; then
  "${device_adb[@]}" shell svc data disable
fi
# ConnectivityService can publish its new default after the radio command returns.
network_deadline=$((SECONDS + 45))
while ! "${device_adb[@]}" shell dumpsys connectivity | grep -Fi 'Active default network: none' > /dev/null; do
  if (( SECONDS >= network_deadline )); then break; fi
  sleep 2
done
{
  sha256sum "$app_apk"
  "${device_adb[@]}" shell getprop ro.build.fingerprint
  "${device_adb[@]}" shell getprop ro.product.cpu.abi
  "${device_adb[@]}" shell getconf PAGE_SIZE
  echo "API $sdk"
  echo "ro.boot.qemu=$boot_qemu ro.kernel.qemu=$kernel_qemu"
  "${device_adb[@]}" shell dumpsys connectivity | grep 'Active default network'
} > "$test_dir/environment.txt"
grep -qi 'Active default network: none' "$test_dir/environment.txt" || {
  cat "$test_dir/environment.txt"
  echo '端末がオフラインになってから実行してください。'; exit 2;
}
# Disconnect before installing either APK, including the first run on a fresh CI guest.
"${device_adb[@]}" install --no-streaming -r "$app_apk"
"${device_adb[@]}" install --no-streaming -r "$test_apk"
installed=$("${device_adb[@]}" shell pm path jp.local.bokashi | sed -n 's/^package://p' | tr -d '\r')
actual=$("${device_adb[@]}" shell sha256sum "$installed" | cut -d' ' -f1)
expected=$(sha256sum "$app_apk" | cut -d' ' -f1)
[[ "$expected" == "$actual" ]]
{
  echo "installed_apk_sha256=$actual"
  echo "offline_before_install=true"
  if grep -Fxq 'package:jp.local.bokashi' <<< "$previous_packages"; then
    echo "previously_installed=true"
  else
    echo "previously_installed=false"
  fi
} >> "$test_dir/environment.txt"
# The instrumentation publishes only synthetic fixtures in this emulator's Downloads.
run_id="run-$(date +%s)-$$"
printf '%s\n' "$run_id" > "$test_dir/evidence-run.txt"
runner_status=0
"${device_adb[@]}" shell am instrument -w -r -e notClass jp.local.bokashi.ProcessLossTest,jp.local.bokashi.ReviewUpgradeTest#reopenAProjectAcrossAnInstalledUpdate -e exerciseSystemTimeout true -e captureNotification true -e exerciseScreenOff true -e evidenceRun "$run_id" jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner | tee "$test_dir/android-test.txt" || runner_status=$?
python3 tools/summarize_tests.py "$test_dir/android-test.txt" > "$test_dir/test-summary.json"
if ((runner_status != 0)) || ! grep -Eq '^OK \([0-9]+ tests\)' "$test_dir/android-test.txt"; then
  # Keep already captured synthetic screens and media when a later case fails.
  if "${device_adb[@]}" shell test -d "/sdcard/Download/BokashiTests/$run_id"; then
    mkdir -p "$test_dir/partial"
    "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/." "$test_dir/partial/" || true
    # Keep independent decoder results even when a different test prevented the full run.
    if [[ -s "$test_dir/partial/sdr-charts.json" ]]; then
      python3 tools/audit_sdr.py "$test_dir/partial" | tee "$test_dir/sdr-audit.json" || true
    fi
    if [[ -s "$test_dir/partial/baked-review.json" ]]; then
      python3 tools/audit_baked_review.py "$test_dir/partial" | tee "$test_dir/baked-review-audit.json" || true
    fi
  fi
  exit 1
fi
for screen in home photo photo-result track review playback result; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$screen.png" "$test_dir/screenshots/$screen.png"
done
# Fast encoders may finish before UiAutomator sees a progress screen.
for optional_screen in crossing-lost crossing-anchor minimum-review initial-review review-baked review-sdr overlap-edit export notification export-progress review-trim review-mirror; do
  if "${device_adb[@]}" shell test -f "/sdcard/Download/BokashiTests/$run_id/$optional_screen.png"; then
    "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$optional_screen.png" "$test_dir/screenshots/$optional_screen.png"
  fi
done
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/camera-export.mp4" "$test_dir/camera-export.mp4"
python3 tools/audit_movie.py "$test_dir/camera-export.mp4" | tee "$test_dir/frame-audit.json"
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/dual-audio-export.mp4" "$test_dir/dual-audio-export.mp4"
python3 tools/audit_movie.py --audio app/src/androidTest/assets/dual-audio.mp4 "$test_dir/dual-audio-export.mp4" | tee "$test_dir/audio-audit.json"
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/trimmed-audio-export.mp4" "$test_dir/trimmed-audio-export.mp4"
python3 tools/audit_movie.py --trim app/src/androidTest/assets/trimmed-audio.mp4 "$test_dir/trimmed-audio-export.mp4" | tee "$test_dir/trim-audit.json"
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/trimmed-video-export.mp4" "$test_dir/trimmed-video-export.mp4"
python3 tools/audit_movie.py --video-edit app/src/androidTest/assets/trimmed-timeline.mp4 "$test_dir/trimmed-video-export.mp4" | tee "$test_dir/video-edit-audit.json"
for evidence in small-subjects.json screen-off.json screen-off-export.mp4 continuous-trim.json; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$evidence" "$test_dir/$evidence"
done
python3 tools/audit_movie.py --full-hd app/src/androidTest/assets/camera-1080.mp4 "$test_dir/screen-off-export.mp4" | tee "$test_dir/full-hd-audit.json"
for evidence in video-orientations.json mirror-90-export.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$evidence" "$test_dir/$evidence"
done
python3 tools/audit_movie.py --mirror app/src/androidTest/assets/orientation-chart.mp4 "$test_dir/mirror-90-export.mp4" | tee "$test_dir/mirror-audit.json"
for evidence in platform-evaluation.json platform-tracking.json platform-bag-export.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$evidence" "$test_dir/$evidence"
done
python3 tools/audit_movie.py --bag app/src/androidTest/assets/platform-bag.mp4 "$test_dir/platform-bag-export.mp4" "$test_dir/platform-tracking.json" | tee "$test_dir/platform-bag-audit.json"
for evidence in large-photo.json large-export.png large-file.json large-file-export.png; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$evidence" "$test_dir/$evidence"
done
python3 tools/audit_large_photo.py app/src/androidTest/assets/large-chart.jpg "$test_dir/large-export.png" "$test_dir/large-photo.json" | tee "$test_dir/large-photo-audit.json"
python3 tools/audit_large_photo.py app/src/androidTest/assets/large-chart.jpg "$test_dir/large-file-export.png" "$test_dir/large-file.json" | tee "$test_dir/large-file-audit.json"
for evidence in long-track.json long-export.json long-export.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$evidence" "$test_dir/$evidence"
done
python3 tools/audit_long_movie.py app/src/androidTest/assets/long-camera.mp4 "$test_dir/long-export.mp4" "$test_dir/long-track.json" | tee "$test_dir/long-audit.json"
bash tools/test_process_loss.sh "$test_dir/process-loss"
mkdir -p "$test_dir/colors"
for chart in 601-full 601-limited 709-full 709-limited; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/chart-$chart-export.mp4" "$test_dir/colors/chart-$chart-export.mp4"
done
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/sdr-charts.json" "$test_dir/colors/sdr-charts.json"
python3 tools/audit_sdr.py "$test_dir/colors" | tee "$test_dir/sdr-audit.json"
mkdir -p "$test_dir/minimum-faces"
for file in minimum-faces.json minimum-faces-covered.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/minimum-faces/$file"
done
python3 tools/audit_initial_faces.py --minimum "$test_dir/minimum-faces" | tee "$test_dir/minimum-faces-audit.json"
mkdir -p "$test_dir/initial-faces"
for file in initial-faces.json initial-faces-covered.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/initial-faces/$file"
done
python3 tools/audit_initial_faces.py "$test_dir/initial-faces" | tee "$test_dir/initial-faces-audit.json"
mkdir -p "$test_dir/face-dropout"
for file in face-dropout.json face-dropout-export.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/face-dropout/$file"
done
python3 tools/audit_face_dropout.py "$test_dir/face-dropout" | tee "$test_dir/face-dropout-audit.json"
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/private-preview.json" "$test_dir/private-preview.json"
"${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/sdr-review.json" "$test_dir/sdr-review.json"
mkdir -p "$test_dir/baked-review"
for file in baked-review.json baked-review-frame.png baked-review-export.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/baked-review/$file"
done
python3 tools/audit_baked_review.py "$test_dir/baked-review" | tee "$test_dir/baked-review-audit.json"

mkdir -p "$test_dir/crossing"
for file in crossing.json crossing-smart.mp4 crossing-light.mp4 crossing-corrected.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/crossing/$file"
done
python3 tools/audit_crossing.py "$test_dir/crossing" | tee "$test_dir/crossing-audit.json"

mkdir -p "$test_dir/profile-photo"
for file in profile-photo.json profile-face.png profile-person.png mirror-profile-photo.json mirror-profile-face.png mirror-profile-person.png; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/profile-photo/$file"
done
python3 tools/audit_profile_photo.py "$test_dir/profile-photo" | tee "$test_dir/profile-photo-audit.json"
python3 tools/audit_profile_photo.py --mirrored "$test_dir/profile-photo" | tee "$test_dir/mirror-profile-audit.json"

for file in shared-photo.json shared-video.json picked-camera-export.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/$file"
done
for file in sharesheet-photo.png sharesheet-video.png shared-photo-editor.png shared-video-review.png; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/screenshots/$file"
done
python3 tools/audit_movie.py "$test_dir/picked-camera-export.mp4" | tee "$test_dir/picked-frame-audit.json"
mkdir -p "$test_dir/reentry"
for file in reentry.json reentry-ai.mp4 reentry-classic.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/reentry/$file"
done
python3 tools/audit_edge_reentry.py "$test_dir/reentry" | tee "$test_dir/reentry-audit.json"

for file in auto-face-home.png auto-face-editor.png auto-face-video.png auto-face-output.png auto-face-pixels.json picked-auto-faces.mp4; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/$file"
done
python3 tools/audit_initial_faces.py --saved-file "$test_dir/picked-auto-faces.mp4" | tee "$test_dir/picked-auto-faces-audit.json"

mkdir -p "$test_dir/intervals"
for file in interval-both-directions.mp4 interval-both-directions.json interval-occlusion.mp4 interval-occlusion.json interval-both-directions-timeline.png interval-both-directions-proposal.png interval-occlusion-unresolved.png; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/intervals/$file"
done
python3 tools/audit_interval.py "$test_dir/intervals" | tee "$test_dir/interval-audit.json"

mkdir -p "$test_dir/turnaround"
for file in turnaround-frames.json turn-replacement.json turnaround-saved.mp4 turnaround-setting.png turnaround-rear-preview.png; do
  "${device_adb[@]}" pull "/sdcard/Download/BokashiTests/$run_id/$file" "$test_dir/turnaround/$file"
done
python3 tools/audit_turnaround.py "$test_dir/turnaround" | tee "$test_dir/turnaround-audit.json"
