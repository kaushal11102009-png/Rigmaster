#!/bin/bash
# Installs the APK on the emulator, opens the main screens with a test model and reports crashes.
python3 tools/make_test_glb.py /tmp/test.glb
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb push /tmp/test.glb /data/local/tmp/test.glb
adb shell run-as com.optimusx.app mkdir -p files
adb shell run-as com.optimusx.app cp /data/local/tmp/test.glb files/test.glb
adb logcat -c
mkdir -p smoke
adb logcat > smoke/logcat.txt &
failed=0
for screen in splash home library viewer type analysis fitting face animate export; do
  adb shell am force-stop com.optimusx.app
  adb shell am start -n com.optimusx.app/com.rigmaster.app.MainActivity --es testModel test.glb --es testScreen $screen
  sleep 20
  if [ -z "$(timeout 20 adb shell pidof com.optimusx.app)" ]; then echo "CRASHED ON $screen"; failed=1; else echo "OK $screen"; fi
  timeout 30 adb exec-out screencap -p > smoke/$screen.png
done
# Pages that need no model.
for screen in history connect downloads keys video jobs; do
  adb shell am force-stop com.optimusx.app
  adb shell am start -n com.optimusx.app/com.rigmaster.app.MainActivity --es testScreen $screen
  sleep 8
  if [ -z "$(timeout 20 adb shell pidof com.optimusx.app)" ]; then echo "CRASHED ON $screen"; failed=1; else echo "OK $screen"; fi
  timeout 30 adb exec-out screencap -p > smoke/$screen.png
done
# Video: records one second of animation and checks that a real MP4 file was written.
adb shell am force-stop com.optimusx.app
adb shell am start -n com.optimusx.app/com.rigmaster.app.MainActivity --es testModel test.glb --es testScreen animate --ez testVideo true
for i in $(seq 1 30); do
  sleep 4
  if grep -q "VIDEO_OK\|VIDEO_FAIL" smoke/logcat.txt; then break; fi
done
grep "VIDEO_" smoke/logcat.txt | head -5
if grep -q "VIDEO_OK" smoke/logcat.txt; then
  adb shell ls -l /sdcard/Movies/OptimusX
  f=$(adb shell ls /sdcard/Movies/OptimusX | tr -d '\r' | head -1)
  adb pull "/sdcard/Movies/OptimusX/$f" smoke/test.mp4
  python3 - <<'PY' || failed=1
d = open("smoke/test.mp4", "rb").read()
print("MP4 bytes", len(d), "ftyp" in d[:16].decode("latin1"))
assert len(d) > 3000 and d[4:8] == b"ftyp", "not a real MP4"
PY
else
  echo "VIDEO EXPORT FAILED"; failed=1
fi
grep -E -A35 "FATAL EXCEPTION|Fatal signal|Abort message|3D view failed" smoke/logcat.txt | head -150
# Small copies of the screenshots go into the log so they can be checked.
pip install -q pillow
python3 - <<'PY'
import base64, io, glob
from PIL import Image
shots = [Image.open(f"smoke/{n}.png").convert("RGB") for n in ["splash", "home", "library", "viewer", "type", "analysis", "fitting", "face", "animate", "export"]]
w, h = 300, 300 * shots[0].height // shots[0].width
sheet = Image.new("RGB", (w * 10 + 80, h), "black")
for i, s in enumerate(shots):
    sheet.paste(s.resize((w, h)), (i * (w + 10), 0))
out = io.BytesIO()
sheet.save(out, "JPEG", quality=70)
print("SHEET:" + base64.b64encode(out.getvalue()).decode())
PY
exit $failed
