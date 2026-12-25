#!/usr/bin/env bash
# Berjalan di dalam emulator CI: pasang APK debug, buka, dan ambil gambar layar.
set -euo pipefail
P=io.github.cafeisekai.reelmaster
O=keluaran/layar
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb shell am start -W -n $P/com.kerneldroid.karchiver.MainActivity
sleep 8
adb exec-out screencap -p > $O/01-buka.png
adb shell pidof $P >/dev/null || { adb logcat -d -t 400; exit 1; }
