# Kontrak API

Acuan bersama untuk server (`reeloff-server`) dan aplikasi. Yang tertulis di sini mengikat keduanya.
Semua badan permintaan dan balasan JSON UTF-8 kecuali disebut lain. Kunci Admin: `Authorization: Bearer <kunci>`.
Kesalahan Worker: `{"error":"..."}` + isian tambahan. Kesalahan VPS (FastAPI): `{"detail":"..."}` + isian tambahan.

## Worker: https://api.cafeisekai.stream

Alamat lama tidak berubah: `GET /v1/sync?rev=&id=`, `POST /v1/rename`, `/v1/label`, `/v1/move`, `/v1/folders`, `/v1/delete`, `/v1/avatar`, `GET /v1/avatar/:id/:hash`.

### `POST /v1/creator` (baru)
Hanya label `actor`; jenis lain 400, tidak ada 404. Tambahkan `"dry":true` untuk menghitung saja.

| Permintaan | Balasan 200 |
|---|---|
| `{"action":"rename","id":1,"name":"Baru"}` | `{"id":1,"name":"Baru","media":12}`. Nama dipakai kreator lain: 409 `{"error":"Nama sudah digunakan","id":2,"name":"Baru"}`. Ganti huruf besar-kecil nama sendiri boleh |
| `{"action":"merge","id":1,"into":2}` | `{"id":2,"merged":1,"media":12}` (media kreator 1 yang pindah). Foto tujuan dipakai; bila tidak ada, foto asal |
| `{"action":"delete","ids":[1,2]}` (maks 100) | `{"deleted":2,"media":12}` (media berbeda yang terdampak) |

Dengan `dry` balasannya sama ditambah `"dry":true`, dan tidak ada yang berubah (`rename` yang bentrok tetap 409).

## Mesin VPS: https://vps.cafeisekai.stream

Alamat lama tidak berubah: `/api/status`, `/api/jobs` (GET), `/api/jobs/{id}/{jeda|lanjut|ulang|batal}`, `/api/jobs/{id}/form|names|frame|sandi`, `/api/batch/{id}`, `/api/accounts*`, `/api/upload`, `/api/sources*`, `/api/profiles`, WebSocket `/api/ws` (pesan pertama `{"key":"..."}`).
Mesin lama membalas 404 untuk alamat baru: aplikasi menampilkan "Mesin VPS perlu diperbarui".

### `GET /api/versi` (tanpa kunci)
`{"commit":"<40 huruf hex>"}`

### `GET /api/vps`
```json
{"waktu":1766650000,
 "cpu":{"persen":12.3,"inti":[10.0,14.6],"rata6jam":34.5,"cakupan":21600,"riwayat":[[1766649940,12.0]]},
 "ram":{"pakai":0,"total":0,"swap_pakai":0,"swap_total":0},
 "disk":{"pakai":0,"total":0,"sisa":0,"kerja":0,"jatah":25000000000},
 "jaringan":{"unduh":0,"unggah":0},
 "layanan":{"mesin":"active","commit":"abc1234","menyala":86400,"job":[{"id":4,"stage":"olah","note":"...","batch":"..."}]}}
```
Byte dan byte per detik. `riwayat` satu titik per menit, paling banyak 360 (6 jam), urut lama ke baru. `cakupan` = detik yang tercakup rata-rata (kurang dari 21600 sesaat setelah layanan mulai); `rata6jam` boleh null.

### `GET /api/ruang`, `POST /api/ruang/bersihkan`
```json
{"jatah":25000000000,"terpakai":0,"sisa_disk":0,
 "folder":[{"nama":"j12","job":12,"ukuran":123,"asal":"judul atau link","status":"gagal","stage":"olah","bisa_hapus":true,"alasan":""}]}
```
`status`: status job (`gagal`, `batal`, `jalan`, `antre`, `jeda`, `menunggu`, `selesai`), `tanpa_job`, atau `unggah` (kiriman HP belum selesai). `bisa_hapus` hanya untuk gagal, batal, selesai, dan tanpa_job; selain itu `alasan` terisi.
Bersihkan: `{"nama":["j12"]}` → `{"dibersihkan":["j12"],"byte":123,"ditolak":[{"nama":"j3","alasan":"..."}]}`. Semua ditolak: 409.

### rclone
`GET /api/rclone`
```json
{"ada":true,"versi":"v1.70.0",
 "remotes":[{"nama":"gdrive","jenis":"drive","isian":{"scope":"drive"},"tersimpan":["token"]}],
 "jenis":[{"id":"drive","nama":"Google Drive","cli":"rclone authorize \"drive\"",
           "isian":[{"id":"token","nama":"Token","rahasia":true,"wajib":true,"pilihan":null}]}]}
```
Formulir di aplikasi dibuat dari `jenis` ini (drive, onedrive, dropbox, mega, s3, webdav, sftp, ftp). `cli` null bila tidak butuh masuk akun. Isian rahasia tidak pernah dikirim balik; namanya ada di `tersimpan`.
- `POST /api/rclone` `{"nama","jenis","isian":{}}` → daftar seperti di atas. Nama sudah ada 409.
- `POST /api/rclone/uji` `{"nama"}` → `{"ok":true,"pesan":""}`
- `POST /api/rclone/hapus` `{"nama"}` → daftar
- `POST /api/rclone/telusuri` `{"nama","jalur":"a/b"}` → `{"isi":[{"nama":"x","folder":true,"ukuran":0}]}` (maks 1000)

Nama remote: `[A-Za-z0-9._-]{1,40}`, tidak diawali `-` atau `.`.

### yt-dlp
- `GET /api/ytdlp` → `{"versi":"2026.12.01","tinggi_maks":1080,"format":"mp4","potongan":4,"kuki":["contoh.com"]}`. `tinggi_maks` null = tanpa batas (pilihan null, 480, 720, 1080, 1440, 2160); `format`: `terbaik`, `mp4`, `mkv`; `potongan` 1–16.
- `POST /api/ytdlp` isian yang sama tanpa `versi` dan `kuki` → seperti GET
- `POST /api/ytdlp/kuki` `{"domain":"contoh.com","isi":"a=1; b=2"}`; `isi` boleh berkas Netscape; `null` menghapus → seperti GET
- `POST /api/ytdlp/perbarui` → seperti GET dengan versi baru (bisa sampai 90 detik); 409 bila sedang dipakai mengunduh

### Preset FFmpeg
`GET /api/presets`
```json
{"sibuk":false,
 "presets":[{"id":"2D","nama":"2D","bawaan":true,"diubah":false,
   "crf":36,"mbr":4000,"kecepatan":8,"tinggi":1080,"keyframe":5,"audio":160,
   "hardsub":true,"font":"Noto Sans","ukuran_font":0,"garis_tepi":-1}]}
```
Batas: `crf` 20–50, `mbr` 1000–12000, `kecepatan` 6–12, `tinggi` 480/720/1080, `keyframe` 2–10, `audio` 96–256, `ukuran_font` 0 (bawaan) atau 12–40, `garis_tepi` -1 (bawaan) atau 0–4. Bawaan: `2D`, `3D`, `Real`. `sibuk` true bila ada job berjalan.
- `POST /api/presets` seluruh isian; tanpa `id` = preset baru (id dibuat server) → daftar
- `POST /api/presets/hapus` `{"id"}`; bawaan 400 → daftar
- `POST /api/presets/kembalikan` `{"id"}` bawaan ke nilai asal → daftar
- `POST /api/presets/uji` isian preset lengkap → 202 `{"uji":"<id>"}`; ada job berjalan 409
- `GET /api/presets/uji/{id}` → `{"status":"jalan","persen":40}`, `{"status":"gagal","pesan":"..."}`, atau `{"status":"selesai","ukuran":1234567,"detik":10.0,"lama":48.2,"fps":5.0,"kbps":987}`

### Font
- `GET /api/fonts` → `{"fonts":[{"nama":"Noto Sans","berkas":null}]}`; `berkas` terisi untuk unggahan pemakai
- `POST /api/fonts?berkas=Nama.ttf` badan = isi berkas (`application/octet-stream`, `.ttf`/`.otf`, maks 20 MB) → daftar
- `POST /api/fonts/hapus` `{"berkas"}` → daftar

### Terima file dari HP
1. `POST /api/unggah` `{"berkas":[{"nama":"a.mp4","ukuran":70000000}]}` (1–500 berkas) →
   `{"id":"<hex>","potongan":32000000,"jumlah":3,"berkas":[{"nama":"a.mp4","awal":0,"jumlah":3}]}`.
   Potongan diberi nomor urut melintasi semua berkas: potongan ke-k berkas itu = `awal + k`. Berkas kosong ditolak.
   Ruang kurang: 507 `{"detail":"...","butuh":175000000,"tersedia":100000000}`.
2. `PUT /api/unggah/{id}/{n}` badan mentah persis ukuran potongan itu → `{"diterima":2,"jumlah":3}`. Potongan yang sudah ada boleh dikirim lagi. Ukuran salah 400, id tidak ada atau sudah kedaluwarsa 404.
3. `GET /api/unggah/{id}` → `{"id","potongan","jumlah","ada":[0,1],"berkas":[...]}` untuk melanjutkan.
4. `POST /api/unggah/{id}/selesai` `{"batch":null,"preset":null,"hardsub":null}` → `{"id":12}` (nomor job). Belum lengkap: 409 `{"detail":"...","kurang":[2]}`. Dipanggil dua kali mengembalikan job yang sama.
5. `POST /api/unggah/{id}/batal` → `{"id":"<hex>"}`

Kiriman yang tidak selesai dalam 24 jam dihapus.

### `POST /api/jobs` (diperluas, isian baru semuanya opsional)
`{"links":["..."],"batch":null,"alat":"otomatis","preset":null,"hardsub":null}` → `{"id":12}`.
`alat`: `otomatis`, `aria2`, `yt-dlp`, `rclone`. Link rclone berbentuk `remote:jalur/berkas`. `preset`: id preset, `null` = profil bawaan menurut dimensi di formulir. `hardsub`: `true`/`false` menimpa preset.
Job di `/api/jobs` dan `/api/ws` mendapat isian tambahan `"opsi":{"alat":"otomatis","preset":"Nama preset atau null","hardsub":null}`.

## Catatan dari server yang sudah jadi
- Job dari HP punya `src` = `["unggah:<id>"]`; tampilkan sebagai "Kiriman dari HP". Bila folder kerjanya dibersihkan, berkasnya hilang permanen dan job itu harus dikirim ulang dari HP.
- `/api/ruang`: `job` null untuk folder tanpa job atau kiriman yang belum selesai.
- OneDrive punya isian tambahan `drive_id` dan `drive_type` (tidak wajib).
- Bawaan yt-dlp: `tinggi_maks` null, `format` `terbaik`, `potongan` 1.
- Kode tambahan: 503 rclone belum terpasang, 502 telusuri atau perbarui gagal, 413 font lebih dari 20 MB, 422 bentuk isian salah (`detail` berupa daftar, bukan teks).
- `layanan.mesin` kosong bila status layanan tidak bisa dibaca.
