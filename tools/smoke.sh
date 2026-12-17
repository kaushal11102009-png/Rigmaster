#!/bin/bash
# Installs the APK on the emulator, opens a test model and prints any crash.
set -x
python3 tools/make_test_glb.py /tmp/test.glb
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb push /tmp/test.glb /data/local/tmp/test.glb
adb shell run-as com.rigmaster.app mkdir -p files
adb shell run-as com.rigmaster.app cp /data/local/tmp/test.glb files/test.glb
adb logcat -c
adb shell am start -W -n com.rigmaster.app/.MainActivity --es testModel test.glb
sleep 25
mkdir -p smoke && adb exec-out screencap -p > smoke/viewer.png
adb logcat -d > smoke/logcat.txt
grep -E -A30 "FATAL EXCEPTION|Fatal signal|>>> com.rigmaster|beginning of crash" smoke/logcat.txt | head -120
if ! adb shell pidof com.rigmaster.app; then echo "APP CRASHED"; exit 1; fi
echo "APP ALIVE"
