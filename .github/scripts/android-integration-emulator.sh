#!/usr/bin/env bash
set -euo pipefail

case "${1:-validate}" in
  snapshot|validate) ;;
  *) exit 2 ;;
esac

adb start-server

start_emulator() {
  emulator -avd "$AVD_NAME" -port 5554 -no-window -no-audio -no-boot-anim \
    -no-snapshot-save -gpu swiftshader_indirect "$@" \
    > "$RUNNER_TEMP/emulator.log" 2>&1 &
  pid=$!
}

stop_emulator() {
  if kill -0 "$pid" 2>/dev/null; then
    timeout 15 adb emu kill >/dev/null 2>&1 || kill "$pid" 2>/dev/null || true
    local deadline=$((SECONDS + 90))
    while kill -0 "$pid" 2>/dev/null; do
      if (( SECONDS >= deadline )); then
        kill "$pid" 2>/dev/null || true
        break
      fi
      sleep 1
    done
  fi
  wait "$pid" 2>/dev/null || true
}

wait_for_boot() {
  local deadline=$((SECONDS + 300))
  while :; do
    if ! kill -0 "$pid" 2>/dev/null; then
      echo "Android Emulator exited before boot completed" >&2
      return 1
    fi
    if [[ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] &&
       timeout 5 adb shell cmd package list packages >/dev/null 2>&1; then
      return 0
    fi
    if (( SECONDS >= deadline )); then
      echo "Android boot timed out" >&2
      return 124
    fi
    sleep 2
  done
}

start_emulator
trap 'rc=$?; if [ "$rc" -ne 0 ]; then adb logcat -d -s DevBinIntegration:I AndroidRuntime:E || true; cat "$RUNNER_TEMP/emulator.log" || true; fi; stop_emulator; exit "$rc"' EXIT

if ! wait_for_boot; then
  if [[ "${1:-validate}" == snapshot ]]; then
    echo "ready=false" >> "$GITHUB_OUTPUT"
    exit 0
  fi
  cat "$RUNNER_TEMP/emulator.log"
  stop_emulator
  echo "Retrying with a cold boot"
  start_emulator -no-snapshot-load
  wait_for_boot
fi

ensure_selinux_enforcing() {
  local mode
  mode=$(adb shell getenforce | tr -d '\r')
  if [[ "$mode" == Permissive ]]; then
    adb root
    timeout 30 adb wait-for-device
    adb shell setenforce 1
    adb unroot
    timeout 30 adb wait-for-device
  fi
  mode=$(adb shell getenforce | tr -d '\r')
  echo "SELinux: $mode"
  if [[ "$mode" != Enforcing ]]; then
    echo "SELinux must be enforcing" >&2
    return 1
  fi
  local uid
  uid=$(adb shell id -u | tr -d '\r')
  if [[ "$uid" == 0 ]]; then
    adb unroot
    timeout 30 adb wait-for-device
    test "$(adb shell id -u | tr -d '\r')" = 2000
  fi
}

ensure_selinux_enforcing

if [[ "${1:-validate}" == snapshot ]]; then
  adb shell sync
  result=$(timeout 120 adb emu avd snapshot save default_boot) || result=""
  printf '%s\n' "$result"
  stop_emulator
  if [[ "$result" != *KO* && "$result" == *OK* &&
        -s "$ANDROID_AVD_HOME/$AVD_NAME.avd/snapshots/default_boot/snapshot.pb" ]]; then
    echo "ready=true" >> "$GITHUB_OUTPUT"
  else
    echo "ready=false" >> "$GITHUB_OUTPUT"
  fi
  exit 0
fi

deadline=$((SECONDS + 45))
while (( SECONDS < deadline )); do
  if timeout 5 adb shell 'ping -c 1 -W 1 github.com' 2>&1 | grep -q '^PING github.com'; then
    break
  fi
  sleep 2
done

app=app/build/outputs/apk/debug/app-debug.apk
tests=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
build_tools="$ANDROID_HOME/build-tools/36.0.0"
package_id() {
  "$build_tools/aapt" dump badging "$1" | sed -n "s/^package: name='\([^']*\)'.*/\1/p"
}
app_id=$(package_id "$app")
test_id=$(package_id "$tests")
test -n "$app_id"
test -n "$test_id"

adb install "$app"
adb install -t "$tests"
adb logcat -c
adb shell am instrument -w -r -e class com.example.LuminaIntegrationTest \
  "$test_id/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tee "$RUNNER_TEMP/instrumentation.txt"
grep -Eq '^OK \(1 test\)$' "$RUNNER_TEMP/instrumentation.txt"
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED' "$RUNNER_TEMP/instrumentation.txt"; then
  exit 1
fi

adb exec-out run-as "$app_id" cat \
  files/devbin_workspace/projects/LuminaIntegration/app/build/outputs/apk/debug/app-debug.apk \
  > "$RUNNER_TEMP/template-debug.apk"
test -s "$RUNNER_TEMP/template-debug.apk"
"$build_tools/apksigner" verify --verbose "$RUNNER_TEMP/template-debug.apk"
test "$(package_id "$RUNNER_TEMP/template-debug.apk")" = com.devbin.integration
ensure_selinux_enforcing
echo "Verified APK built inside DevBin"
