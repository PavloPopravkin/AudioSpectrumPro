#!/bin/bash
# retake.sh APP STORE_SHOTS : takes the pictures of retake.txt again (device language name) and renders the store pictures that use them
set -euo pipefail
app=$1 render=$2 here=$(cd "$(dirname "$0")" && pwd)
for dev in iphone ipad; do
  python3 - "$here" "$dev" > "list-$dev.txt" <<'P'
import sys
here, dev = sys.argv[1:]
want = {tuple(l.split()[1:]) for l in open(here + '/retake.txt') if l.split()[:1] == [dev]}
rows = [l for l in open(f'{here}/{dev}.txt') if tuple(l.rstrip('\n').split('\t')[:2]) in want]
assert len(rows) == len(want), (dev, want)
sys.stdout.writelines(rows)
P
  [ -s "list-$dev.txt" ] || continue
  WAIT=25 LIST="$PWD/list-$dev.txt" bash "$here/take.sh" "$dev" 0 1 "$app"
done
python3 - "$here" > fix.json <<'P'
import json, os, sys
json.dump([j for j in json.load(open(sys.argv[1] + '/store.json')) if os.path.exists(j['raw'])], sys.stdout, ensure_ascii=False)
P
chmod +x "$render"
"$render" fix.json
find listing -name '*.png' | sort
