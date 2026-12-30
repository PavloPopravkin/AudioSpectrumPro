#!/usr/bin/env bash
# walk.sh <api> <device>: start an emulator, install the debug build, open every line of android/walk.txt and take a picture.
# A line is: name|arguments of "am start"|seconds to wait. Pictures and the log go to walk/. Fails when the app crashes.
# After that the tests of every feature with a folder src/androidTest run on the same emulator.
set -euo pipefail
cd "$(dirname "$0")/../.."
api=$1 device=$2 out=$PWD/walk; mkdir -p "$out"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH" ANDROID_AVD_HOME="$HOME/.android/avd"
apk=$(ls android/app/build/outputs/apk/debug/*.apk | head -1)
app=$("$ANDROID_HOME/build-tools/37.0.0/aapt2" dump packagename "$apk")

mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd -n walk -k "system-images;android-$api;google_apis;x86_64" -d "$device" > /dev/null
emulator -avd walk -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect -memory 3072 > "$out/emulator.log" 2>&1 &
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done'
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $scale 0; done
adb install -r -g "$apk"
adb logcat -c || true   # Android 8 refuses to clear the main buffer; the check below reads only this app

while IFS='|' read -r name args wait; do
  case "$name" in ''|'#'*) continue ;; esac
  adb shell am force-stop "$app" < /dev/null   # or it reads the rest of the lines
  # shellcheck disable=SC2086 -- the arguments are meant to split
  adb shell am start -W -n "$app/.MainActivity" $args < /dev/null > /dev/null
  sleep "${wait:-3}"
  adb exec-out screencap -p < /dev/null > "$out/$name.png"
  echo "$name"
done < android/walk.txt

adb logcat -d > "$out/logcat.txt"
if grep -E "Process: $app,|ANR in $app|>>> $app <<<" "$out/logcat.txt"; then
  grep -B 1 -A 25 "Process: $app," "$out/logcat.txt" | head -60; exit 1
fi

tests=()
for folder in android/feature/*/src/androidTest; do
  [ -d "$folder" ] && tests+=(":feature:$(basename "${folder%/src/androidTest}"):connectedDebugAndroidTest")
done
[ ${#tests[@]} -eq 0 ] && exit 0
status=0
(cd android && ./gradlew --continue --console=plain "${tests[@]}") || status=$?
for results in android/feature/*/build/outputs/androidTest-results; do
  [ -d "$results" ] && cp -r "$results" "$out/tests-$(basename "${results%/build/outputs/androidTest-results}")"
done
exit $status
