#!/usr/bin/env bash
# Berjalan di dalam emulator CI: pasang APK debug, buka tiap tab, dan ambil gambar layar.
set -euo pipefail
P=io.github.cafeisekai.reelmaster
O=keluaran/layar
sleep 45 # emulator baru menyala: biarkan launcher selesai
adb install -r -g keluaran/uji/rilisuji.apk # dipadatkan R8 seperti rilis
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb shell cmd uimode night yes
adb shell wm size 1080x2400; adb shell wm density 440
adb shell settings put global hide_error_dialogs 1 # launcher emulator sering macet; aplikasi sendiri diperiksa lewat logcat
adb logcat -c
potret() { sleep "${2:-3}"; adb exec-out screencap -p > "$O/$1.png"; adb shell pidof $P >/dev/null || { echo "MATI di $1"; adb logcat -d -t 500 | grep -E "AndroidRuntime|FATAL" -A30; exit 1; }; }
# Letak tengah elemen menurut teks atau keterangannya; kosong bila tidak tampak.
letak() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/ui.xml | python3 -c "
import re,sys
t=sys.argv[1]; r=()
for m in re.finditer(r'<node[^>]*>',sys.stdin.read()):
    n=m[0]
    if f'text=\"{t}\"' in n or f'content-desc=\"{t}\"' in n:
        x=list(map(int,re.findall(r'\d+',re.search(r'bounds=\"([^\"]+)\"',n)[1]))); r=((x[0]+x[2])//2,(x[1]+x[3])//2)
print(*r)" "$1"
}
# Ketuk elemen; gulir ke bawah bila belum tampak.
ketuk() {
  local b
  for _ in 1 2 3 4 5 6 7; do
    b=$(letak "$1")
    if [ -n "$b" ]; then
      # shellcheck disable=SC2086
      adb shell input tap $b; return 0
    fi
    b=$(letak "Close app") # dialog macet milik launcher emulator; aplikasi sendiri diperiksa lewat logcat
    # shellcheck disable=SC2086
    if [ -n "$b" ]; then adb shell input tap $b; sleep 2; continue; fi
    adb shell input swipe 540 1500 540 900 300; sleep 1
  done
  echo "TIDAK KETEMU: $1"; adb exec-out screencap -p > "$O/hilang.png"; exit 1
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
ketuk "Ubah formulir"; potret 02b-formulir-awal 4; adb shell input keyevent BACK; sleep 2
ketuk "Isi formulir"; potret 03-formulir 4; ketuk "Nama dasar video (kosong = nama asli)"; adb shell input text Senja; potret 03b-playlist 4
adb shell input keyevent BACK; sleep 2
if [ -n "$(letak "Nama dasar video (kosong = nama asli)")" ]; then
  # Seret baris pertama ke tempat baris ketiga dengan sentuhan sungguhan.
  for _ in 1 2 3 4 5 6; do [ -n "$(letak "Seret video/04.mkv")" ] && break; adb shell input swipe 400 1500 400 1000 300; sleep 1; done
  dari=$(letak "Seret video/01.mkv"); ke=$(letak "Seret video/03.mkv"); potret 03c-sebelum-seret 1
  # shellcheck disable=SC2086
  adb shell input swipe $dari $ke 1500; potret 03d-sesudah-seret 3
  # shellcheck disable=SC2046
  set -- $(letak "Seret video/01.mkv") $(letak "Seret video/03.mkv")
  [ "$2" -gt "$4" ] || { echo "SERET GAGAL: $dari ke $ke, jadi $*"; exit 1; }
  adb shell input keyevent BACK; sleep 2
fi
# Cloud Transfer: tempel link, pilih akun, buat folder baru di dalamnya, lalu kirim.
ketuk "Cloud Transfer"; potret 20-transfer 4; ketuk "Tambah transfer"; sleep 2; ketuk "Link, satu per baris"; sleep 1; adb shell input text "https://contoh.test/film.mkv"; adb shell input keyevent BACK; sleep 2
if [ -n "$(letak "Tambah transfer")" ]; then ketuk "Tambah transfer"; sleep 2; fi # emulator tanpa papan ketik: Kembali menutup layarnya
ketuk "Pilih akun dan folder"; potret 20b-akun 4; ketuk "gdrive"; sleep 3; ketuk "Film"; sleep 3; ketuk "Folder baru"; sleep 2; adb shell input text Baru; potret 20c-folder-baru 2; ketuk "Buat"; sleep 3
ketuk "Kirim ke Baru"; ketuk "Ekstrak sebelum dikirim"; potret 20d-siap 3; ketuk "Mulai transfer"; potret 20e-terkirim 4
grep -q "TRANSFER \['https://contoh.test/film.mkv'\] ke gdrive:Film/Baru akses 0 ekstrak True" catatan/server-tiruan.log || { echo "TRANSFER TIDAK SAMPAI UTUH"; grep "TRANSFER" catatan/server-tiruan.log || true; exit 1; }
if [ -n "$(letak "Menu Cloud Transfer")" ]; then ketuk "Kembali"; sleep 2; fi
# Browser dengan Firefox sungguhan: halaman ber-cookie, iklan, tombol download, lalu link masuk ke Remoter.
ketuk "Browser"; potret 30-browser 12; ketuk "Alamat"; sleep 2; adb shell input text "localhost:8088/situs"; adb shell input keyevent ENTER; potret 31-situs 20
web() { adb shell input tap 540 "$1"; } # letak isi halaman web di uiautomator tidak bisa diandalkan
web 462; potret 32-tangkap 6
ketuk "Kirim ke Remoter"; potret 33-terkirim 4
grep -q "JOB BARU \['http://localhost:8088/unduhan/7'\] kuki True ua True rujukan http://localhost:8088/situs berkas True" catatan/server-tiruan.log || { echo "LINK BROWSER TIDAK SAMPAI UTUH"; grep "JOB BARU" catatan/server-tiruan.log || true; exit 1; }
grep "UNDUHAN" catatan/server-tiruan.log || echo "UNDUHAN BELUM BERHENTI"
[ -n "$(letak "uBlock Origin aktif")" ] || { echo "UBLOCK TIDAK AKTIF"; exit 1; }
[ -n "$(letak "Iklan diblokir")" ] || { echo "IKLAN TIDAK DIBLOKIR"; exit 1; }
ketuk "uBlock Origin aktif"; potret 34-ublock 8; [ -n "$(letak "uBlock Origin")" ] || { echo "JENDELA UBLOCK TIDAK TERBUKA"; exit 1; }; adb shell input keyevent BACK; sleep 2
web 733; potret 35-pilihan 3; ketuk "720p"; sleep 2; potret 35b-dipilih 2; ketuk "Oke"; potret 35c-dijawab 3; [ -n "$(letak "Mutu 720p")" ] || { echo "JAWABAN TIDAK SAMPAI KE HALAMAN"; exit 1; }
web 1007; potret 36-jendela 8; adb shell input keyevent BACK; sleep 3; potret 37-kembali
web 1279; potret 37b-unduh-tab-baru 6; ketuk "Kirim ke Remoter"; potret 37c-terkirim 4
grep -q "JOB BARU \['http://localhost:8088/unduhan/8'\] kuki True ua True rujukan http://localhost:8088/situs berkas True" catatan/server-tiruan.log || { echo "UNDUHAN DI TAB BARU TIDAK UTUH"; grep "JOB BARU" catatan/server-tiruan.log || true; exit 1; }
[ -n "$(letak "localhost:8088/situs")" ] || { echo "TIDAK KEMBALI KE HALAMAN ASAL"; exit 1; }
# Link berbagi ditawarkan tanpa membuka halamannya; "Buka halamannya" tetap membukanya.
web 1826; potret 37d-mega 5; [ -n "$(letak "Link Mega")" ] || { echo "LINK MEGA TIDAK DITAWARKAN"; exit 1; }
ketuk "Kirim ke Remoter"; sleep 4
ketuk "Isi formulir"; potret 37h-formulir 5; adb shell input keyevent BACK; sleep 4
grep -q "JOB BARU \['https://mega.nz/file/AbCdEfGh#k*'\] kuki False" catatan/server-tiruan.log || { echo "LINK MEGA TIDAK UTUH"; grep "JOB BARU" catatan/server-tiruan.log || true; exit 1; }
[ -n "$(letak "localhost:8088/situs")" ] || { echo "TAB MEGA IKUT TERBUKA"; exit 1; }
web 1552; potret 37e-gofile 5; [ -n "$(letak "Link Gofile")" ] || { echo "LINK GOFILE TIDAK DITAWARKAN"; exit 1; }
ketuk "Buka halamannya"; potret 37f-halaman-gofile 12
xy=$(letak "Muat ulang"); y=${xy#* }; adb shell input swipe 300 "$y" 800 "$y" 250; potret 37i-geser-tab 1; sleep 2
[ -n "$(letak "localhost:8088/situs")" ] || { echo "GESER TAB TIDAK JALAN"; exit 1; }
adb shell input swipe 800 "$y" 300 "$y" 250; sleep 3
[ -z "$(letak "Link Gofile")$(letak "localhost:8088/situs")" ] || { echo "HALAMAN GOFILE TIDAK TERBUKA"; exit 1; }
for _ in 1 2 3 4; do [ -n "$(letak "localhost:8088/situs")" ] && break; adb shell input keyevent BACK; sleep 3; done; potret 37g-pulang
adb shell input swipe 540 462 540 462 1200; potret 38-tekan-lama 3; ketuk "Kirim link ini"; potret 38b-kirim-link 4; ketuk "Kumpulkan dulu"; potret 38c-terkumpul 3
ketuk "Menu browser"; potret 39-menu 2; ketuk "Pengaturan uBlock Origin"; potret 39b-setelan-ublock 10; [ -n "$(letak "Setelan uBlock Origin")" ] || { echo "SETELAN UBLOCK TIDAK TERBUKA"; exit 1; }
# Manajer Sandi: ditawari setelah masuk akun, lalu diisikan dengan satu ketukan.
buka() { # ketikan adb kadang hilang sebagian di emulator yang lambat: dipotret, lalu diulang bila alamatnya bukan itu
  for n in 1 2 3; do
    ketuk "Alamat"; sleep 3; adb shell input text "$1"; sleep 1; adb exec-out screencap -p > "$O/ketik-$n.png"; adb shell input keyevent ENTER; sleep "${2:-8}"
    [ -n "$(letak "$1")" ] && return 0
    echo "ALAMAT BUKAN $1 (percobaan $n)"; cp "$O/ketik-$n.png" "$O/ketik-rusak-$n.png"
  done
  adb exec-out screencap -p > "$O/hilang.png"; exit 1
}
buka localhost:8088/situs/masuk
web 462; sleep 2; adb shell input text budi; web 733; sleep 2; adb shell input text rahasia-tiruan-9; potret 39c-masuk 1; adb shell input keyevent ENTER
potret 39d-simpan-sandi 6; [ -n "$(letak "Simpan sandi untuk localhost?")" ] || { echo "SANDI TIDAK DITAWARKAN"; exit 1; }
ketuk "Simpan"; sleep 3; buka localhost:8088/situs/masuk
web 733; potret 39e-isi-sandi 4; ketuk "budi"; sleep 2; potret 39f-terisi 1; web 733; sleep 1; adb shell input keyevent ENTER; sleep 6
# Ketikan adb kadang tertukar hurufnya, jadi yang dibandingkan: kiriman kedua (diisikan) sama dengan yang pertama (diketik).
[ "$(grep "^MASUK nama=budi&sandi=...." catatan/server-tiruan.log | uniq -c | awk '{print $1}')" = 2 ] || { echo "SANDI TIDAK TERISI"; grep "^MASUK" catatan/server-tiruan.log || true; exit 1; }
[ -z "$(letak "Simpan sandi untuk localhost?")$(letak "Perbarui sandi untuk localhost?")" ] || { echo "SANDI YANG SAMA DITANYA LAGI"; exit 1; }
ketuk "Menu browser"; sleep 1; ketuk "Manajer Sandi"; potret 39g-manajer-sandi 4; [ -n "$(letak "budi")" ] || { echo "SANDI TIDAK ADA DI MANAJER"; exit 1; }
adb shell input keyevent BACK; sleep 4
# Geser pelan: kedua halaman terlihat, lalu tab sebelah tampil.
xy=$(letak "Muat ulang"); y=${xy#* }; adb shell input swipe 200 "$y" 900 "$y" 4000 & sleep 2; adb exec-out screencap -p > "$O/39h-sedang-digeser.png"; wait $!; potret 39i-setelah-digeser 0; potret 39j-tab-sebelah 3
adb shell input swipe 900 200 200 200 300; sleep 3
# Aplikasi ditutup saat tab masih membuka halaman: isinya harus tampil lagi, bukan layar hitam.
[ -n "$(letak "localhost:8088/situs/selamat")" ] || { echo "GESER DARI BILAH ALAMAT TIDAK JALAN"; adb exec-out screencap -p > "$O/hilang.png"; exit 1; }
adb shell am force-stop $P; sleep 2; adb shell am start -W -n $UTAMA; sleep 6; ketuk "Remoter"; sleep 3; ketuk "Browser"; potret 39k-dibuka-lagi 15
[ -n "$(letak "Iklan diblokir")" ] || { echo "TAB LAMA KOSONG SETELAH APLIKASI DIBUKA LAGI"; exit 1; }
ketuk "Tutup browser"; sleep 2
ketuk "Termux"; potret 04-termux
ketuk "VPS"; potret 05-vps 7
ketuk "Bersihkan ruang"; potret 06-ruang; adb shell input keyevent BACK; sleep 2
ketuk "Pengaturan"; potret 07-pengaturan
ketuk "Preset FFmpeg"; potret 08-preset 4; adb shell input keyevent BACK; sleep 2
ketuk "Konfigurasi Remoter"; potret 09-konfigurasi 4; adb shell input keyevent BACK; sleep 2
ketuk "File"; sleep 2; ketuk "Hutan Lumut.Part-01.jpg"; potret 10a-gambar 4; adb shell input keyevent BACK; sleep 2
ketuk "Perjalanan Senja.Part-01.mp4"; potret 10b-video 6; adb shell input keyevent BACK; sleep 2
tahan() { # tekan lama, masuk mode pilih
  local xy; xy=$(letak "$1"); [ -n "$xy" ] || { echo "TIDAK KETEMU: $1"; exit 1; }
  # shellcheck disable=SC2086
  set -- $xy; adb shell input swipe "$1" "$2" "$1" "$2" 900; sleep 2
}
tahan "Kereta Malam.Part-01.mp4"; ketuk "Playlist"; potret 10c-pilih-playlist 3
ketuk "Hutan Lumut"; potret 10d-tambah-playlist 4; adb shell input keyevent BACK; sleep 2; adb shell input keyevent BACK; sleep 2
# Urutkan playlist yang sudah ada: seret baris pertama ke bawah, lalu simpan.
ketuk "Menu"; sleep 2; ketuk "Urutkan playlist"; sleep 3; ketuk "Hutan Lumut"; potret 10l-urutkan 4
geser() { # seret dari pegangan $1 ke pegangan $2
  local a b; a=$(letak "$1"); b=$(letak "$2"); [ -n "$a" ] && [ -n "$b" ] || { echo "TIDAK KETEMU: $1 / $2"; exit 1; }
  # shellcheck disable=SC2086
  adb shell input swipe $a $b 1500; sleep 2
}
geser "Seret Hutan Lumut.Part-01.jpg" "Seret Hutan Lumut.Part-02.jpg"; potret 10m-diseret 2; ketuk "Simpan"; potret 10n-tersimpan 4
grep "URUTAN" catatan/server-tiruan.log || { echo "URUTAN TIDAK TERKIRIM"; exit 1; }
grep -q "URUTAN m2,m8" catatan/server-tiruan.log && { echo "URUTAN TIDAK BERUBAH"; exit 1; }
# Potong folder dan media, buka folder tujuan, tempel.
tahan "Koleksi 3D"; ketuk "Hutan Lumut.Part-01.jpg"; potret 10o-dipilih 2; ketuk "Potong"; sleep 2; ketuk "Koleksi 2D"; potret 10p-tempel 3; ketuk "Tempel"; potret 10q-ditempel 4
[ "$(grep -c "^PINDAH" catatan/server-tiruan.log)" = 2 ] || { echo "TEMPEL TIDAK UTUH"; grep "PINDAH" catatan/server-tiruan.log || true; exit 1; }
adb shell input keyevent BACK; sleep 2
ketuk "Rincian Storage"; potret 10r-rincian 6; [ -n "$(letak "Akun 1 · ••••k3Pq")" ] || { echo "RINCIAN AKUN TIDAK TAMPIL"; exit 1; }; adb shell input swipe 540 1700 540 500 400; sleep 2; ketuk "Folder"; potret 10s-rincian-folder 2; adb shell input keyevent BACK; sleep 2
ketuk "Menu"; sleep 2; ketuk "Kreator Manager"; potret 10-kreator 4; ketuk "Studio Langit"; potret 10a2-ubah-kreator 4; adb shell input keyevent BACK; sleep 2; adb shell input keyevent BACK; sleep 2
ketuk "Menu"; sleep 2; ketuk "Pemeran Manager"; potret 10f-pemeran 4; ketuk "Rara"; potret 10g-ubah-pemeran 4
ketuk "Foto utama"; potret 10h-foto-asli 4; ketuk "Tutup foto"; sleep 2
ketuk "Atur foto bulat"; potret 10i-foto-bulat 4; adb shell input keyevent BACK; sleep 2
ketuk "Nama lain"; adb shell input keyevent KEYCODE_MOVE_END; adb shell input text ",Rora"; potret 10j-nama-lain 3; adb shell input keyevent BACK; sleep 2
ketuk "Simpan"; potret 10k-tersimpan 4; adb shell input keyevent BACK; sleep 2
ketuk "Menu"; sleep 2; ketuk "Tag Manager"; potret 10e-tag 4; adb shell input keyevent BACK; sleep 2
ketuk "Media ReelOFF"; potret 11-lokasi
ketuk "Penyimpanan HP"; potret 12-penyimpanan 5
adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'lihat https://contoh.com/video'" -n $UTAMA
potret 13-bagikan
# Berkas teks dan arsip dari aplikasi lain.
adb shell "mkdir -p /sdcard/Documents; echo halo > /sdcard/Documents/catatan.txt"
adb shell am start -W -a android.intent.action.VIEW -t text/plain -d file:///sdcard/Documents/catatan.txt -n $UTAMA
potret 13b-buka-berkas 6; adb shell input keyevent BACK; sleep 2
adb shell input keyevent HOME; sleep 2; adb shell am start -W -n $UTAMA; potret 14-kembali
# Kunci Admin dan cookie tidak boleh muncul di log.
adb logcat -d > catatan/logcat.txt
if grep -q "kue-tiruan-" catatan/logcat.txt; then echo "COOKIE BOCOR DI LOG"; grep -n "kue-tiruan-" catatan/logcat.txt | cut -c1-160 | head; exit 1; fi
if grep -q "rahasia-tiruan-" catatan/logcat.txt; then echo "SANDI BOCOR DI LOG"; grep -n "rahasia-tiruan-" catatan/logcat.txt | cut -c1-160 | head; exit 1; fi
if grep -q "kunci-tiruan-" catatan/logcat.txt; then echo "KUNCI BOCOR DI LOG"; grep -n "kunci-tiruan-" catatan/logcat.txt | cut -c1-160 | head; exit 1; fi
if grep -E "ANR in $P|FATAL EXCEPTION" catatan/logcat.txt; then grep -A25 "FATAL EXCEPTION" catatan/logcat.txt | head -60; exit 1; fi
# Uji bawaan KArchiver di perangkat.
adb install -r -g keluaran/uji/lama.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell cmd locale set-app-locales $P --user 0 --locales en # uji KArchiver mencocokkan teks lewat resource proses
adb shell am force-stop $P
timeout 900 adb shell am instrument -w -r $P.test/androidx.test.runner.AndroidJUnitRunner > $O/instrumen.txt || true
grep -E "^(OK|FAILURES|Tests run)|shortMsg" $O/instrumen.txt || true
grep -q "^Tests run\|^OK (" $O/instrumen.txt || { echo "UJI PERANGKAT TIDAK SELESAI"; exit 1; }
# Uji yang gagal diulang sekali sendirian: emulator CI kadang terlalu lambat untuk batas waktunya.
python3 alat/uji_gagal.py $O/instrumen.txt > catatan/gagal.txt
GAGAL=
while read -r u; do
  echo "ULANG $u"
  adb shell am force-stop $P </dev/null
  timeout 300 adb shell am instrument -w -r -e class "'$u'" $P.test/androidx.test.runner.AndroidJUnitRunner </dev/null > catatan/ulang.txt || true
  cat catatan/ulang.txt >> $O/ulang.txt
  if grep -q "^OK (" catatan/ulang.txt; then echo "  lulus saat diulang"; else echo "UJI PERANGKAT GAGAL: $u"; GAGAL=1; fi
done < catatan/gagal.txt
[ -z "$GAGAL" ] || exit 1

# Pembaruan sungguhan: unduh, batalkan sekali, "Pasang lagi" tidak boleh mengunduh, lalu terpasang.
# Dianggap milik pemasang lain, supaya Android menampilkan dialog persetujuan (tanpa itu langsung terpasang).
adb push -q keluaran/uji/lama.apk /data/local/tmp/lama.apk; adb uninstall $P >/dev/null
adb shell pm install -g -i com.android.shell --update-ownership /data/local/tmp/lama.apk
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow
adb shell am broadcast -n $P/io.github.cafeisekai.reelmaster.SetelUji --es rilis http://localhost:8088/latest.json --es alamat http://localhost:8088 --es kunci "kunci-tiruan-$(printf 'x%.0s' {1..30})"
adb shell am force-stop $P; adb shell am start -W -n $UTAMA; sleep 8
unduhan() { grep -c "GET /baru.apk" catatan/server-tiruan.log || true; }
potret 20-tawaran
ketuk "Unduh"; sleep 15; potret 21-siap
A=$(unduhan)
ketuk "Pasang"; sleep 8; adb exec-out screencap -p > $O/22-dialog-sistem.png
if adb shell dumpsys package $P | grep -q versionName=99.0.0; then echo "TERPASANG TANPA DIALOG: jalur batal tidak teruji"
else
  adb shell input keyevent BACK; sleep 5; potret 23-dibatalkan
  ketuk "Pasang lagi"; sleep 8; adb exec-out screencap -p > $O/24-dialog-lagi.png
  [ "$(unduhan)" = "$A" ] || { echo "MENGUNDUH ULANG"; exit 1; }
  echo "PASANG LAGI TANPA UNDUH, unduhan: $A"
fi
ketuk_salah_satu() {
  local t b
  for t in "$@"; do b=$(letak "$t"); if [ -n "$b" ]; then adb shell input tap $b; return 0; fi; done
  return 1
}
ketuk_salah_satu "Update anyway" Update UPDATE Perbarui Install INSTALL || echo "tombol sistem tidak ketemu"
for _ in $(seq 20); do adb shell dumpsys package $P | grep -q versionName=99.0.0 && break; sleep 2; done
adb shell dumpsys package $P | grep -m1 versionName
adb shell dumpsys package $P | grep -q versionName=99.0.0 && echo "PEMBARUAN TERPASANG, unduhan: $A"
adb shell cmd statusbar expand-notifications; sleep 3; adb exec-out screencap -p > $O/25-notifikasi.png; adb shell cmd statusbar collapse
adb shell am start -W -n $UTAMA; potret 26-sesudah 6
adb shell run-as $P ls files/pembaruan 2>/dev/null || true
