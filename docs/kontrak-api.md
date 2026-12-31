# Kontrak API

Acuan bersama untuk server (`reeloff-server`) dan aplikasi. Yang tertulis di sini mengikat keduanya.
Semua badan permintaan dan balasan JSON UTF-8 kecuali disebut lain. Kunci Admin: `Authorization: Bearer <kunci>`.
Kesalahan Worker: `{"error":"..."}` + isian tambahan. Kesalahan VPS (FastAPI): `{"detail":"..."}` + isian tambahan.

## Worker: https://api.cafeisekai.stream

Alamat lama tidak berubah: `GET /v1/sync?rev=&id=`, `POST /v1/rename`, `/v1/label`, `/v1/move`, `/v1/folders`, `/v1/delete`, `/v1/avatar`, `GET /v1/avatar/:id/:hash`.

### `POST /v1/media` (kunci VPS)
Isian tiap media seperti sebelumnya, ditambah dua yang opsional:
- `series_id` (teks `[A-Za-z0-9._-]{1,100}`) dan `part_no` (bilangan bulat mulai 1). Harus ada keduanya atau tidak sama sekali (`null` dianggap tidak ada); selain itu 400.
- `part_no` unik dalam satu `series_id`: ganda dalam satu kiriman 400, sudah dipakai media lain 409 `{"error":"...","parts":[151]}`. Seluruh kiriman ditolak.
- Media yang id-nya sudah tercatat dilewati tanpa diubah, jadi kiriman boleh diulang.

### `POST /v1/playlist` (kunci Admin)
| Permintaan | Balasan 200 |
|---|---|
| `{"action":"add","series_id":"...","ids":["m1"]}` (maks 1000) | `{"added":1,"series_id":"...","title":"Judul","items":[{"id":"m1","name":"Judul.004.jpg","part_no":4}]}` |
| `{"action":"remove","ids":["m1"]}` (maks 1000) | `{"removed":1}`; media di luar playlist dibiarkan dan tidak dihitung |
| `{"action":"order","series_id":"...","ids":["m2","m1"]}` (seluruh isi playlist, maks 1000) | `{"ordered":2,"series_id":"...","title":"Judul","items":[{"id":"m2","name":"Judul.001.jpg","part_no":1}]}`; `items` hanya yang berubah |

- `add`: media diurutkan menurut nama, nomor lanjut dari part terbesar + 1. Judul, gaya (`.Part-01` atau `.001`), dan lebar nomor dibaca dari nama yang paling banyak dipakai part-nya. Media lama di playlist tidak berubah. Media dari playlist lain dipindahkan.
- `order`: nomor part menjadi 1, 2, 3, dan seterusnya. Nama yang memakai pola playlist ikut bernomor baru, nama yang diganti sendiri tetap. Daftar yang tidak lengkap 409.
- `"dry":true` pada `add` hanya menghitung: balasannya `{"dry":true,"series_id","title","items","conflicts":["nama bentrok"]}`.
- Nama bentrok 409 `{"error":"Nama sudah digunakan","conflicts":[...]}`; sudah ada di playlist itu 400 `{"already":["id"]}`; playlist tidak ada 404.
- `remove` mengosongkan `series_id` dan `part_no`; nama dan part lain tidak berubah.
- `rev` naik hanya untuk media yang berubah. Worker lama membalas 404 `Alamat tidak ada`.

### `POST /v1/creator` (baru)
Hanya label `actor`; jenis lain 400, tidak ada 404. Tambahkan `"dry":true` untuk menghitung saja.

| Permintaan | Balasan 200 |
|---|---|
| `{"action":"rename","id":1,"name":"Baru"}` | `{"id":1,"name":"Baru","media":12}`. Nama dipakai kreator lain: 409 `{"error":"Nama sudah digunakan","id":2,"name":"Baru"}`. Ganti huruf besar-kecil nama sendiri boleh |
| `{"action":"merge","id":1,"into":2}` | `{"id":2,"merged":1,"media":12}` (media kreator 1 yang pindah). Foto tujuan dipakai; bila tidak ada, foto asal |
| `{"action":"delete","ids":[1,2]}` (maks 100) | `{"deleted":2,"media":12}` (media berbeda yang terdampak) |

Dengan `dry` balasannya sama ditambah `"dry":true`, dan tidak ada yang berubah (`rename` yang bentrok tetap 409).

### `POST /v1/labels` (baru di 1.2.0)
Sama persis dengan `/v1/creator`, untuk semua jenis label: tambahkan `"type"` = `tag`, `character` (Pemeran), `country` (Negara), atau `actor`. Label yang jenisnya beda ditolak 400. Worker lama membalas 404 `Alamat tidak ada`.

### Pemeran dan Kreator (Pemeran sejak 1.3.0, Kreator sejak 1.4.0)
- `/v1/sync`: label Pemeran dan Kreator punya isian `person`: `null`, atau `{"bio":"","alias":["..."],"photos":[{"id","w","h","size","type"}]}`. Foto pertama = foto utama. Server lama tidak mengirimnya.
- `PUT /v1/photo/:id/:ukuran` (kunci Admin): isi gambar mentah dengan `Content-Type` JPEG, PNG, atau WebP. `id` = 16 huruf heksadesimal acak buatan aplikasi; `ukuran` = `sedang` (1280 px, maks. 1,5 MB), `kecil` (480 px, maks. 200 KB), `asli` (maks. 25 MB). Alamat yang sudah berisi tidak ditimpa, jadi aman dikirim ulang.
- `POST /v1/person` (kunci Admin): `{"id":1,"bio":"","alias":[],"photos":[{"id","w","h"}]}`. Isian yang tidak dikirim tidak berubah. Foto yang belum terunggah lengkap: 409. Bucket belum dipasang: 503.
- `GET /v1/photo/:id/:ukuran`: tanpa kunci, isinya tidak pernah berganti.
- `/v1/person` untuk Kreator di server lama ditolak 400.
- `POST /v1/avatar` juga menerima Pemeran, untuk foto bulat 256x256.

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

### `POST /v1/viewers` (Worker, kunci Admin)
Kunci penonton ReelOFF. `{"action":"list"}`, `{"action":"add","name":"HP utama"}`, `{"action":"delete","id":"..."}`, atau `{"action":"require","on":true}`. Balasan selalu `{"required":false,"viewers":[{"id","name","created_at"}]}`; `add` menambah `key`, yang hanya dikirim sekali. Mewajibkan tanpa satu kunci pun dibalas 409. Selama diwajibkan, `GET /v1/sync` butuh kunci penonton, Admin, atau VPS.

### `GET /api/transfer`, `POST /api/transfer`
Cloud Transfer: link diunduh lalu dikirim apa adanya ke akun rclone, di antrean yang terpisah dari job ReelOFF.
```json
{"links":["https://...","pikpak:Film/a.mkv"],"tujuan":"gdrive:Film/2026","akses":{"https://...":{"kuki":"..."}}}
```
Balasan `{"id":85,"tujuan":"gdrive:Film/2026"}`. `akses` opsional, sama seperti di `POST /api/jobs`. `ekstrak: true` membuka arsip sebelum dikirim, dengan `sandi` opsional. Link bisa berupa alamat rclone; isinya dialirkan langsung tanpa disimpan di disk, kecuali saat `ekstrak`.

GET membalas `{"transfer":[{"id":85,"stage":"awan","status":"jalan","note":"kirim 45%  6532/14500 MB  5.0 MB/s  sisa 26 menit","size":0,"src":["..."],"timer":false,"tujuan":"gdrive:Film/2026","ekstrak":false}]}`. Daftar yang sama ikut di pesan WebSocket sebagai `transfer`; mesin lama tidak mengirimnya. Tahapnya `periksa`, `unduh`, `ekstrak`, `awan`, `selesai`. Transfer yang menunggu sandi arsip diisi lewat `POST /api/jobs/{id}/sandi`. Nomornya satu urutan dengan job, jadi jeda, lanjut, ulang, dan batal memakai `POST /api/jobs/{id}/{perintah}`. Transfer tidak muncul di `GET /api/jobs`.

### `GET /api/rincian`, `POST /api/rincian`
```json
{"berjalan":false,"selesai":34,"total":34,"galat":null,"waktu":1798420000,
 "akun":[{"id":"a1b2c3d4e5","last4":"k3Pq","urutan":1,"item":8,"video":{"n":19,"byte":1},"gambar":{"n":0,"byte":0},"poster":{"n":0,"byte":0},
          "thumbnail":{"n":0,"byte":0},"lepas":{"n":0,"byte":0},"sementara":{"n":0,"byte":0},"sistem":{"n":0,"byte":0}}],
 "gagal":["item yang belum terbaca"],"lepas":[{"item":"...","file":"012.mp4","byte":1}]}
```
GET memberi hasil terakhir dan mulai menghitung sendiri bila belum ada atau lebih tua dari 6 jam; POST selalu menghitung ulang. Selama `berjalan`, tanya lagi tiap 1-2 detik. `waktu` null = belum pernah dihitung, `akun` kosong. `id`, `last4`, `urutan` null = akun yang kuncinya tidak ada di VPS. `lepas` = file kiriman yang tidak ada di katalog (paling banyak 200, terbesar dulu); `sementara` = potongan upload milik Archive; `sistem` = metadata Archive.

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

### Formulir job
- `GET /api/jobs/{id}/form` memuat `"playlist":true` bila mesin mengenal isian playlist. Tidak ada = mesin lama; aplikasi mematikan sakelarnya.
- `GET /api/jobs/{id}/form` memuat `"kecepatan"` bila ada video dan mesin mengenalnya: `{"pilihan":[8,10],"preset":{"2D":8,...},"detik":{"2D":{"8":14700,"10":10890},...},"terukur":{"2D":true,...},"saran_di_atas":10800}`. `detik` = perkiraan lama encode semua video.
- `GET /api/jobs/{id}/form` memuat `"pisah":true` bila mesin bisa memisah foto dan video; tiap file membawa `"kelompok":"foto"|"video"` (`foto` = gambar diam; GIF dan WebP bergerak masuk `video`). `"catatan"` (opsional) = arsip di dalam arsip atau file sumber yang dilewati.
- `POST /api/jobs/{id}/names` dan `/form` menerima `"pisah":true` dan `"base_foto"` (opsional; tanpa isian = `base` + " Foto", `""` = nama asli tanpa album). Berlaku hanya bila isinya campuran; bila satu jenis, `playlist` yang dipakai. Balasan `names` lalu memuat `kelompok` per file.
- `"buang":true` di `GET /form` (mesin sejak 1.6.0) = mesin menerima `"buang":["path",...]` di `/names` dan `/form`: file itu tidak dinamai, tidak diolah, dan dihapus dari VPS begitu job lanjut. `urutan` tetap memuat semua path. Path yang tidak ada: 409; semua dibuang: 400. Diabaikan bersama `"awal":true`.
  - Tiap file lalu juga membawa `"ukuran"` (byte), `"durasi"` (detik, hanya video), dan `"kembar":1` (nomor kelompok file yang isinya sama; tidak ada = tidak punya kembaran). File besar dibandingkan lewat ukuran dan 16 potongan isinya.
- `"urutan":true` di `GET /form` = mesin menerima `"urutan":["path",...]` di `/names` dan `/form`: semua path menurut urutan buatan pemakai. Isinya tidak cocok dengan isi job: 409.
- Dipisah: tiap kelompok berisi lebih dari satu file mendapat `series_id` sendiri dan `part_no` mulai dari 1. ID media tetap mengikuti urutan file di job.
- Formulir lebih awal (mesin sejak 1.4.0): selama job di tahap `periksa`, `unduh`, atau `ekstrak`, `/api/jobs` dan `/api/ws` memuat `"formulir_awal":false|true` (belum/sudah diisi). Tidak ada = mesin lama atau di luar tahapnya.
  - `GET /form` lalu membalas `"awal":true`, `"files":[]`, dan `"isian":{...}` bila sudah pernah diisi. `isian` juga ada di formulir biasa bila isian awalnya ternyata tidak cocok; alasannya di `catatan`.
  - `POST /form` dengan `"awal":true` menyimpan isian tanpa memulai olah. Boleh diulang sampai tahap formulir lewat. `"sandi"` (opsional) dicoba ke setiap arsip dan tidak pernah dikembalikan. `subs` dan `urutan` diabaikan.
  - Setelah diunduh, mesin menyusun nama sendiri dan meneruskan job. Bila tidak bisa: catatan `Formulir perlu diperiksa: ...` dan job menunggu seperti biasa.
- Intip isi (mesin sejak 1.5.0), hanya di tahap `periksa`, `unduh`, dan `ekstrak`; di luar itu 409.
  - `POST /api/jobs/{id}/intip` `{"ulang":false,"sandi":""}` memulai di latar bila belum ada hasil, lalu membalas keadaannya. `GET` alamat yang sama = keadaan terbaru. `GET /form` awal memuatnya sebagai `"intip"`; tidak ada = mesin lama.
  - Keadaan: `{"status":"belum"|"jalan"}`, atau `{"status":"selesai","lengkap":true,"files":[{"path","kind","kelompok","ukuran"}],"catatan":["..."]}`. `ukuran` 0 = tidak diketahui.
  - Bila `lengkap`: `/names` sudah bisa dipakai, dan `POST /form` dengan `"awal":true` menerima `urutan`. Nama yang bentrok ditolak saat itu juga. Bila isi sebenarnya berbeda, urutan mengikuti nama file dan `catatan` job menyebutnya.
- `"catatan"` di `/api/jobs` (opsional) = file yang tidak ikut pada job yang formulirnya diisi lebih awal.
- `POST /api/jobs/{id}/sandi` boleh dipanggil berkali-kali; semua sandi yang pernah diisi dicoba ke setiap arsip. Catatan job: `Sandi arsip diperlukan untuk a.rar: reelctl sandi 3` atau `Sandi arsip belum cocok untuk …`. Untuk arsip di dalam arsip ada `(isi - untuk melewatinya)`.
- `POST /api/jobs/{id}/form` menerima `"kecepatan":8|10` (opsional, tanpa isian = ikut preset).
- `GET /api/jalur` → `{"upload":2,"maks":4,"titip":"pikpak:reel-titipan"}`; `POST` dengan `upload` dan/atau `titip` (`""` = tidak menitip, `null` = remote PikPak yang ada). Tidak ada = mesin lama.
- Catatan job saat beberapa file diunggah bersamaan: `upload 3+4/12: 003.mp4 + 004.mp4  45%  400/900 MB  2.1 MB/s  sisa 4 menit`.
- `POST /api/jobs/{id}/form` menerima `"playlist":true|false` (opsional, tanpa isian = `false`). Berlaku bila `base` terisi dan file lebih dari satu.
- `series_id` dibuat mesin sekali saat formulir disimpan dan ikut di isi formulir job, jadi kiriman per 150 dan percobaan ulang memakai ID yang sama. `part_no` = urutan file di pratinjau nama; file rusak yang dilewati meninggalkan nomor kosong.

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
`akses` (opsional, mesin sejak 1.7.0): `{"<link>":{"kuki":"a=1; b=2","ua":"...","rujukan":"https://...","berkas":true}}` untuk link http di `links` yang sama. Hanya dipakai untuk link itu, tidak pernah dikirim balik, dan dihapus begitu job selesai mengunduh atau dibatalkan. `berkas` = di browser link ini berisi file; bila VPS mendapat halaman web, job gagal dengan penjelasan. Balasannya memuat `"akses":true`; tidak ada = mesin lama yang mengabaikan isian ini.

`alat`: `otomatis`, `aria2`, `yt-dlp`, `rclone`. Link rclone berbentuk `remote:jalur/berkas`. `preset`: id preset, `null` = profil bawaan menurut dimensi di formulir. `hardsub`: `true`/`false` menimpa preset.
Job di `/api/jobs` dan `/api/ws` mendapat isian tambahan `"opsi":{"alat":"otomatis","preset":"Nama preset atau null","hardsub":null}`.

## Catatan dari server yang sudah jadi
- Tahap `upload`: `note` berbentuk `upload 1/1: 001.mp4  71%  667/946 MB  1.3 MB/s  sisa 4 menit` untuk file besar (dikirim per potongan). Saat antrean IA penuh, `note` diakhiri `(terkirim 34%)` bila sebagian sudah masuk. File kecil tetap tanpa persen.
- Job dari HP punya `src` = `["unggah:<id>"]`; tampilkan sebagai "Kiriman dari HP". Bila folder kerjanya dibersihkan, berkasnya hilang permanen dan job itu harus dikirim ulang dari HP.
- `POST /api/jobs/{id}/frame` memuat `"open_fonts":[{"nama":"Arial","font":"Arimo"}]`: font subtitle yang tidak ada di MKV dan diambil dari Google Fonts. `missing_fonts` = yang akhirnya diganti Noto Sans.
- `/api/ruang`: `job` null untuk folder tanpa job atau kiriman yang belum selesai.
- OneDrive punya isian tambahan `drive_id` dan `drive_type` (tidak wajib).
- Bawaan yt-dlp: `tinggi_maks` null, `format` `terbaik`, `potongan` 1.
- Kode tambahan: 503 rclone belum terpasang, 502 telusuri atau perbarui gagal, 413 font lebih dari 20 MB, 422 bentuk isian salah (`detail` berupa daftar, bukan teks).
- `layanan.mesin` kosong bila status layanan tidak bisa dibaca.
