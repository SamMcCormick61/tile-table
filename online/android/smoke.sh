#!/usr/bin/env bash
# Runs on an Android emulator in GitHub Actions: installs the debug app, types a name, starts a table on the
# live server and checks the lobby shows a table code. Screenshots go to smoke/ for download.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p smoke
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n uk.co.sammccormick.tiletable/.MainActivity
sleep 6

dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true; adb shell cat /sdcard/ui.xml; }
shot() { adb exec-out screencap -p > "smoke/$1.png"; }
# Taps the centre of the first node whose text (or class, with class=) matches.
tap() {
  dump > smoke/ui.xml
  read -r x y < <(python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]; xml = open('smoke/ui.xml', encoding='utf-8', errors='replace').read()
for node in re.findall(r'<node [^>]*>', xml):
    attrs = dict(re.findall(r'(\w[\w-]*)="([^"]*)"', node))
    hit = attrs.get('class') == want[6:] if want.startswith('class=') else attrs.get('text') == want
    if hit:
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', attrs['bounds']))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
else:
    print(-1, -1)
PY
)
  if [ "$x" = "-1" ]; then echo "Could not find '$1' on screen"; grep -o 'text="[^"]*"' smoke/ui.xml | sort -u | head -40; return 1; fi
  adb shell input tap "$x" "$y"
}
texts() { dump | grep -o 'text="[^"]*"' | sed 's/text="//;s/"$//' | grep -v '^$' | tr '\n' '|'; echo; }

shot 1-home
echo "Home: $(texts)"
tap class=android.widget.EditText
adb shell input text "Robot"
adb shell input keyevent 111 # Escape: hide the keyboard
sleep 1
tap "Start a new table"
sleep 8
shot 2-lobby
lobby=$(texts)
echo "Lobby: $lobby"
echo "$lobby" | grep -Eq 'Table [A-Z]{4}' || { echo "No table code on screen"; exit 1; }
echo "$lobby" | grep -q 'Robot (you) · host' || { echo "Host seat missing"; exit 1; }

# A second player joins from the runner, then we start the game and drag a tile onto the board.
code=$(echo "$lobby" | grep -oE 'Table [A-Z]{4}' | head -1 | cut -c7-10)
node smoke-guest.mjs "$code" 120 &
sleep 5
# The Start button is at the bottom of the lobby: scroll down to it.
read -r W H < <(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' ')
echo "Screen ${W}x${H}"
adb shell input swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H / 5)) 400
sleep 2
echo "After scroll: $(texts)"
tap "Start the game"
sleep 6
shot 3-game
game=$(texts)
echo "Game: $game"
# Find the rack tiles and the board from the screen dump, then drag the first rack tile onto the middle of the board.
dump > smoke/ui.xml
read -r fx fy tx ty < <(python3 - <<'PY'
import re
xml = open('smoke/ui.xml', encoding='utf-8', errors='replace').read()
nodes = [dict(re.findall(r'(\w[\w-]*)="([^"]*)"', n)) for n in re.findall(r'<node [^>]*>', xml)]
def box(a): return list(map(int, re.findall(r'\d+', a['bounds'])))
# Rack tiles: single-letter texts below the board; board labels like 2W/3L sit above. Take the lowest single letters.
letters = [box(a) for a in nodes if re.fullmatch(r'[A-Z]', a.get('text', ''))]
letters.sort(key=lambda b: -b[1])
fx, fy = (letters[0][0] + letters[0][2]) // 2, (letters[0][1] + letters[0][3]) // 2
# The board: the area covered by the premium-square labels (2W, 3L, ...).
prem = [box(a) for a in nodes if re.fullmatch(r'[23][WL]', a.get('text', ''))]
x1 = min(b[0] for b in prem); x2 = max(b[2] for b in prem); y1 = min(b[1] for b in prem); y2 = max(b[3] for b in prem)
# Aim a little below the middle: the dragged tile is held just above the finger.
print(fx, fy, (x1 + x2) // 2, (y1 + y2) // 2 + (y2 - y1) // 8)
PY
)
echo "Drag from $fx,$fy to $tx,$ty"
adb shell input swipe "$fx" "$fy" "$tx" "$ty" 1500
sleep 3
shot 4-dragged
after=$(texts)
echo "After drag: $after"
echo "$after" | grep -Eq 'at least two letters|points|Not in the word list|must cover' || { echo "Dragging a tile onto the board did nothing"; exit 1; }
echo "Smoke test passed"
