package io.github.cafeisekai.reelmaster.remoter

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun sama(harap: String, asli: String) = assertEquals(JSONObject(harap).toString().let { urut(JSONObject(it)) }, urut(JSONObject(asli)))
private fun urut(o: JSONObject): String = o.keys().asSequence().sorted().joinToString(",", "{", "}") { k ->
    val v = o.get(k)
    "$k:" + if (v is JSONObject) urut(v) else v.toString()
}

class UjiTambah : ServerUji() {
    private fun pos() = masuk.filter { it.metode == "POST" && it.jalur == "/api/jobs" }

    @Test
    fun badan_satu_job_bersama() {
        pakaiKunci()
        jawab = { balas("""{"id":12}""") }
        val k = KeadaanTambah()
        k.teks = " https://a.test/1 \n\nhttps://a.test/1\nyt:https://b.test/2"
        k.batch = " set-satu "
        k.alat = "yt-dlp"
        k.opsi.preset = "p1"
        k.opsi.hardsub = false
        k.kirim()
        tunggu { !k.sibuk }
        sama("""{"links":["https://a.test/1","yt:https://b.test/2"],"batch":"set-satu","alat":"yt-dlp","preset":"p1","hardsub":false}""", pos().single().badan)
        assertEquals("", k.teks)
    }

    @Test
    fun satu_job_per_link_dan_yang_gagal_tetap_di_isian() {
        pakaiKunci()
        jawab = { if (it.badan.contains("/2")) balas("""{"detail":"Link tidak dikenali: x"}""", 400) else balas("""{"id":1}""") }
        val k = KeadaanTambah()
        k.teks = "https://a.test/1\nhttps://a.test/2\nhttps://a.test/3"
        k.perLink = true
        k.batch = "diabaikan"
        k.kirim()
        tunggu { !k.sibuk }
        sama("""{"links":["https://a.test/1"],"batch":null,"alat":"otomatis","preset":null,"hardsub":null}""", pos()[0].badan)
        assertEquals("https://a.test/2\nhttps://a.test/3", k.teks)
        assertEquals("1 job sudah dibuat, 2 link belum: Link tidak dikenali: x", k.galat)
    }

    @Test
    fun mesin_lama_tetap_bisa_tambah_job() = runBlocking {
        pakaiKunci()
        jawab = { if (it.jalur == "/api/jobs") balas("""{"id":3}""") else null }
        val k = KeadaanTambah()
        k.opsi.muat()
        assertTrue(k.opsi.mesinLama)
        k.teks = "https://a.test/1"
        k.kirim()
        tunggu { !k.sibuk }
        sama("""{"links":["https://a.test/1"],"batch":null}""", pos().single().badan)
    }

    @Test
    fun penelusur_rclone_membuat_link() = runBlocking {
        pakaiKunci()
        jawab = { balas("""{"isi":[{"nama":"Musim 1","folder":true,"ukuran":0}]}""") }
        val k = KeadaanTambah()
        k.remote = "gdrive"
        assertEquals("gdrive:", k.linkRclone(null))
        k.jalur = "koleksi/a b"
        k.telusuri()
        sama("""{"nama":"gdrive","jalur":"koleksi/a b"}""", masuk.single().badan)
        assertEquals("gdrive:koleksi/a b/Musim 1", k.linkRclone(k.isi!!.single().nama))
        assertTrue(k.naik())
        assertEquals("koleksi", k.jalur)
        assertTrue(k.naik())
        assertTrue(k.naik())
        assertNull(k.remote)
        assertTrue(!k.naik())
        k.terima(emptyList())
        assertEquals("Tidak ada link di teks itu", k.galat)
    }
}

class UjiFormulir : ServerUji() {
    private fun server(playlist: Boolean = false, kelompok: List<String> = emptyList(), kecepatan: Boolean = false, simpan: () -> MockResponse = { balas("""{"id":5}""") }) {
        jawab = { m ->
            when (m.jalur) {
                "/api/jobs/5/form" ->
                    if (m.metode == "GET") balas("""{"batch":"awal",${if (playlist) "\"playlist\":true," else ""}${if (kecepatan) "\"kecepatan\":{\"pilihan\":[8,10],\"preset\":{\"2D\":8}}," else ""}${if (kelompok.isEmpty()) "" else "\"pisah\":true,\"urutan\":true,"}"files":[{"path":"a.mkv","kind":"video",${kelompok.getOrNull(0)?.let { "\"kelompok\":\"$it\"," }.orEmpty()}"subs":["ind","eng"]},{"path":"b.jpg","kind":"image",${kelompok.getOrNull(1)?.let { "\"kelompok\":\"$it\"," }.orEmpty()}"subs":[]}]}""")
                    else simpan()
                "/api/jobs/5/names" -> balas("""{"files":[{"path":"a.mkv","name":"Judul.001.mp4"}],"clash":[]}""")
                "/api/jobs/5/frame" -> balas("""{"image":"data:image/jpeg;base64,AAAA","missing_fonts":["Font X"]}""")
                "/v1/sync" -> balas(
                    """{"items":[{"t":"folder","id":"f1","parent_id":"","name":"Koleksi"},{"t":"label","id":"l1","type":"tag","name":"baru"}],
                        "next":{"rev":1,"id":"x"},"more":false,"head":1}""",
                )
                else -> null
            }
        }
    }

    @Test
    fun badan_formulir_tepat_dan_isian_tersimpan_sampai_terkirim() = runBlocking {
        pakaiKunci()
        server()
        val f = KeadaanFormulir(5)
        f.muat()
        f.muatFolder()
        assertEquals("awal", f.batch)
        assertEquals(listOf("baru"), f.katalog!!.label["tag"])
        f.ubah {
            f.batch = "set-baru"
            f.folder = "f1"
            f.dim = "2D"
            f.dasar = "Judul"
            f.label = mapOf("tag" to "a, b", "country" to "Jepang")
        }
        f.pilihTrack("a.mkv", 1)

        // Aplikasi ditutup lalu dibuka lagi.
        val lagi = KeadaanFormulir(5)
        lagi.muat()
        lagi.muatFolder()
        assertEquals("set-baru", lagi.batch)
        assertEquals("f1", lagi.folder)
        assertEquals(mapOf("a.mkv" to 1), lagi.subs)
        assertEquals("Menunggu pemeriksaan ID batch", lagi.kurang())
        lagi.cekBatch = "set-baru" to null
        assertEquals("Menunggu pratinjau nama", lagi.kurang())
        lagi.muatNama()
        assertNull(lagi.kurang())
        lagi.kirim()
        tunggu { !lagi.sibuk }

        val badan = masuk.single { it.metode == "POST" && it.jalur == "/api/jobs/5/form" }.badan
        assertEquals(
            """{"batch":"set-baru","folder_id":"f1","dim":"2D","base":"Judul","labels":[{"type":"country","name":"Jepang"},{"type":"tag","name":"a"},{"type":"tag","name":"b"}],"subs":{"a.mkv":1}}""",
            badan,
        )
        sama("""{"base":"Judul"}""", masuk.last { it.jalur == "/api/jobs/5/names" }.badan)
        assertNull(SimpananIsian.ambil(5))
    }

    @Test
    fun sakelar_playlist_bawaan_menyala_dan_diingat() = runBlocking {
        pakaiKunci()
        server(playlist = true)
        val f = KeadaanFormulir(5)
        f.muat()
        assertEquals("tanpa nama dasar", false to false, f.bisaPlaylist to f.badan().has("playlist"))
        f.ubah { f.dasar = "Judul" }
        assertTrue(f.bisaPlaylist)
        assertEquals(true, f.badan().getBoolean("playlist"))
        f.ubah { f.playlist = false }
        val lagi = KeadaanFormulir(5)
        lagi.muat()
        assertEquals(false, lagi.badan().getBoolean("playlist"))
        f.berkas = f.berkas!!.take(1)
        assertEquals("satu file", false, f.badan().has("playlist"))
        SimpananIsian.hapus(5)
    }

    @Test
    fun campuran_dipisah_dengan_nama_sendiri_sendiri() = runBlocking {
        pakaiKunci()
        server(playlist = true, kelompok = listOf("video", "foto"))
        val f = KeadaanFormulir(5)
        f.muat()
        assertTrue(f.campuran && f.pisah)
        assertEquals("", f.namaFoto)
        f.ubah { f.dasar = "Judul" }
        assertEquals("nama foto mengikuti", "Judul Foto", f.badan().getString("base_foto"))
        assertEquals(true to false, f.badan().getBoolean("pisah") to f.badan().has("playlist"))
        f.muatNama()
        sama("""{"base":"Judul","pisah":true,"base_foto":"Judul Foto"}""", masuk.last { it.jalur == "/api/jobs/5/names" }.badan)
        f.cekBatch = "awal" to null
        f.ubah { f.dim = "2D"; f.dasarFoto = "" }
        assertEquals("nama foto berubah, pratinjau basi", "Menunggu pratinjau nama", f.kurang())
        val lagi = KeadaanFormulir(5)
        lagi.muat()
        assertEquals("sengaja dikosongkan tetap kosong", "", lagi.badan().getString("base_foto"))

        lagi.ubah { lagi.kelompokkan = Kelompokkan.CAMPUR }
        assertEquals(false to true, lagi.badan().has("pisah") to lagi.badan().getBoolean("playlist"))
        lagi.ubah { lagi.kelompokkan = Kelompokkan.JANGAN }
        val terakhir = KeadaanFormulir(5)
        terakhir.muat()
        assertEquals(false to false, terakhir.badan().has("pisah") to terakhir.badan().getBoolean("playlist"))
        SimpananIsian.hapus(5)
    }

    @Test
    fun formulir_awal_dikirim_tanpa_isi_job_dan_bisa_diubah() = runBlocking {
        pakaiKunci()
        var isian = ""
        jawab = { m ->
            if (m.jalur != "/api/jobs/5/form") null
            else if (m.metode == "GET") balas("""{"awal":true,"batch":"awal","files":[],"playlist":true,"pisah":true,"urutan":true,"kecepatan":{"pilihan":[8,10],"preset":{"2D":8},"detik":{},"terukur":{},"saran_di_atas":10800}$isian}""")
            else balas("""{"id":5}""")
        }
        val f = KeadaanFormulir(5)
        f.muat()
        assertTrue(f.awal && f.pisah)
        f.ubah { f.batch = "set-satu"; f.dasar = "Senja"; f.label = mapOf("tag" to "laut, malam"); f.kecepatan = 10 }
        f.sandi = "rahasia"
        f.cekBatch = "set-satu" to null
        assertEquals("Pilih jenis 2D, 3D, atau Real", f.kurang())
        f.ubah { f.dim = "2D" }
        assertNull(f.kurang())
        assertTrue("rahasia" !in SimpananIsian.ambil(5).toString())
        f.kirim()
        tunggu { !f.sibuk }
        assertNull(f.galat)
        val b = JSONObject(masuk.last { it.metode == "POST" }.badan)
        sama(
            """{"awal":true,"batch":"set-satu","folder_id":"","dim":"2D","base":"Senja","pisah":true,"base_foto":"Senja Foto","playlist":true,"kecepatan":10,
                "sandi":"rahasia","subs":{},"labels":[{"type":"tag","name":"laut"},{"type":"tag","name":"malam"}]}""", b.toString(),
        )
        assertNull(SimpananIsian.ambil(5))

        // Dibuka lagi: isinya dari mesin, dan pilihan lain ikut terbaca.
        isian = ""","isian":{"batch":"set-satu","folder_id":"","dim":"3D","base":"Senja","base_foto":"Senja Foto","pisah":true,"playlist":true,"kecepatan":null,"labels":[{"type":"tag","name":"laut"},{"type":"tag","name":"malam"}]}"""
        val lagi = KeadaanFormulir(5)
        lagi.muat()
        assertEquals(listOf("set-satu", "3D", "Senja", "laut, malam"), listOf(lagi.batch, lagi.dim, lagi.dasar, lagi.label["tag"]))
        assertNull("tetap mengikuti nama dasar", lagi.dasarFoto)
        assertEquals(Kelompokkan.PISAH, lagi.kelompokkan)
        for ((p, m, harap) in listOf(Triple(false, true, Kelompokkan.CAMPUR), Triple(false, false, Kelompokkan.JANGAN))) {
            isian = ""","isian":{"batch":"b","dim":"2D","base":"X","pisah":$p,"playlist":$m,"labels":[]}"""
            val k = KeadaanFormulir(5)
            k.muat()
            assertEquals(harap, k.kelompokkan)
            assertEquals(m, k.badan().getBoolean("playlist"))
            assertTrue(!k.badan().has("pisah") && !k.badan().has("sandi"))
        }
    }

    @Test
    fun intip_mengisi_nama_dan_urutan_sebelum_diunduh() = runBlocking {
        pakaiKunci()
        var intip = """{"status":"belum"}"""
        var isian = ""
        var jenis = listOf("foto", "video", "video")
        val hasil = { """{"status":"selesai","lengkap":true,"catatan":[],"files":[{"path":"a.jpg","kind":"image","kelompok":"${jenis[0]}","ukuran":1000},
            {"path":"b.mp4","kind":"video","kelompok":"${jenis[1]}","ukuran":2000},{"path":"c.mp4","kind":"video","kelompok":"${jenis[2]}","ukuran":3000}]}""" }
        jawab = { m ->
            when (m.jalur) {
                "/api/jobs/5/form" -> if (m.metode == "POST") balas("""{"id":5}""") else balas("""{"awal":true,"batch":"set-satu","files":[],"playlist":true,"pisah":true,"urutan":true,"intip":$intip$isian}""")
                "/api/jobs/5/intip" -> balas(if (m.metode == "POST") """{"status":"jalan"}""" else hasil())
                "/api/jobs/5/names" -> balas("""{"files":[{"path":"a.jpg","name":"S Foto.jpg","kelompok":"foto"},{"path":"b.mp4","name":"S.001.mp4","kelompok":"video"},{"path":"c.mp4","name":"S.002.mp4","kelompok":"video"}],"clash":[]}""")
                else -> null
            }
        }
        val f = KeadaanFormulir(5)
        f.muat()
        assertTrue(f.awal && !f.terintip)
        f.sandi = "rahasia"
        f.muatIntip()
        assertEquals("sandi hanya dikirim saat diminta", """{"ulang":false}""", masuk.first { it.metode == "POST" }.badan)
        assertTrue(f.terintip && f.campuran && f.pisah)
        assertEquals("1 foto, 2 video · 6 KB", f.intip!!.ringkas)
        f.ubah { f.dasar = "S"; f.dim = "2D"; f.batch = "set-satu" }
        f.cekBatch = "set-satu" to null
        assertEquals("Menunggu pratinjau nama", f.kurang())
        f.muatNama()
        assertNull(f.kurang())
        f.keNomor("c.mp4", 1)
        f.muatNama()
        val b = f.badan()
        assertEquals("""["a.jpg","c.mp4","b.mp4"]""", b.getJSONArray("urutan").toString())
        assertTrue(b.getBoolean("awal") && b.getBoolean("pisah") && b.getBoolean("playlist"))

        // Dibuka lagi sebelum hasil intip datang: urutan tersimpan tidak hilang walau isian lain diubah.
        val lagi = KeadaanFormulir(5)
        lagi.muat()
        assertNull(lagi.urutan)
        lagi.ubah { lagi.dasar = "S2" }
        lagi.muatIntip()
        assertEquals(listOf("a.jpg", "c.mp4", "b.mp4"), lagi.urutan)

        // Satu jenis: sakelar playlist biasa, dan mesin tetap tahu cara memisah bila ternyata campuran.
        SimpananIsian.hapus(5)
        jenis = listOf("video", "video", "video")
        intip = hasil()
        isian = ""","isian":{"batch":"b","dim":"2D","base":"X","pisah":true,"playlist":true,"labels":[],"urutan":["c.mp4","b.mp4","a.jpg"]}"""
        val satu = KeadaanFormulir(5)
        satu.muat()
        assertTrue(satu.terintip && !satu.campuran && !satu.pisah)
        assertEquals("dari mesin", listOf("c.mp4", "b.mp4", "a.jpg"), satu.urutan)
        assertTrue(satu.badan().getBoolean("pisah") && satu.badan().getBoolean("playlist"))
        satu.ubah { satu.playlist = false }
        assertTrue(!satu.badan().has("pisah") && !satu.badan().getBoolean("playlist"))

        // Gagal atau tidak lengkap: tidak menghalangi penyimpanan.
        SimpananIsian.hapus(5)
        isian = ""
        intip = """{"status":"selesai","lengkap":false,"files":[],"catatan":["a.7z: Isinya bersandi. Isi sandi arsip, lalu intip lagi"]}"""
        val sandi = KeadaanFormulir(5)
        sandi.muat()
        sandi.ubah { sandi.dim = "2D" }
        sandi.cekBatch = "set-satu" to null
        assertNull(sandi.kurang())
        val sebelum = masuk.size
        sandi.muatIntip()
        assertEquals("hasil lama tidak diminta ulang", sebelum, masuk.size)
        sandi.sandi = "rahasia"
        sandi.muatIntip(ulang = true)
        assertEquals("""{"ulang":true,"sandi":"rahasia"}""", masuk.last { it.metode == "POST" }.badan)
        assertTrue(sandi.terintip)
        SimpananIsian.hapus(5)
    }

    @Test
    fun file_kembar_dibuang_dikirim_dan_diingat() = runBlocking {
        pakaiKunci()
        var buang = true
        fun isi() = (1..4).joinToString(",") { """{"path":"$it.mkv","kind":"video","kelompok":"video","subs":[],"ukuran":1048576,"durasi":60${if (it < 4) ",\"kembar\":1" else ""}}""" }
        jawab = { m ->
            when {
                m.jalur.endsWith("/form") -> balas("""{"batch":"awal","playlist":true,"pisah":true,"urutan":true,"buang":$buang,"kecepatan":{"pilihan":[8,10],"preset":{"2D":8},"detik":{"2D":{"8":4000,"10":0}},"terukur":{},"saran_di_atas":10800},"files":[${isi()}]}""")
                m.jalur.endsWith("/names") -> balas("""{"files":[{"path":"3.mkv","name":"3.mp4"},{"path":"4.mkv","name":"4.mp4"}],"clash":[]}""")
                else -> null
            }
        }
        val f = KeadaanFormulir(5)
        f.muat()
        assertEquals("1.0 MB · 1:00 · Kembar 1", f.berkas!![0].ringkas.replace(',', '.'))
        assertEquals("1.0 MB · 1:00", f.berkas!![3].ringkas.replace(',', '.'))
        assertEquals(false, f.badan().has("buang"))
        assertEquals(1, f.masihKembar.size)
        f.ubah { f.urutan = listOf("3.mkv", "1.mkv", "2.mkv", "4.mkv") }
        f.sisakanSatu()
        assertEquals("yang teratas di daftar tetap ada", setOf("1.mkv", "2.mkv"), f.buang)
        assertTrue(f.masihKembar.isEmpty())
        assertEquals(2000L, f.kecepatanIkut!!.detik["2D"]!![8])
        assertEquals("sudah AV1 tetap 0", 0L, f.kecepatanIkut!!.detik["2D"]!![10])
        assertEquals("""["1.mkv","2.mkv"]""", f.badan().getJSONArray("buang").toString())
        assertEquals("urutan tetap memuat semua file", 4, f.badan().getJSONArray("urutan").length())
        f.muatNama()
        assertTrue("\"buang\"" in masuk.last { it.jalur.endsWith("/names") }.badan)
        assertEquals(listOf("3.mkv", "4.mkv"), f.barisNama().values.flatten().map { it.path })

        val lagi = KeadaanFormulir(5)
        lagi.muat()
        assertEquals(setOf("1.mkv", "2.mkv"), lagi.buang)
        lagi.ubah { lagi.buang = setOf("1.mkv", "2.mkv", "3.mkv", "4.mkv") }
        assertEquals("Sisakan minimal satu file untuk diolah", lagi.kurang())
        lagi.ubah { lagi.buang = setOf("1.mkv", "2.mkv", "3.mkv") }
        assertEquals("tinggal satu file", false, lagi.bisaPlaylist)
        buang = false
        val mesinLama = KeadaanFormulir(5)
        mesinLama.muat()
        assertEquals(emptySet<String>(), mesinLama.buang)
        SimpananIsian.hapus(5)
    }

    @Test
    fun urutan_dipindah_dikirim_dan_diingat() = runBlocking {
        assertEquals(listOf("c", "a", "b"), pindahkan(listOf("a", "b", "c"), "c", "a"))
        assertEquals(listOf("b", "c", "a"), pindahkan(listOf("a", "b", "c"), "a", "c"))
        assertEquals(listOf("a"), pindahkan(listOf("a"), "a", "z"))
        pakaiKunci()
        server(playlist = true, kelompok = listOf("video", "video"))
        val f = KeadaanFormulir(5)
        f.muat()
        f.pratinjau = Pratinjau("", listOf(NamaBaru("a.mkv", "Judul.001.mp4", ""), NamaBaru("b.jpg", "Judul.002.jpg", "")), emptyList())
        assertEquals("nama asli tidak bernomor", false, f.bisaUrut(""))
        f.ubah { f.dasar = "Judul" }
        assertTrue(f.bisaUrut(""))
        f.keNomor("b.jpg", 1)
        assertEquals("nama ikut pindah sebelum server menjawab", listOf("b.jpg" to "Judul.001.jpg", "a.mkv" to "Judul.002.mp4"), f.barisNama()[""]!!.map { it.path to it.nama })
        val lagi = KeadaanFormulir(5)
        lagi.muat()
        assertEquals("""["b.jpg","a.mkv"]""", lagi.badan().getJSONArray("urutan").toString())
        assertTrue("\"urutan\"" in lagi.permintaanNama)
        lagi.keNomor("a.mkv", 99) // sudah paling akhir
        lagi.pratinjau = f.pratinjau
        lagi.keNomor("a.mkv", 1)
        assertEquals("kembali ke urutan semula", false, lagi.badan().has("urutan"))
        lagi.keNomor("a.mkv", 2)
        SimpananIsian.simpan(5, SimpananIsian.ambil(5)!!.put("urutan", org.json.JSONArray(listOf("b.jpg", "lain.mkv"))))
        val berubah = KeadaanFormulir(5)
        berubah.muat()
        assertNull("isi job berubah", berubah.urutan)
        SimpananIsian.hapus(5)
    }

    @Test
    fun satu_jenis_dan_mesin_lama_memakai_sakelar() = runBlocking {
        pakaiKunci()
        for (kelompok in listOf(listOf("video", "video"), emptyList())) { // video + GIF, lalu mesin lama
            server(playlist = true, kelompok = kelompok)
            val f = KeadaanFormulir(5)
            f.muat()
            f.ubah { f.dasar = "Judul" }
            assertEquals(false, f.campuran)
            assertEquals(false to true, f.badan().has("pisah") to f.badan().getBoolean("playlist"))
            SimpananIsian.hapus(5)
        }
    }

    @Test
    fun kecepatan_hanya_dikirim_bila_dipilih_dan_mesin_mengenalnya() = runBlocking {
        pakaiKunci()
        server(kecepatan = true)
        val f = KeadaanFormulir(5)
        f.muat()
        assertEquals("bawaan ikut preset", false, f.badan().has("kecepatan"))
        f.ubah { f.kecepatan = 10 }
        val lagi = KeadaanFormulir(5)
        lagi.muat()
        assertEquals(10, lagi.badan().getInt("kecepatan"))
        server()
        val lama = KeadaanFormulir(5)
        lama.muat()
        assertEquals("mesin lama", false, lama.badan().has("kecepatan"))
        SimpananIsian.hapus(5)
    }

    @Test
    fun konflik_409_dijelaskan_dan_isian_tidak_dibuang() = runBlocking {
        pakaiKunci()
        server { balas("""{"detail":"Job ini tidak sedang menunggu. Segarkan antrean."}""", 409) }
        val f = KeadaanFormulir(5)
        f.muat()
        f.ubah { f.batch = "set-baru"; f.dim = "3D" }
        f.cekBatch = "set-baru" to null
        f.muatNama()
        f.kirim()
        tunggu { !f.sibuk }
        assertTrue(f.galat!!.startsWith("Job ini tidak lagi menunggu formulir"))
        assertEquals("3D", SimpananIsian.ambil(5)!!.getString("dim"))
    }

    @Test
    fun contoh_frame_mengirim_track_dan_dimensi() {
        pakaiKunci()
        server()
        val f = KeadaanFormulir(5)
        f.lihatContoh("a.mkv")
        tunggu { f.contoh["a.mkv"]?.sibuk == false }
        sama("""{"path":"a.mkv","dim":"2D","track":null}""", masuk.single().badan)
        assertEquals(listOf("Font X"), f.contoh["a.mkv"]!!.fontHilang)
    }
}
