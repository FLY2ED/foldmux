#!/usr/bin/env bash
# 서명한 릴리스 APK를 만든다. 키는 환경변수로만 받는다.
#   KEYSTORE_B64    keystore 파일을 base64로 바꾼 값
#   STORE_PASSWORD  keystore·키 비밀번호(같은 값), 키 별칭은 foldmux
# 결과: app/build/outputs/apk/release/foldmux-<버전>.apk
set -euo pipefail
cd "$(dirname "$0")/.."
: "${KEYSTORE_B64:?KEYSTORE_B64가 필요해요}" "${STORE_PASSWORD:?STORE_PASSWORD가 필요해요}"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp" keystore.properties' EXIT
printf '%s' "$KEYSTORE_B64" | base64 -d > "$tmp/release.jks"
printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=foldmux\nkeyPassword=%s\n' "$tmp/release.jks" "$STORE_PASSWORD" "$STORE_PASSWORD" > keystore.properties
./gradlew -q :app:testDebugUnitTest :app:assembleRelease
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
out=app/build/outputs/apk/release
mv "$out/app-release.apk" "$out/foldmux-$version.apk"
echo "$out/foldmux-$version.apk"
