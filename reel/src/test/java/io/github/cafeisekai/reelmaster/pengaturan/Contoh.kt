package io.github.cafeisekai.reelmaster.pengaturan

const val AKUN = """{"blocked":null,"accounts":[{"id":"a1","name":"akun-contoh","last4":"Q7xp"},{"id":"a2","name":"cadangan","last4":"9mKd"}]}"""

const val RCLONE = """{"ada":true,"versi":"v1.70.0",
"remotes":[{"nama":"gdrive","jenis":"drive","isian":{"scope":"drive"},"tersimpan":["token"]},
 {"nama":"kantor","jenis":"sftp","isian":{"host":"contoh.com","user":"budi"},"tersimpan":["pass"]}],
"jenis":[{"id":"drive","nama":"Google Drive","cli":"rclone authorize \"drive\"","isian":[
   {"id":"token","nama":"Token","rahasia":true,"wajib":true,"pilihan":null},
   {"id":"scope","nama":"Akses","rahasia":false,"wajib":false,"pilihan":["drive","drive.readonly"]}]},
 {"id":"sftp","nama":"SFTP","cli":null,"isian":[
   {"id":"host","nama":"Host","rahasia":false,"wajib":true,"pilihan":null},
   {"id":"user","nama":"Nama pengguna","rahasia":false,"wajib":false,"pilihan":null},
   {"id":"pass","nama":"Kata sandi","rahasia":true,"wajib":false,"pilihan":null}]}]}"""

const val YTDLP = """{"versi":"2026.12.01","tinggi_maks":1080,"format":"mp4","potongan":4,"kuki":["contoh.com"]}"""

const val SUMBER = """{"sources":[{"id":"s1","name":"Situs contoh","domain":"contoh.com","tool":"aria2","connections":8,"headers":["Referer"],"cookie":true}]}"""

const val PROFIL = """{"profiles":[{"dim":"2D","crf":36,"mbr":4000,"default":true},{"dim":"3D","crf":36,"mbr":4000,"default":true},{"dim":"Real","crf":32,"mbr":5000,"default":true}]}"""

private fun p(id: String, nama: String, bawaan: Boolean, diubah: Boolean, crf: Int, mbr: Int, kecepatan: Int = 8) =
    """{"id":"$id","nama":"$nama","bawaan":$bawaan,"diubah":$diubah,"crf":$crf,"mbr":$mbr,"kecepatan":$kecepatan,"tinggi":1080,"keyframe":5,"audio":160,"hardsub":true,"font":"Noto Sans","ukuran_font":0,"garis_tepi":-1}"""

fun preset(sibuk: Boolean = false) = """{"sibuk":$sibuk,"presets":[${p("2D", "2D", true, false, 36, 4000)},${p("3D", "3D", true, true, 34, 4500)},${p("Real", "Real", true, false, 32, 5000)},${p("p1a2b3c4", "Hemat kuota", false, false, 40, 2000, 6)}]}"""

const val FONT = """{"fonts":[{"nama":"Noto Sans","berkas":null},{"nama":"DejaVu Sans","berkas":null},{"nama":"Huruf Saya","berkas":"Huruf-Saya.ttf"}]}"""
