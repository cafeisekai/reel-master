#!/usr/bin/env bash
# Berjalan di dalam emulator CI: pasang APK debug, buka tiap tab, dan ambil gambar layar.
set -euo pipefail
P=io.github.cafeisekai.reelmaster
O=keluaran/layar
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb shell cmd uimode night yes
adb shell wm size 1080x2400; adb shell wm density 440
adb logcat -c
potret() { sleep "${2:-3}"; adb exec-out screencap -p > "$O/$1.png"; adb shell pidof $P >/dev/null || { echo "MATI di $1"; adb logcat -d -t 500 | grep -E "AndroidRuntime|FATAL" -A30; exit 1; }; }
# Ketuk elemen menurut teks atau keterangannya.
ketuk() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  local b; b=$(adb shell cat /sdcard/ui.xml | python3 -c "
import re,sys
t=sys.argv[1]; s=sys.stdin.read()
for m in re.finditer(r'<node[^>]*>',s):
    n=m[0]
    if f'text=\"{t}\"' in n or f'content-desc=\"{t}\"' in n:
        x=list(map(int,re.findall(r'\d+',re.search(r'bounds=\"([^\"]+)\"',n)[1]))); c=((x[0]+x[2])//2,(x[1]+x[3])//2)
        r=c
print(*r)" "$1") || { echo "TIDAK KETEMU: $1"; adb exec-out screencap -p > "$O/hilang.png"; exit 1; }
  # shellcheck disable=SC2086
  adb shell input tap $b
}
python3 alat/server_tiruan.py 8088 > catatan/server-tiruan.log 2>&1 &
trap 'kill %1' EXIT
adb reverse tcp:8088 tcp:8088
UTAMA=$P/com.kerneldroid.karchiver.MainActivity
adb shell am start -W -n $UTAMA
potret 00-tanpa-kunci 8
adb shell am broadcast -n $P/io.github.cafeisekai.reelmaster.SetelUji --es alamat http://localhost:8088 --es kunci "kunci-tiruan-$(printf 'x%.0s' {1..30})"
adb shell am force-stop $P
adb shell am start -W -n $UTAMA
potret 01-file 10
ketuk "Remoter"; potret 02-remoter
ketuk "Termux"; potret 03-termux
ketuk "VPS"; potret 04-vps
ketuk "Pengaturan"; potret 05-pengaturan
ketuk "File"; sleep 2; ketuk "Media ReelOFF"; potret 06-lokasi
ketuk "Penyimpanan HP"; potret 07-penyimpanan 5
adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'lihat https://contoh.com/video'" -n $UTAMA
potret 08-bagikan
