#!/bin/bash
# Installs the APK on the emulator, opens a test model and prints any crash.
set -x
python3 tools/make_test_glb.py /tmp/test.glb
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb push /tmp/test.glb /data/local/tmp/test.glb
adb shell run-as com.rigmaster.app mkdir -p files
adb shell run-as com.rigmaster.app cp /data/local/tmp/test.glb files/test.glb
adb logcat -c
mkdir -p smoke
adb logcat > smoke/logcat.txt &
adb shell am start -n com.rigmaster.app/.MainActivity --es testModel test.glb
sleep 30
ALIVE=$(timeout 20 adb shell pidof com.rigmaster.app)
grep -E -A35 "FATAL EXCEPTION|Fatal signal|Abort message|beginning of crash" smoke/logcat.txt | head -120
grep -E "Filament|gltfio|com.rigmaster|DEBUG   :" smoke/logcat.txt | head -60
timeout 30 adb exec-out screencap -p > smoke/viewer.png
if [ -z "$ALIVE" ]; then echo "APP CRASHED OR DEVICE DIED"; exit 1; fi
echo "APP ALIVE"
