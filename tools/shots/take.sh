#!/bin/bash
# take.sh DEVICE PART PARTS APP - screenshots of the demo states in every language, into raw/<device>/<language>/<name>.png.
# The languages are dealt out over PARTS runs. LIST: another list than <device>.txt.
# RUNTIME, IPHONE: another system or phone of the same picture size. Lines of <device>.txt: language<TAB>name<TAB>launch arguments.
set -uo pipefail
dev=$1 part=$2 parts=$3 app=$4 id=croscor.AudioSpectrumPro here=$(cd "$(dirname "$0")" && pwd)
case $dev in iphone) name="${IPHONE:-iPhone 18 Pro Max}" ;; ipad) name="iPad Pro 13-inch (M5)" ;; esac
d=$(xcrun simctl list devices "${RUNTIME:-iOS 27.2}" -j | python3 -c "
import json,sys
print([x['udid'] for r in json.load(sys.stdin)['devices'].values() for x in r if x['name']==sys.argv[1] and x.get('isAvailable')][0])" "$name") || exit 1
xcrun simctl bootstatus "$d" -b
xcrun simctl ui "$d" appearance dark; xcrun simctl ui "$d" content_size large
xcrun simctl status_bar "$d" override --time 9:41 --batteryState discharging --batteryLevel 100 --cellularBars 4 --wifiBars 3
xcrun simctl install "$d" "$app" || exit 1
# The first start after a boot is slow: let it pass before the first picture.
xcrun simctl launch "$d" $id -app_language en -last_section spectrum -demo music -demo_state spectrum; sleep 45
bad=0 n=-1 last=
while IFS=$'\t' read -r lang shot args; do
  [ -n "$lang" ] || continue
  [ "$lang" = "$last" ] || { n=$((n + 1)); last=$lang; }
  [ $((n % parts)) = "$part" ] || continue
  mkdir -p "raw/$dev/$lang"
  # shellcheck disable=SC2086
  xcrun simctl launch --terminate-running-process "$d" $id -app_language "$lang" $args </dev/null >/dev/null || bad=1
  sleep "${WAIT:-14}"
  xcrun simctl io "$d" screenshot "raw/$dev/$lang/$shot.png" </dev/null >/dev/null 2>&1 || { echo "no picture: $lang $shot"; bad=1; }
done < "${LIST:-$here/$dev.txt}"
find raw -name '*.png' | wc -l
exit $bad
