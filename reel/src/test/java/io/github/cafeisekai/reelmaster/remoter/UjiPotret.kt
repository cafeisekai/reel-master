package io.github.cafeisekai.reelmaster.remoter

import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertIsNotEnabled
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.util.Base64
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.cafeisekai.reelmaster.Reel
import java.io.ByteArrayOutputStream
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h780dp-xhdpi")
class UjiPotret : ServerUji() {
    private fun ada(teks: String) = tunggu { layar.onAllNodesWithText(teks, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun semuaKelompok() = JSONArray()
        .put(jobJson(14, "formulir", "menunggu", src = "https://contoh.test/koleksi-pantai.zip"))
        .put(jobJson(13, "olah", "jalan", "file 2/3  48%  31.5 fps", batch = "perjalanan-2026", files = listOf("Perjalanan.001.mp4" to "siap", "Perjalanan.002.mp4" to "menunggu", "Perjalanan.003.mp4" to "menunggu")))
        .put(jobJson(12, "unduh", "antre", src = "https://contoh.test/video/arsip-keluarga-bagian-dua.mkv"))
        .put(jobJson(11, "upload", "jeda", "upload 1/2: a.mp4", batch = "dokumenter-laut", files = listOf("a.mp4" to "terupload", "b.mp4" to "siap")))
        .put(jobJson(10, "unduh", "gagal", "aria2c gagal (22): server menjawab 403 Forbidden", src = "unggah:ab12"))
        .put(jobJson(9, "selesai", "selesai", batch = "liburan-gunung"))

    private fun pasangDaftar() {
        pakaiKunci()
        jobsWs = semuaKelompok()
        pasang { LayarRemoter() }
        ada("#14")
    }

    @Test
    fun daftar_semua_kelompok_dan_konfirmasi_batal() {
        pasangDaftar()
        potret("remoter-daftar")
        layar.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("#9", substring = true))
        potret("remoter-daftar-bawah")
        layar.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("#13", substring = true))
        layar.onNodeWithText("Lihat 3 file").performScrollTo().performClick()
        potret("remoter-daftar-file")
        layar.onAllNodesWithText("Batal")[0].performClick()
        ada("File kerja di VPS dibuang")
        potretSemua("remoter-konfirmasi-batal")
    }

    @Test
    fun sembunyikan_semua_yang_selesai() {
        pakaiKunci()
        jobsWs = JSONArray(listOf(
            jobJson(9, "olah", "jalan"), jobJson(8, "selesai", "selesai", batch = "a"), jobJson(7, "upload", "gagal"),
            jobJson(6, "selesai", "selesai", batch = "b"), jobJson(5, "selesai", "selesai", batch = "c"),
        ))
        var rusak = false
        jawab = { m ->
            when {
                m.jalur == "/api/jobs/6/batal" -> balas("""{"detail":"Job tidak ada"}""", 404) // sudah disembunyikan dari HP lain
                rusak && m.jalur == "/api/jobs/5/batal" -> balas("""{"detail":"Job sedang berubah, coba lagi"}""", 409)
                m.jalur.endsWith("/batal") -> balas("""{"status":"batal"}""")
                else -> null
            }
        }
        fun dikirim() = masuk.map { it.jalur }.filter { it.endsWith("/batal") }
        fun buka() {
            layar.onNodeWithContentDescription("Menu Remoter").performClick()
            ada("Sembunyikan semua yang selesai (3)")
        }
        pasang { LayarRemoter() }
        ada("#9")
        buka()
        potret("remoter-menu")
        layar.onNodeWithText("Sembunyikan semua yang selesai (3)").performClick()
        ada("Sembunyikan 3 job selesai?")
        potret("remoter-sembunyikan-semua")
        assertEquals("belum ada yang dikirim sebelum yakin", emptyList<String>(), dikirim())
        layar.onAllNodesWithText("Sembunyikan").onLast().performClick() // tombol dialog; kartu job punya label sama
        ada("3 job selesai disembunyikan")
        assertEquals(listOf(8, 6, 5).map { "/api/jobs/$it/batal" }, dikirim())

        rusak = true
        buka()
        layar.onNodeWithText("Sembunyikan semua yang selesai (3)").performClick()
        layar.onAllNodesWithText("Sembunyikan").onLast().performClick() // tombol dialog; kartu job punya label sama
        ada("1 dari 3 job belum disembunyikan")
    }

    @Test
    fun tanpa_job_selesai_menunya_mati() {
        pakaiKunci()
        jobsWs = JSONArray(listOf(jobJson(9, "olah", "jalan")))
        pasang { LayarRemoter() }
        ada("#9")
        layar.onNodeWithContentDescription("Menu Remoter").performClick()
        layar.onNodeWithText("Sembunyikan semua yang selesai").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi", fontScale = 1.3f)
    fun huruf_besar() {
        pasangDaftar()
        potret("remoter-daftar-huruf-besar")
        Reel.kemudi.tambahJob(listOf("https://contoh.test/video/satu.mp4", "https://contoh.test/video/dua.mp4"))
        ada("Satu job per link")
        potret("remoter-tambah-huruf-besar")
    }

    @Test
    fun terputus() {
        pasangDaftar()
        PemantauJob.jedaUlang = { 60_000 }
        soket[0].close(1011, "x")
        ada("Terputus, menyambung lagi")
        potret("remoter-terputus")
        PemantauJob.jedaUlang = { 1000 }
    }

    @Test
    fun kosong_dan_menu_tambah() {
        pakaiKunci()
        pasang { LayarRemoter() }
        ada("Antrean kosong")
        potret("remoter-kosong")
        layar.onNodeWithContentDescription("Tambah").performClick()
        potretSemua("remoter-menu-tambah")
    }

    @Test
    fun tanpa_kunci() {
        pasang { LayarRemoter() }
        ada("Kunci Admin belum diisi")
        potret("remoter-tanpa-kunci")
    }

    private fun serverTambah() {
        jawab = { m ->
            when (m.jalur) {
                "/api/presets" -> balas("""{"presets":[{"id":"2D","nama":"2D"},{"id":"3D","nama":"3D"},{"id":"Real","nama":"Real"},{"id":"p1","nama":"Hemat 720p"}]}""")
                "/api/rclone" -> balas("""{"ada":true,"remotes":[{"nama":"gdrive","jenis":"drive"},{"nama":"arsip-s3","jenis":"s3"}]}""")
                "/api/rclone/telusuri" -> balas("""{"isi":[{"nama":"Koleksi 2025","folder":true,"ukuran":0},{"nama":"Koleksi 2026","folder":true,"ukuran":0},{"nama":"rekaman-acara-keluarga-besar-bagian-pertama.mkv","folder":false,"ukuran":1873741824}]}""")
                else -> null
            }
        }
    }

    @Test
    fun tambah_dari_bagikan_dan_rclone() {
        pakaiKunci()
        serverTambah()
        Reel.kemudi.tambahJob(listOf("https://contoh.test/video/satu.mp4", "https://contoh.test/video/dua.mp4"))
        pasang { LayarRemoter() }
        ada("Hemat 720p")
        potret("remoter-tambah")
        layar.onNodeWithText("rclone").performScrollTo().performClick()
        layar.onNodeWithText("Pilih dari remote rclone").performScrollTo()
        potret("remoter-tambah-rclone")
        layar.onNodeWithText("Pilih dari remote rclone").performClick()
        ada("arsip-s3")
        potret("remoter-rclone-remote")
        layar.onNodeWithText("gdrive").performClick()
        ada("Koleksi 2026")
        layar.onNodeWithText("rekaman-acara", substring = true).performClick()
        potret("remoter-rclone-isi")
        check(masuk.none { it.jalur == "/api/jobs" }) // belum ada job sebelum tombol ditekan
    }


    @Test
    fun tambah_di_mesin_lama() {
        pakaiKunci()
        Reel.kemudi.tambahJob(emptyList())
        pasang { LayarRemoter() }
        ada("perlu diperbarui")
        potret("remoter-tambah-mesin-lama")
    }

    private fun gambarContoh(): String {
        val b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val k = android.graphics.Canvas(b)
        k.drawColor(0xFF2E5266.toInt())
        val cat = android.graphics.Paint().apply { color = -1; textSize = 34f; textAlign = android.graphics.Paint.Align.CENTER }
        k.drawText("Contoh teks subtitle", 320f, 320f, cat)
        val o = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.PNG, 100, o)
        return "data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }

    @Test
    fun formulir_dan_contoh_frame() {
        pakaiKunci()
        val gambar = gambarContoh()
        jawab = { m ->
            when {
                m.jalur == "/api/jobs/14/form" -> balas(
                    """{"batch":"koleksi-pantai","kecepatan":{"pilihan":[8,10],"preset":{"2D":8,"3D":8,"Real":8},"detik":{"2D":{"8":14700,"10":10890}},"terukur":{"2D":true},"saran_di_atas":10800},"files":[{"path":"Koleksi/pantai pagi.mkv","kind":"video","subs":["ind (ass)","eng (srt)"]},{"path":"Koleksi/sampul.jpg","kind":"image","subs":[]}]}""",
                )
                m.jalur == "/api/batch/koleksi-pantai" -> balas("""{"ok":true,"error":null}""")
                m.jalur == "/api/jobs/14/names" -> balas(
                    """{"files":[{"path":"Koleksi/pantai pagi.mkv","name":"pantai pagi.mp4"},{"path":"Koleksi/sampul.jpg","name":"sampul.jpg"}],"clash":["sampul.jpg"]}""",
                )
                m.jalur == "/api/jobs/14/frame" -> balas(JSONObject().put("image", gambar).put("missing_fonts", JSONArray().put("Arial Rounded")).put("open_fonts", JSONArray("""[{"nama":"Arial","font":"Arimo"},{"nama":"Open Sans","font":"Open Sans"}]""")).toString())
                m.jalur == "/v1/sync" -> balas(
                    """{"items":[{"t":"folder","id":"f1","parent_id":"","name":"Perjalanan"},{"t":"label","id":"l1","type":"country","name":"Indonesia"},
                    {"t":"label","id":"l2","type":"tag","name":"pantai"},{"t":"label","id":"l3","type":"tag","name":"liburan"}],"next":{"rev":1,"id":""},"more":false}""",
                )
                else -> null
            }
        }
        jobsWs = JSONArray().put(jobJson(14, "formulir", "menunggu"))
        Reel.kemudi.bukaJob(14)
        pasang { LayarRemoter() }
        ada("ID bisa dipakai")
        ada("sampul.jpg")
        potret("remoter-formulir-atas")
        val daftar = { layar.onAllNodes(hasScrollToNodeAction()).onFirst() }
        layar.onNodeWithText("2D").performClick()
        ada("Perkiraan encode 4 jam 5 menit.")
        ada("Lebih dari 3 jam. Kecepatan 10 memangkasnya jadi sekitar 3 jam 2 menit, mutunya nyaris sama tetapi filenya bisa lebih besar.")
        potret("remoter-formulir-kecepatan")
        daftar().performScrollToNode(hasText("Lihat contoh frame"))
        layar.onNodeWithText("Lihat contoh frame").performClick()
        ada("Font tidak ada")
        daftar().performScrollToNode(hasText("Font tidak ada", substring = true))
        potret("remoter-contoh-frame")
        daftar().performScrollToNode(hasText("Mulai olah"))
        potret("remoter-formulir-bawah")
    }

    @Test
    fun formulir_buang_kembar() {
        pakaiKunci()
        val isi = (1..6).joinToString(",") { """{"path":"Koleksi/pantai $it.mp4","kind":"video","kelompok":"video","subs":[],"ukuran":${if (it < 4) 734003200 else 210000000 + it},"durasi":${if (it < 4) 1325 else 300 + it}${if (it < 4) ",\"kembar\":1" else ""}}""" }
        jawab = { m ->
            when {
                m.jalur == "/api/jobs/14/form" -> balas("""{"batch":"koleksi-pantai","playlist":true,"pisah":true,"urutan":true,"buang":true,"files":[$isi]}""")
                m.jalur == "/api/batch/koleksi-pantai" -> balas("""{"ok":true,"error":null}""")
                m.jalur == "/api/jobs/14/names" -> balas("""{"files":[],"clash":[]}""")
                m.jalur == "/v1/sync" -> balas("""{"items":[],"next":{"rev":1,"id":""},"more":false}""")
                else -> null
            }
        }
        jobsWs = JSONArray().put(jobJson(14, "formulir", "menunggu"))
        Reel.kemudi.bukaJob(14)
        pasang { LayarRemoter() }
        ada("6 file diolah")
        ada("3 file isinya sama.")
        potret("remoter-buang-atas")
        layar.onNodeWithText("Sisakan satu saja").performClick()
        ada("4 dari 6 file diolah")
        layar.onNodeWithText("4 dari 6 file diolah").performClick()
        ada("File yang diolah")
        layar.onNodeWithText("Koleksi/pantai 5.mp4").performClick()
        assertEquals(setOf("Koleksi/pantai 2.mp4", "Koleksi/pantai 3.mp4", "Koleksi/pantai 5.mp4"), KeadaanRemoter.formulir!!.buang)
        potret("remoter-buang-pilih")
        SimpananIsian.hapus(14)
    }

    @Test
    fun formulir_awal() {
        pakaiKunci()
        jawab = { m ->
            when (m.jalur) {
                "/api/jobs/21/form" -> if (m.metode == "POST") balas("""{"id":21}""") else balas("""{"awal":true,"batch":"senja-2026","files":[],"playlist":true,"pisah":true,"urutan":true,"kecepatan":{"pilihan":[8,10],"preset":{"2D":8,"3D":8,"Real":8},"detik":{},"terukur":{}}}""")
                "/api/batch/senja-2026" -> balas("""{"ok":true,"error":null}""")
                "/v1/sync" -> balas("""{"items":[],"more":false}""")
                else -> null
            }
        }
        jobsWs = JSONArray().put(jobJson(21, "periksa", "antre").put("formulir_awal", false)).put(jobJson(22, "unduh", "jalan", "unduh 42%  0.31 GB").put("formulir_awal", true))
        pasang { LayarRemoter() }
        ada("Formulir sudah diisi, lanjut otomatis setelah diunduh")
        ada("Ubah formulir")
        potret("remoter-formulir-awal-daftar")
        layar.onNodeWithText("Isi formulir").performClick()
        ada("Job ini belum diunduh.")
        val gulir = { teks: String -> layar.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(teks, substring = true)) }
        KeadaanRemoter.formulir!!.let { it.ubah { it.dasar = "Senja"; it.dim = "2D" } }
        gulir("Kelompokkan")
        ada("Bila tercampur, foto jadi satu album")
        potret("remoter-formulir-awal")
        gulir("Simpan formulir")
        tunggu { KeadaanRemoter.formulir!!.kurang() == null }
        potret("remoter-formulir-awal-bawah")
        layar.onNodeWithText("Simpan formulir").performClick()
        tunggu { KeadaanRemoter.tampil == Tampil.Daftar }
        assertTrue(masuk.none { it.jalur.endsWith("/names") })
    }

    @Test
    fun formulir_awal_terintip() {
        pakaiKunci()
        var selesai = false
        val isi = (1..12).map { "foto/%02d.jpg".format(it) to "foto" } + (1..3).map { "video/%02d.mp4".format(it) to "video" }
        jawab = { m ->
            when (m.jalur) {
                "/api/jobs/21/form" -> balas("""{"awal":true,"batch":"senja-2026","files":[],"playlist":true,"pisah":true,"urutan":true,"intip":{"status":"belum"},"kecepatan":{"pilihan":[8,10],"preset":{"2D":8,"3D":8,"Real":8},"detik":{},"terukur":{}}}""")
                "/api/jobs/21/intip" -> if (!selesai) balas("""{"status":"jalan"}""") else balas(JSONObject().put("status", "selesai").put("lengkap", true).put("catatan", JSONArray())
                    .put("files", JSONArray(isi.map { (p, k) -> JSONObject().put("path", p).put("kind", if (k == "foto") "image" else "video").put("kelompok", k).put("ukuran", 90_000_000) })).toString())
                "/api/jobs/21/names" -> {
                    val no = mutableMapOf<String, Int>()
                    balas(JSONObject().put("clash", JSONArray()).put("files", JSONArray(isi.map { (p, k) ->
                        JSONObject().put("path", p).put("kelompok", k).put("name", (if (k == "foto") "Senja Foto" else "Senja") + ".%03d.".format(no.merge(k, 1, Int::plus)) + p.substringAfter('.'))
                    })).toString())
                }
                "/api/batch/senja-2026" -> balas("""{"ok":true,"error":null}""")
                "/v1/sync" -> balas("""{"items":[],"more":false}""")
                else -> null
            }
        }
        jobsWs = JSONArray().put(jobJson(21, "periksa", "antre").put("formulir_awal", false))
        layar.mainClock.autoAdvance = false // garis kemajuan bergerak terus
        pasang { LayarRemoter() }
        tunggu { layar.mainClock.advanceTimeBy(100); layar.onAllNodes(hasText("Isi formulir")).fetchSemanticsNodes().isNotEmpty() }
        layar.onNodeWithText("Isi formulir").performClick()
        tunggu { layar.mainClock.advanceTimeBy(100); KeadaanRemoter.formulir?.intip?.status == "jalan" }
        layar.mainClock.advanceTimeBy(500)
        potret("remoter-formulir-intip-jalan")
        selesai = true
        tunggu { layar.mainClock.advanceTimeBy(100); KeadaanRemoter.formulir!!.terintip }
        layar.mainClock.autoAdvance = true
        KeadaanRemoter.formulir!!.let { it.ubah { it.dasar = "Senja"; it.dim = "2D" } }
        ada("12 foto, 3 video")
        tunggu { KeadaanRemoter.formulir!!.let { it.pratinjau?.untuk == it.permintaanNama } }
        potret("remoter-formulir-intip")
        val gulir = { teks: String -> layar.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(teks, substring = true)) }
        gulir("Senja.003.mp4")
        layar.onNodeWithContentDescription("Seret video/03.mp4").assertExists()
        potret("remoter-formulir-intip-nama")
        gulir("Simpan formulir")
        layar.onNodeWithText("Video dan subtitle").assertDoesNotExist()
        SimpananIsian.hapus(21)
    }

    @Test
    fun formulir_campuran() {
        pakaiKunci()
        val isi = listOf("01.jpg" to "foto", "01.mp4" to "video", "02.jpg" to "foto", "02.mp4" to "video", "gerak.gif" to "video")
        jawab = { m ->
            when (m.jalur) {
                "/api/jobs/14/form" -> balas(JSONObject().put("batch", "liburan").put("playlist", true).put("pisah", true).put("urutan", true)
                    .put("catatan", "(1 arsip di dalamnya dilewati: Arsip rusak: bonus.zip)")
                    .put("files", JSONArray(isi.map { (p, k) -> JSONObject().put("path", p).put("kind", if (p.endsWith(".mp4")) "video" else "image").put("kelompok", k).put("subs", JSONArray()) })).toString())
                "/api/batch/liburan" -> balas("""{"ok":true,"error":null}""")
                "/api/jobs/14/names" -> {
                    val b = JSONObject(m.badan)
                    val no = mutableMapOf<String, Int>()
                    val urut = b.optJSONArray("urutan").teks()
                    balas(JSONObject().put("clash", JSONArray()).put("files", JSONArray(isi.sortedBy { urut.indexOf(it.first) }.map { (p, k) ->
                        val n = no.merge(if (b.has("pisah")) k else "", 1, Int::plus)
                        JSONObject().put("path", p).put("name", b.optString(if (b.has("pisah") && k == "foto") "base_foto" else "base") + ".00$n." + p.substringAfter('.'))
                            .apply { if (b.has("pisah")) put("kelompok", k) }
                    })).toString())
                }
                "/v1/sync" -> balas("""{"items":[],"more":false}""")
                else -> null
            }
        }
        jobsWs = JSONArray().put(jobJson(14, "formulir", "menunggu"))
        Reel.kemudi.bukaJob(14)
        pasang { LayarRemoter() }
        ada("arsip di dalamnya dilewati")
        tunggu { KeadaanRemoter.formulir?.berkas != null }
        KeadaanRemoter.formulir!!.let { it.ubah { it.dasar = "Senja" } }
        val gulir = { teks: String -> layar.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(teks, substring = true)) }
        gulir("Foto dan video tercampur")
        ada("Foto jadi satu album, video jadi satu Daftar Putar.")
        ada("GIF dan WebP bergerak ikut kelompok video")
        tunggu { KeadaanRemoter.formulir!!.let { it.pratinjau?.untuk == it.permintaanNama } }
        gulir("Foto: satu album, 2 gambar")
        potret("remoter-formulir-campuran")
        gulir("Video: satu playlist, 3 file")
        gulir("Senja.003.gif")
        potret("remoter-formulir-campuran-nama")
        // Seret GIF dari nomor 3 ke nomor 1.
        // Selama jari menempel, penggulung tepi meminta bingkai terus: jam dijalankan manual.
        val pegangan = layar.onNodeWithContentDescription("Seret gerak.gif")
        val video = { KeadaanRemoter.formulir!!.urutanKini.filter { !it.endsWith(".jpg") } }
        layar.mainClock.autoAdvance = false
        pegangan.performTouchInput { down(center) }
        var langkah = 0
        while (video().first() != "gerak.gif" && langkah++ < 200) {
            pegangan.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -8f), 16) }
            layar.mainClock.advanceTimeByFrame()
        }
        layar.mainClock.advanceTimeBy(100)
        potret("remoter-formulir-seret")
        pegangan.performTouchInput { up() }
        layar.mainClock.autoAdvance = true
        layar.waitForIdle()
        assertEquals(listOf("gerak.gif", "01.mp4", "02.mp4"), KeadaanRemoter.formulir!!.urutan!!.filter { !it.endsWith(".jpg") })
        tunggu { KeadaanRemoter.formulir!!.let { it.pratinjau?.untuk == it.permintaanNama } }
        assertEquals("Senja.001.gif", KeadaanRemoter.formulir!!.pratinjau!!.berkas.single { it.path == "gerak.gif" }.nama)
        gulir("Kembalikan urutan semula")
        layar.onNodeWithText("Kembalikan urutan semula").performClick()
        gulir("Foto dan video tercampur")
        layar.onNodeWithText("Jangan dikelompokkan").performClick()
        ada("File tampil sendiri-sendiri di ReelOFF.")
        tunggu { KeadaanRemoter.formulir!!.let { it.pratinjau?.untuk == it.permintaanNama } }
        assertEquals("""{"base":"Senja"}""", masuk.last { it.jalur.endsWith("/names") }.badan)
        SimpananIsian.hapus(14)
    }

    @Test
    fun sandi_arsip() {
        pakaiKunci()
        jawab = { balas("""{"id":3}""") }
        jobsWs = JSONArray().put(jobJson(3, "ekstrak", "menunggu", "Sandi arsip belum cocok untuk bab/bab2.rar (isi - untuk melewatinya): reelctl sandi 3"))
        Reel.kemudi.bukaJob(3)
        // Kursor isian di dalam dialog membuat jam uji tidak pernah diam: majukan sendiri.
        layar.mainClock.autoAdvance = false
        pasang { LayarRemoter() }
        val batas = System.currentTimeMillis() + 10_000
        while (KeadaanRemoter.sandiUntuk == null && System.currentTimeMillis() < batas) {
            shadowOf(Looper.getMainLooper()).idle()
            layar.mainClock.advanceTimeBy(100)
            Thread.sleep(10)
        }
        layar.mainClock.advanceTimeBy(1_000)
        check(KeadaanRemoter.sandiUntuk == 3)
        // potretSemua menunggu diam, yang tidak pernah terjadi di sini.
        captureScreenRoboImage("build/potret/remoter-sandi.png")
    }

    private fun berkas(nama: String, byte: Int): Uri {
        val f = File(ApplicationProvider.getApplicationContext<android.app.Application>().cacheDir, nama)
        f.writeBytes(ByteArray(byte))
        return Uri.fromFile(f)
    }

    @Test
    fun kirim_file_lalu_kartu_kiriman() {
        pakaiKunci()
        serverTambah()
        Reel.kemudi.kirimFile(listOf(berkas("rekaman acara keluarga.mp4", 3_500_000), berkas("foto-bersama.jpg", 420_000), berkas("kosong.txt", 0)))
        pasang { LayarRemoter() }
        ada("Hemat 720p")
        ada("foto-bersama.jpg")
        potret("remoter-kirim-file")
        check(AntreanKirim.aliran().value.isEmpty()) // belum ada yang dikirim sebelum tombol ditekan
        layar.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Kirim 2 file"))
        potret("remoter-kirim-file-bawah")
        layar.onNodeWithText("Kirim 2 file").performClick()
        ada("Menunggu Wi-Fi")
        val k = AntreanKirim.aliran().value.single()
        AntreanKirim.simpan(k.copy(galat = "Ruang VPS kurang. Butuh 5,00 GB, tersedia 1,00 GB. Bersihkan di tab VPS, lalu coba lagi.", batch = "set-satu"))
        ada("Ruang VPS kurang")
        potret("remoter-kiriman-galat")
    }
}
