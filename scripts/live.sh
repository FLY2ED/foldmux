#!/usr/bin/env bash
# 소스가 바뀌면 연결된 기기에 다시 설치하고 앱을 띄운다.
# 사용: adb connect <ip:port> 후 scripts/live.sh (연결된 기기 하나에 설치)
set -u
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?JAVA_HOME을 JDK 17 경로로 지정하세요}"
: "${ANDROID_HOME:?ANDROID_HOME을 Android SDK 경로로 지정하세요}"
ADB="$ANDROID_HOME/platform-tools/adb"
APP="io.github.fly2ed.foldmux/.MainActivity"
mark="$(mktemp)"

deploy() {
  local t0=$SECONDS
  if ! "$ADB" get-state >/dev/null 2>&1; then
    echo "[$(date +%T)] 기기 연결이 끊겼어요. adb connect <ip:port> 하면 다음 저장 때 반영돼요"
    return
  fi
  if ./gradlew -q :app:installDev; then
    "$ADB" shell am start -n "$APP" >/dev/null
    echo "[$(date +%T)] 반영 완료 ($((SECONDS - t0))초)"
  else
    echo "[$(date +%T)] 빌드 실패"
  fi
}

"$ADB" get-state >/dev/null 2>&1 || echo "기기가 연결되지 않았어요: adb connect <ip:port>"
deploy
while true; do
  sleep 1
  changed=$(find app/src/main gradle app/build.gradle.kts -type f -newer "$mark" -print -quit 2>/dev/null)
  if [ -n "$changed" ]; then
    sleep 0.5
    touch "$mark"
    echo "[$(date +%T)] 바뀜: $changed"
    deploy
  fi
done
