#!/usr/bin/env bash
# Build the signed phone and universal APKs and check that they use the same signer.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${BOKASHI_KEYSTORE:?Set the path to the private release keystore}"
: "${BOKASHI_KEY_PASSWORD:?Set the keystore password}"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
tools="$sdk/build-tools/35.0.0"
dest="${1:-build/distribution}"
mkdir -p "$dest"
dest="$(cd "$dest" && pwd)"
stage="$(mktemp -d "$dest/.pack.XXXXXX")"
trap 'rm -rf "$stage"' EXIT
signer=""
revision=""
if [[ -n ${BOKASHI_RELEASE_REF:-} ]]; then
  revision="$(git rev-parse --verify --end-of-options "$BOKASHI_RELEASE_REF^{commit}")"
  [[ "$(git rev-parse HEAD)" == "$revision" && -z "$(git status --porcelain)" ]] || {
    echo "指定した配布版のコミットを、変更のない作業ツリーでビルドしてください。" >&2
    exit 1
  }
fi
for variant in arm64 universal; do
  gradle_args=()
  suffix=""
  if [[ "$variant" == arm64 ]]; then gradle_args+=(-PtargetAbi=arm64-v8a); suffix=-arm64; fi
  ./gradlew "${gradle_args[@]}" assembleRelease
  built=app/build/outputs/apk/release/app-release.apk
  version="$("$tools/aapt" dump badging "$built" | sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p")"
  [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
  apk="bokashi-$version$suffix.apk"
  cp "$built" "$stage/$apk"
  "$tools/aapt" dump permissions "$stage/$apk" > "$stage/$apk.permissions.txt"
  if grep -Eq "android.permission.(INTERNET|ACCESS_NETWORK_STATE|READ_EXTERNAL_STORAGE|READ_MEDIA_IMAGES|READ_MEDIA_VIDEO|MANAGE_EXTERNAL_STORAGE)'" "$stage/$apk.permissions.txt"; then
    echo "配布版に不要なネットワーク・ストレージ権限があります。" >&2
    exit 1
  fi
  "$tools/zipalign" -c -P 16 4 "$stage/$apk"
  python3 tools/verify_payload.py "$stage/$apk" "$variant" "$revision" > "$stage/$apk.payload.json"
  "$tools/apksigner" verify --verbose --print-certs "$stage/$apk" > "$stage/signature-full"
  grep -E 'Verified using v|certificate SHA-256 digest' "$stage/signature-full" > "$stage/$apk.signature.txt"
  digest="$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$stage/$apk.signature.txt")"
  [[ "$digest" =~ ^[a-f0-9]{64}$ && ( -z "$signer" || "$signer" == "$digest" ) ]]
  signer="$digest"
done
rm "$stage/signature-full"
(cd "$stage" && sha256sum -- *.apk > SHA256SUMS)
mv "$stage"/* "$dest"/
