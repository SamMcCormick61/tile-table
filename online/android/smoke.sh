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
echo "Smoke test passed"
