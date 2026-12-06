#!/bin/bash
# Screenshots of DragWheel for Android for the website and README (run on the emulator by CI when a commit says [shots]).
# Sample photos come from picsum.photos (Unsplash photos, free to use); everything else is made here.
# Each picture is printed into the log as "SHOT <name> <base64 line>" lines; tools/shots-from-log.py puts them back together.
set -u
P=io.github.ilukezippo.dragwheel
D=/sdcard/Download
H=0; X=0

find() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  x=$(adb shell cat /sdcard/ui.xml)
  m=$(echo "$x" | grep -o "\(text\|content-desc\)=\"$1\"[^>]*bounds=\"[^\"]*\"" | tail -1)
  [ -z "$m" ] && m=$(echo "$x" | grep -o "\(text\|content-desc\)=\"$1[^\"]*\"[^>]*bounds=\"[^\"]*\"" | tail -1)
  echo "$m" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+'
}
tap() {
  b=$(find "$1"); [ -z "$b" ] && { sleep 3; b=$(find "$1"); }
  for k in 1 2 3; do [ -n "$b" ] && break; adb shell input swipe $X $((H*3/4)) $X $((H/3)) 400; sleep 1; b=$(find "$1"); done
  if [ -z "$b" ]; then echo "!! no \"$1\""; return 1; fi
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 3
}
shot() {     # shot <name>: the screen, 540 px wide WebP, into the log
  adb shell screencap -p /data/local/tmp/s.png && adb pull -q /data/local/tmp/s.png "shot-$1.png" >/dev/null 2>&1
  [ -s "shot-$1.png" ] || adb emu screenrecord screenshot "$PWD/shot-$1.png" >/dev/null 2>&1
  [ -s "shot-$1.png" ] || { echo "!! no screenshot for $1"; return; }
  python3 - "$1" <<'PY'
import sys, base64, io
from PIL import Image
n = sys.argv[1]
im = Image.open(f"shot-{n}.png").convert("RGB")
im = im.resize((540, round(im.height * 540 / im.width)), Image.LANCZOS)
b = io.BytesIO(); im.save(b, "WEBP", quality=86, method=6)
s = base64.b64encode(b.getvalue()).decode()
print(f"SHOTSIZE {n} {len(b.getvalue())} {im.size}")
for i in range(0, len(s), 3000): print(f"SHOT {n} {s[i:i+3000]}")
PY
}
text() { adb shell input text "$(echo "$1" | sed 's/ /%s/g')"; }

# ---------------------------------------------------------------- sample files
pip install -q pillow >/dev/null 2>&1
mkdir -p demo && cd demo
i=0
for n in "Beach" "Mountains" "City at night" "Coffee" "Forest" "Sunset" "Old town" "Lake"; do
  i=$((i+1)); curl -sL --max-time 30 -o "$n.jpg" "https://picsum.photos/seed/dragwheel$i/1600/1200" || true
done
python3 - <<'PY'
from PIL import Image, ImageDraw, ImageFont
import glob
# a small PDF: three pages with a title and the photos
pages = []
for i, f in enumerate(sorted(glob.glob("*.jpg"))[:3]):
    p = Image.new("RGB", (1240, 1754), "white"); d = ImageDraw.Draw(p)
    try: font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 64)
    except Exception: font = None
    d.text((100, 120), f"Trip report — page {i + 1}", fill=(30, 30, 30), font=font)
    ph = Image.open(f).convert("RGB"); ph.thumbnail((1040, 900)); p.paste(ph, (100, 300))
    for k in range(12): d.rectangle((100, 1260 + k * 34, 1140 - (k % 3) * 160, 1278 + k * 34), fill=(205, 205, 210))
    pages.append(p)
pages[0].save("Trip report.pdf", save_all=True, append_images=pages[1:])
PY
ffmpeg -loglevel error -y -loop 1 -i "Beach.jpg" -f lavfi -i sine=frequency=330:duration=8 \
  -vf "scale=1920:1080:force_original_aspect_ratio=increase,crop=1920:1080,zoompan=z='min(zoom+0.0015,1.3)':d=240:s=1280x720:fps=30" \
  -t 8 -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest "Beach trip.mp4"
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=262:duration=30" -metadata title="Summer song" -metadata artist="DragWheel" -c:a libmp3lame -q:a 4 "Summer song.mp3"
zip -q "Photos.zip" Beach.jpg Coffee.jpg
cd ..

# ---------------------------------------------------------------- the phone
adb install -r apk/*.apk
read W H < <(adb shell wm size | grep -o '[0-9]\+x[0-9]\+' | tail -1 | tr x ' ')
X=$((W/2)); echo "screen $W x $H"
adb shell cmd uimode night yes
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1000 >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 90 -e plugged false >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb shell mkdir -p /sdcard/Pictures/Holiday
for f in demo/*.jpg; do adb push -q "$f" "/sdcard/Pictures/Holiday/" >/dev/null; done
for f in "demo/Trip report.pdf" "demo/Beach trip.mp4" "demo/Summer song.mp3" "demo/Photos.zip"; do adb push -q "$f" "$D/" >/dev/null; done
adb shell content call --uri content://media/external/file --method scan_volume --arg external_primary >/dev/null 2>&1
for f in /sdcard/Pictures/Holiday/*.jpg; do :; done
adb shell "for f in /sdcard/Pictures/Holiday/* $D/*; do am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d \"file://\$f\" >/dev/null; done"

# the start page (a note and a QR code first, so those screens have something on them)
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 8
tap "Sticky notes" && { tap "New note"; tap "Write here"; text "Shopping: milk, bread, coffee beans"; adb shell input keyevent KEYCODE_BACK; sleep 1
  adb shell input keyevent KEYCODE_BACK; sleep 2; tap "New note"; tap "Write here"; text "Call the garage on Sunday"; adb shell input keyevent KEYCODE_BACK; sleep 1
  adb shell input keyevent KEYCODE_BACK; sleep 2; shot notes; adb shell input keyevent KEYCODE_BACK; sleep 2; }
tap "Make QR" && { tap "Link or text"; text "https://ilukezippo.github.io/DragWheel"; adb shell input keyevent KEYCODE_BACK; sleep 2; shot qr
  adb shell input keyevent KEYCODE_BACK; sleep 2; }
adb shell am force-stop $P
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 8; shot home

# a folder of photos
adb shell am force-stop $P
adb shell am start -W -n $P/.MainActivity --es dir /sdcard/Pictures/Holiday >/dev/null; sleep 6; shot folder
adb shell am force-stop $P

# a photo shared to DragWheel: it opens on the wheel
adb shell am start -W -a android.intent.action.SEND -t image/jpeg --eu android.intent.extra.STREAM "file:///sdcard/Pictures/Holiday/Sunset.jpg" -n $P/.OpenActivity >/dev/null
sleep 6; shot wheel
tap "Convert" && { sleep 1; shot wheel-convert; tap "Back"; sleep 1; }
tap "Close"; sleep 2; shot photo
tap "Tools" && { sleep 2; shot photo-tools; adb shell input keyevent KEYCODE_BACK; sleep 2; }
tap "Tools" && { tap "Crop" && { sleep 3; shot crop; }; }
adb shell am force-stop $P

# a video
adb shell am start -W -a android.intent.action.VIEW -d "file://$D/Beach%20trip.mp4" -t video/mp4 -n $P/.OpenActivity >/dev/null
sleep 6; tap "Close"; sleep 3; shot video
tap "Tools" && { sleep 2; shot video-tools; }
adb shell am force-stop $P

# a PDF
adb shell am start -W -a android.intent.action.VIEW -d "file://$D/Trip%20report.pdf" -t application/pdf -n $P/.OpenActivity >/dev/null
sleep 6; tap "Close"; sleep 3; shot pdf
tap "Tools" && { sleep 2; shot pdf-tools; }
adb shell am force-stop $P

# music
adb shell am start -W -a android.intent.action.VIEW -d "file://$D/Summer%20song.mp3" -t audio/mpeg -n $P/.OpenActivity >/dev/null
sleep 6; tap "Close"; sleep 3; shot music
adb shell am force-stop $P
echo "shots done"
