#!/usr/bin/env bash
set -euo pipefail
pkg=com.singlesmusic.capture
trap 'cat /tmp/capture-ui.xml 2>/dev/null || true; adb logcat -d -s SingleSCapture:E AndroidRuntime:E | tail -80' ERR
set -E
adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell settings put system screen_off_timeout 600000
adb shell input keyevent 82
sleep 3
apk=${1:-app/build/outputs/apk/debug/app-debug.apk}
adb install -r "$apk"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb logcat -b crash -c
launch() {
  adb shell am force-stop "$pkg"
  adb shell am start -W -n "$pkg/.MainActivity"
  for attempt in 1 2 3 4; do
    sleep 3
    adb shell pidof "$pkg"
    adb shell uiautomator dump /sdcard/capture-ui.xml >/dev/null || continue
    adb shell cat /sdcard/capture-ui.xml > /tmp/capture-ui.xml
    if grep -q "Screen recorder" /tmp/capture-ui.xml && grep -q "Start recording" /tmp/capture-ui.xml; then break; fi
    adb shell wm dismiss-keyguard
  done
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
adb shell run-as "$pkg" cat shared_prefs/studio.xml | grep -q 'value="7"'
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
adb shell screenrecord --size 480x800 --time-limit 5 /sdcard/test-video.mp4 &
rec=$!
sleep 2
adb shell input swipe 500 1500 500 400 800
wait "$rec"
adb shell cp /sdcard/test-video.mp4 /data/local/tmp/test-video.mp4
adb shell chmod 644 /data/local/tmp/test-video.mp4
adb shell run-as "$pkg" mkdir -p files
adb shell run-as "$pkg" cp /data/local/tmp/test-video.mp4 files/test-video.mp4
adb shell am instrument "$pkg/.EditorSmoke"
sleep 4
adb shell uiautomator dump /sdcard/capture-ui.xml >/dev/null
adb shell cat /sdcard/capture-ui.xml >/tmp/capture-ui.xml
grep -q 'Visual editor' /tmp/capture-ui.xml
grep -q 'Clip 1 of 1' /tmp/capture-ui.xml
tap_text 'Source timeline. Drag the highlighted ends to trim. Drag the ruler to seek.'
tap_text Split
grep -q 'Clip 2 of 2' /tmp/capture-ui.xml
tap_text Delete
grep -q 'Clip 1 of 1' /tmp/capture-ui.xml
tap_text Undo
grep -q 'Clip 2 of 2' /tmp/capture-ui.xml
echo 'Editor launch, seek, split, delete and undo passed'
tap_text Export
sleep 10
adb shell content query --uri content://media/external/video/media --projection _display_name | grep 'Edit_'
echo 'Edited MP4 published'
