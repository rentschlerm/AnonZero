#!/bin/bash
# Runs on the emulator: on-device tests, then a walk through the real app.
mkdir -p shots; P=com.rentschler.anonzero; fail=0
adb install -r -g app/build/outputs/apk/debug/app-debug.apk && adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb logcat -c
adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee shots/tests.txt; grep -q "^OK" shots/tests.txt || fail=1
adb logcat -d -s RESULT | tee shots/result.txt
python3 tools/walk.py || fail=1
adb logcat -d | grep -E "AndroidRuntime|AnonZero" > shots/log.txt; grep -A12 "FATAL EXCEPTION" shots/log.txt && fail=1
adb uninstall $P > /dev/null; adb logcat -c
if adb install -g sofia.apk; then adb shell am start -W -n $P/.MainActivity; sleep 4; adb exec-out screencap -p > shots/release.png; adb shell pidof $P && echo "RELEASE RUNS" || { echo "RELEASE CRASHED"; adb logcat -d | grep -A15 "FATAL"; fail=1; }; else echo "release not installable on this emulator"; fi
exit $fail
