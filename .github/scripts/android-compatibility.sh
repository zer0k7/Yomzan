#!/usr/bin/env bash
# This harness installs test packages and changes settings only on a fresh hosted AVD.
set -euo pipefail
[[ ${GITHUB_ACTIONS:-} == true && ${HOST_KIND:-} == github-hosted ]] || {
  echo "This script requires a GitHub-hosted runner." >&2
  exit 1
}
api=${ANDROID_IMAGE:?}
out=compatibility-results
mkdir -p "$out"
summary=$GITHUB_STEP_SUMMARY
echo "## Android image $api" >> "$summary"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
export ANDROID_SERIAL=emulator-5554
export ANDROID_AVD_HOME="$RUNNER_TEMP/yomzan-avds"
mkdir -p "$ANDROID_AVD_HOME"

fail() {
  echo "::error::$1"
  echo "**Incomplete** — $1" >> "$summary"
  exit 1
}

case "$api" in
  2[6-9]|3[0-7]) channel=0; platforms=("$api") ;;
  Dev) channel=3; platforms=(38 Dev) ;;
  *) fail "Unsupported Android image selector" ;;
esac

# Use the SDK's actual catalogue. Never pass a missing level by booting an older one.
sdkmanager --list --include_obsolete --channel="$channel" > "$RUNNER_TEMP/sdk-list.txt"
awk -F'|' '{gsub(/[[:space:]]/, "", $1); print $1}' "$RUNNER_TEMP/sdk-list.txt" > "$RUNNER_TEMP/packages.txt"
image=''
for platform in "${platforms[@]}"; do
  for abi in x86_64 x86; do
    for target in google_apis default; do
      candidate="system-images;android-$platform;$target;$abi"
      if grep -Fxq "$candidate" "$RUNNER_TEMP/packages.txt"; then
        image=$candidate
        break 3
      fi
    done
  done
done
[[ -n $image ]] || fail "No compatible Intel emulator image for $api in the Google SDK catalogue"
printf 'Selected `%s`\n\n' "$image" >> "$summary"
sdkmanager --channel=0 emulator platform-tools
sdkmanager --channel="$channel" "$image"
[[ -c /dev/kvm ]] || fail "KVM unavailable on this runner"
if [[ ! -w /dev/kvm ]]; then
  sudo chgrp "$(id -gn)" /dev/kvm
  sudo chmod g+rw /dev/kvm
fi
emulator -accel-check
echo no | avdmanager create avd --force --name yomzan --package "$image"
cat >> "$ANDROID_AVD_HOME/yomzan.avd/config.ini" <<'AVD'
hw.lcd.width=720
hw.lcd.height=1600
hw.lcd.density=320
hw.keyboard=yes
hw.ramSize=2048
hw.cpu.ncore=2
AVD

emulator -avd yomzan -port 5554 -no-window -no-snapshot -no-audio -no-boot-anim \
  -gpu swiftshader -accel on -camera-back none -camera-front none \
  > "$out/emulator.txt" 2>&1 &
emulator_pid=$!
trap 'kill "$emulator_pid" 2>/dev/null || true' EXIT
timeout 150 adb wait-for-device || fail "Emulator did not connect"
timeout 300 bash -c 'until [[ $(adb shell getprop sys.boot_completed | tr -d "\r") == 1 ]]; do sleep 3; done' ||
  fail "Emulator boot timed out"
prop() { adb shell getprop "$1" | tr -d '\r'; }
[[ $(prop ro.kernel.qemu) == 1 || $(prop ro.boot.qemu) == 1 ]] || fail "Expected a disposable emulator"
device_api=$(prop ro.build.version.sdk)
codename=$(prop ro.build.version.codename)
echo "Android $(prop ro.build.version.release), API $device_api ($codename), $(prop ro.product.cpu.abi)" |
  tee "$out/device.txt" >> "$summary"
if [[ $api == Dev ]]; then
  [[ $device_api == 38 || ( $codename == Dev && $device_api == 37 ) ]] ||
    fail "Android 18 image could not be verified"
else
  [[ $device_api == "$api" && $codename == REL ]] || fail "Unexpected Android version"
fi
adb shell input keyevent 82
# Isolate the app from live GitHub releases so a real update cannot cover the test UI.
adb shell svc wifi disable
adb shell svc data disable
adb install -t app/build/outputs/apk/debug/app-debug.apk
adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
app=io.yomzan.app
runner="$app.test/androidx.test.runner.AndroidJUnitRunner"
smoke="$app.compatibility.CompatibilityTest"
failures=0

# Run independent scenarios even when another test fails. Count actual instrumentation
# statuses, including assumption skips. A crashed or empty runner must fail the job.
run_suite() {
  local name=$1 log="$out/$1.txt" status=0 passed skipped failed started
  shift
  timeout 900 adb shell am instrument -w -r "$@" "$runner" > "$log" 2>&1 || status=$?
  read -r started passed skipped failed < <(awk '
    /^INSTRUMENTATION_STATUS_CODE:/ {
      code=$2+0
      if (code == 1) started++
      else if (code == 0) passed++
      else if (code == -3 || code == -4) skipped++
      else if (code < 0) failed++
    }
    END { print started+0, passed+0, skipped+0, failed+0 }
  ' "$log")
  echo "| $name | $passed | $skipped | $failed |" >> "$summary"
  if (( status != 0 || passed == 0 || failed > 0 || started > passed + skipped )) ||
      ! grep -Eq '^INSTRUMENTATION_CODE: -1[[:space:]]*$' "$log" ||
      grep -Eq '^(INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|FAILURES!!!|INSTRUMENTATION_RESULT: shortMsg=)' "$log"; then
    echo "::error::Incomplete or failed instrumentation in $name"
    tail -n 50 "$log"
    failures=1
  fi
}

profile() {
  local name=$1 pixels=$2 font=$3 motion=$4 access=$5 rotation=0
  if [[ $name == tablet ]]; then rotation=1; fi
  adb shell wm size "$pixels"
  adb shell wm density 320
  adb shell settings put system accelerometer_rotation 0
  adb shell settings put system user_rotation "$rotation"
  adb shell settings put system font_scale "$font"
  for setting in animator_duration_scale window_animation_scale transition_animation_scale; do
    adb shell settings put global "$setting" "$motion"
  done
  adb shell pm clear "$app" | grep -q Success
  adb shell appops set "$app" GET_USAGE_STATS "$access"
  sleep 2
  run_suite "$name" -e class "$smoke" -e yomzanProfile "$name" -e expectedFont "$font"
  local screens=(welcome)
  if [[ $access == allow ]]; then screens+=(timeline analytics data settings intelligence); else screens+=(permission); fi
  for screen in "${screens[@]}"; do
    if ! adb exec-out run-as "$app" cat "files/compat-$screen.png" > "$out/$name-$screen.png" ||
        ! file "$out/$name-$screen.png" | grep -q 'PNG image'; then
      echo "::error::Missing screenshot for $name / $screen"
      failures=1
    fi
  done
}

{
  echo
  echo '| Scenario | Passed | Skipped | Failed |'
  echo '| --- | ---: | ---: | ---: |'
} >> "$summary"
profile denied 720x1600 1.0 1 ignore
profile phone 720x1600 1.0 1 allow
# Component, database, permission and export tests use a standard phone configuration.
run_suite existing -e notClass "$smoke"
if [[ ${EXTRA_LAYOUTS:-false} == true ]]; then
  profile compact 640x1280 1.3 0 allow
  profile tablet 1200x1920 1.5 0 allow
fi
echo >> "$summary"
echo "Skipped checks may need prior usage or mobile traffic. These results cover emulators only." >> "$summary"
exit "$failures"
