#!/bin/bash
# Emulator check: start DragWheel, share a picture to it, use a few tools; print what's on screen.
# Fails when the app crashes or a tool doesn't make its file.
set -u
P=io.github.ilukezippo.dragwheel
D=/sdcard/Download
fail=0

screen() {   # the texts on screen, one line
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]\+"' | sed 's/text="//;s/"$//' | tr '\n' '|'
  echo
}
find() {     # the exact text first ("Compress", not "Compress to ZIP"), else text starting with it
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  x=$(adb shell cat /sdcard/ui.xml)
  m=$(echo "$x" | grep -o "\(text\|content-desc\)=\"$1\"[^>]*bounds=\"[^\"]*\"" | tail -1)
  [ -z "$m" ] && [ -z "${EXACT:-}" ] && m=$(echo "$x" | grep -o "\(text\|content-desc\)=\"$1[^\"]*\"[^>]*bounds=\"[^\"]*\"" | tail -1)
  echo "$m" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+'
}
tap() {      # tap the thing showing this text (the last one: a dialog's button rather than its title); scroll to it
  b=$(find "$1"); [ -z "$b" ] && { sleep 2; b=$(find "$1"); }       # still opening
  [ -z "$b" ] && echo "   (looking for \"$1\" on: $(screen | cut -c1-300))"
  for k in 1 2 3 4; do [ -n "$b" ] && break; adb shell input swipe $X $((H*3/4)) $X $((H/3)) 400; sleep 1; b=$(find "$1"); done
  for k in 1 2 3 4 5 6; do [ -n "$b" ] && break; adb shell input swipe $X $((H/3)) $X $((H*3/4)) 400; sleep 1; b=$(find "$1"); done
  if [ -z "$b" ]; then echo "!! no \"$1\" on screen: $(screen | cut -c1-400)"; fail=1; return; fi
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 3
}
alive() { adb shell pidof $P >/dev/null || { echo "!! app not running ($1)"; fail=1; }; }
expect() { adb shell "ls \"$1\"" >/dev/null 2>&1 && echo "ok: $1" || { echo "!! missing $1"; fail=1; }; }

adb install -r apk/*.apk
read W H < <(adb shell wm size | grep -o '[0-9]\+x[0-9]\+' | tail -1 | tr x ' ')
X=$((W/2)); echo "screen $W x $H"
echo "== first start, before access is given"
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 6; alive "first start"; screen
adb shell am force-stop $P
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
# a test picture (orange gradient PNG), made here and copied over
python3 - <<'PY'
import struct, zlib
w, h = 640, 480
raw = b"".join(b"\x00" + b"".join(bytes((255, 120 + x * 100 // w, y * 200 // h)) for x in range(w)) for y in range(h))
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
open("test.png", "wb").write(png)
PY
adb push test.png $D/test.png
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$D/test.png >/dev/null

echo "== file manager"
adb shell am start -W -n $P/.MainActivity; sleep 8; alive start; screen
tap "Downloads"; screen
adb shell input keyevent KEYCODE_BACK; sleep 2

echo "== extras: make a QR code, write a sticky note"
tap "Make QR"; sleep 2; tap "Link or text"; adb shell input text "https://github.com"; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 1    # put the keyboard away: it covers the buttons
tap "Save picture"; sleep 3; adb shell "ls $D/DragWheel/ | grep -i '^QR .*\.png'" && echo "ok: QR saved" || { echo "!! QR not saved"; fail=1; }; tap "Done"
adb shell input keyevent KEYCODE_BACK; sleep 2
tap "Sticky notes"; sleep 2; tap "New note"; sleep 2; tap "Write here…"; adb shell input text "Shopping"; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2
screen | grep -q Shopping && echo "ok: note saved" || { echo "!! note not saved"; fail=1; }
adb shell input keyevent KEYCODE_BACK; sleep 2

tool() {     # ⋮, a tool, then "Save a copy" / "Overwrite original" when it asks
  tap "Tools"; sleep 2
  [ -z "$(find "Open with")" ] && { echo "   (tools menu didn't open: again)"; tap "Tools"; sleep 2; }
  tap "$1"; sleep 2
  [ -n "${2:-}" ] && tap "$2"
  sleep "${3:-4}"
}

echo "== share a picture: it opens in the picture viewer"
adb shell am start -W -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM file://$D/test.png -n $P/.OpenActivity
sleep 6; alive share; screen; tap "Close"   # it opens with the wheel
tool "WebP" "Save a copy"; screen; expect "$D/test.webp"; tap "Done"
tool "PDF"; expect "$D/test.pdf"; tap "Done"
tool "Compress" ; tap "Compress"; sleep 1; tap "Save a copy"; sleep 4; expect "$D/test (compressed).jpg"; tap "Done"
tool "Remove location" "Save a copy"; expect "$D/test (no location).png"; tap "Done"
tool "Edit info (metadata)"; sleep 3; screen; tap "Save"; tap "Save a copy"; sleep 4; expect "$D/test (info).png"; tap "Done"
tool "Crop"; sleep 4; tap "1:1"; tap "Save copy"; sleep 4; expect "$D/test (edited).png"; tap "Done"
tool "Rotate right" "Overwrite original"; screen; adb shell "ls \"$D/test (rotated).png\"" >/dev/null 2>&1 && { echo "!! overwrite made a copy"; fail=1; } || echo "ok: overwritten"; expect "$D/test.png"; tap "Done"
tool "Compress to ZIP"; expect "$D/test.zip"; tap "Done"
echo "== the wheel"
tap "Wheel"; sleep 2; screen; tap "Close"

echo "== a PDF in the PDF viewer"
adb shell am start -W -a android.intent.action.VIEW -d file://$D/test.pdf -t application/pdf -n $P/.OpenActivity
sleep 5; alive pdf; screen; tap "Close"
tool "Pages"; sleep 3; screen; adb shell input keyevent KEYCODE_BACK; sleep 2
tool "Split into pages"; expect "$D/test - page 1.pdf"; tap "Done"
tool "JPG pictures"; expect "$D/test - page 1.jpg"; tap "Done"

echo "== a video in the player"
if [ -f test.mp4 ]; then
  adb push test.mp4 $D/test.mp4
  adb shell am start -W -a android.intent.action.VIEW -d file://$D/test.mp4 -t video/mp4 -n $P/.OpenActivity
  sleep 6; alive video; screen; tap "Close"
  EXACT=1 tool "Compress"; tap "720p (smaller)"; sleep 1; tap "Save a copy"; sleep 25; screen; expect "$D/test (compressed).mp4"; tap "Done"
  # FFmpeg is built for real phones (arm64); on this x86_64 emulator it runs through Android's ARM translation and
  # stalls, so the FFmpeg tools are only checked on an ARM device
  if adb shell getprop ro.product.cpu.abi | grep -q arm64; then
    tool "M4A" "" 20; expect "$D/test.m4a"; tap "Done"
  else echo "(skipping FFmpeg tools: x86 emulator)"; fi
  adb push test.m4a $D/test.m4a
  tool "Rotate right" "Save a copy" 25; expect "$D/test (rotated).mp4"; tap "Done"
  tool "Trim"; sleep 4; screen; tap "Save"; tap "Save a copy"; sleep 25; expect "$D/test (trimmed).mp4"; tap "Done"
  echo "== music"
  adb shell am start -W -a android.intent.action.VIEW -d file://$D/test.m4a -t audio/mp4 -n $P/.OpenActivity
  sleep 5; alive music; screen; tap "Close"
  tool "Edit info (metadata)"; sleep 3; screen; tap "Save"; tap "Save a copy"; sleep 4; expect "$D/test (info).m4a"; tap "Done"
else
  echo "(no test video: ffmpeg missing)"
fi

echo "== open a ZIP"
adb shell am start -W -a android.intent.action.VIEW -d file://$D/test.zip -t application/zip -n $P/.OpenActivity
sleep 5; screen; tap "Extract"; sleep 3; expect "$D/test/test.png"
alive end

adb logcat -d > logcat.txt
if grep -q "FATAL EXCEPTION" logcat.txt; then grep -A30 "FATAL EXCEPTION" logcat.txt; fail=1; fi
[ $fail = 0 ] && echo "SMOKE OK" || { echo "SMOKE FAILED"; exit 1; }
