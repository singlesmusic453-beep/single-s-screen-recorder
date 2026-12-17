#!/usr/bin/env bash
set -euo pipefail
pkg=com.singlesmusic.capture
apk=${1:-app/build/outputs/apk/debug/app-debug.apk}
adb install -r "$apk"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb logcat -b crash -c
launch() {
  adb shell am force-stop "$pkg"
  adb shell am start -W -n "$pkg/.MainActivity"
  sleep 3
  adb shell pidof "$pkg"
  adb shell uiautomator dump /sdcard/capture-ui.xml >/dev/null
  adb shell cat /sdcard/capture-ui.xml > /tmp/capture-ui.xml
  grep -q 'Screen recorder' /tmp/capture-ui.xml
  grep -q 'Start recording' /tmp/capture-ui.xml
  if grep -q 'Recovery mode' /tmp/capture-ui.xml; then
    echo "Unexpected recovery UI"; exit 1
  fi
  if adb logcat -b crash -d | grep -q "Process: $pkg"; then
    adb logcat -b crash -d; exit 1
  fi
}
launch
echo 'Fresh install launch passed'
# Recreate an existing installation with selected alternate theme and valid previous settings.
adb shell am force-stop "$pkg"
cat >/tmp/studio.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><int name="theme" value="7" /></map>
XML
adb push /tmp/studio.xml /data/local/tmp/capture-studio.xml
adb shell run-as "$pkg" mkdir -p shared_prefs
adb shell run-as "$pkg" cp /data/local/tmp/capture-studio.xml shared_prefs/studio.xml
launch
grep -q 'Ivory' /tmp/capture-ui.xml
echo 'Saved theme launch passed'
tap_text() {
  point=$(python3 - "$1" <<'PY'
import xml.etree.ElementTree as ET,sys,re
for n in ET.parse("/tmp/capture-ui.xml").iter("node"):
 if sys.argv[1] in [n.get("text"),n.get("content-desc")]:
  x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
  print((x+r)//2,(y+b)//2)
  break
else: raise SystemExit("UI control missing: "+sys.argv[1])
PY
)
  adb shell input tap $point
  sleep 1
  adb shell uiautomator dump /sdcard/capture-ui.xml >/dev/null
  adb shell cat /sdcard/capture-ui.xml >/tmp/capture-ui.xml
}
tap_text Studio
tap_text 'Recording tools'
grep -q 'Audio studio' /tmp/capture-ui.xml
tap_text 'Save PCM WAV mix'
grep -q 'checked="true"' /tmp/capture-ui.xml
echo 'Recording tools and WAV toggle passed'
