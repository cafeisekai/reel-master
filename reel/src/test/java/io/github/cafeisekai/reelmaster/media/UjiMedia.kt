package io.github.cafeisekai.reelmaster.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.Tab
import io.github.cafeisekai.reelmaster.UjiLayar
import io.github.cafeisekai.reelmaster.jaringan.Jaringan
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private fun gambar(warna: Int): ByteArray {
    val b = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
    Canvas(b).apply {
        drawColor(warna)
        drawCircle(110f, 50f, 34f, Paint().apply { color = 0x66ffffff })
        drawRect(0f, 110f, 160f, 160f, Paint().apply { color = 0x55000000 })
    }
    return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}

@Config(qualifiers = "w360dp-h740dp-xhdpi")
class UjiMedia : UjiLayar() {
    private val server = MockWebServer()
    private lateinit var alamat: String
    private lateinit var vm: MediaVm
    /** (jalur, badan) tiap POST. */
    private val kiriman = Collections.synchronizedList(mutableListOf<Pair<String, JSONObject>>())
    @Volatile private var luring = false
    private val unggahan = Collections.synchronizedList(mutableListOf<Triple<String, String, ByteArray>>())
    @Volatile private var gagalPut = 0
    @Volatile private var orang = "null"
    @Volatile private var balasPost: (String, JSONObject) -> Pair<Int, String> = { jalur, b ->
        200 to if (jalur == "/v1/creator") """{"media":12,"dry":${b.optBoolean("dry")}}""" else "{}"
    }

    // Dibuat di thread uji: pustaka grafis Robolectric tidak bisa dimulai dari thread server.
    private lateinit var gambarContoh: List<ByteArray>

    /** Isian playlist tiap media contoh; bawaannya tidak ada. */
    private var seri = mapOf<Int, String>()
    private var ukuran = 1_500_000L
    /** Jawaban GET /api/rincian, berurutan; yang terakhir diulang. Kosong = mesin lama. */
    @Volatile private var rincian = listOf<String>()
    private val hitungRincian = java.util.concurrent.atomic.AtomicInteger()

    private fun data(): String {
        val isi = mutableListOf<String>()
        isi += """{"t":"folder","id":"f1","parent_id":"","name":"Liburan"}"""
        isi += """{"t":"folder","id":"f2","parent_id":"","name":"Arsip Lama"}"""
        isi += """{"t":"folder","id":"f3","parent_id":"f1","name":"Pantai"}"""
        listOf("country" to "Indonesia", "actor" to "Studio Contoh", "actor" to "Kreator Dua", "character" to "Tokoh A", "tag" to "pantai", "tag" to "malam")
            .forEachIndexed { i, (jenis, nama) -> isi += """{"t":"label","id":${i + 1},"type":"$jenis","name":"$nama","avatar":${if (i == 1) "\"0011223344556677\"" else "null"},"person":${if (jenis == "character") orang else "null"}}""" }
        val nama = listOf("Contoh Klip 2.mp4", "Contoh Klip 10.mp4", "Matahari terbenam.jpg", "Rekaman panjang sekali dengan judul yang tidak muat satu baris.mp4", "Gerak.gif", "Taman kota.jpg")
        val label = listOf("1,2,5", "2,5", "1", "3,4", "6", "")
        nama.forEachIndexed { i, n ->
            val video = n.endsWith("mp4")
            isi += """{"t":"media","id":"m$i","folder_id":"","name":"$n","kind":"${if (video) "video" else "image"}","dim":"${listOf("2D", "3D", "Real")[i % 3]}",
                "item":"i","file":"m$i.${n.substringAfterLast('.')}","animated":${if (n.endsWith("gif")) 1 else 0},"width":1280,"height":720,
                "duration_ms":${if (video) 65000 * (i + 1) else "null"},"size":${ukuran * (i + 1)},"created_at":${1_760_000_000 + i},"labels":[${label[i]}]${seri[i] ?: ""}}"""
        }
        return """{"head":3,"base":"$alamat/ia","more":false,"next":{"rev":3,"id":"m:m5"},"items":[${isi.joinToString(",")}]}"""
    }

    @Before
    fun nyala() {
        File(Reel.app.filesDir, "media_katalog.json").delete()
        Reel.kemudi.sembunyikanBilah = false
        gambarContoh = listOf(0xff3d5a80, 0xff8a5a44, 0xff2a7f62, 0xff6d597a, 0xffb56576, 0xff457b9d).map { gambar(it.toInt()) }
        Gambar.dekode = Dispatchers.Main
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val jalur = request.url.encodedPath
                if (jalur == "/api/rincian") {
                    if (request.method == "POST") kiriman += jalur to JSONObject()
                    val r = rincian
                    return if (r.isEmpty()) MockResponse(code = 404, body = """{"detail":"Not Found"}""") else MockResponse(body = r[minOf(hitungRincian.getAndIncrement(), r.lastIndex)])
                }
                if (request.method == "POST") {
                    val badan = JSONObject(request.body!!.utf8())
                    kiriman += jalur to badan
                    val (kode, isi) = balasPost(jalur, badan)
                    return MockResponse(code = kode, body = isi)
                }
                if (request.method == "PUT") {
                    val b = request.body!!.toByteArray()
                    unggahan += Triple(jalur, request.headers["Content-Type"].orEmpty(), b)
                    return MockResponse(code = if (gagalPut-- > 0) 500 else 200, body = "{}")
                }
                if (jalur == "/v1/sync") return if (luring) MockResponse(code = 500, body = "{}") else MockResponse(body = data())
                val n = Regex("\\d+").find(jalur.substringAfterLast('/').ifEmpty { "0" })?.value?.toIntOrNull() ?: 1
                return MockResponse.Builder().addHeader("Content-Type", "image/png").body(Buffer().write(gambarContoh[n % gambarContoh.size])).build()
            }
        }
        server.start()
        alamat = server.url("/").toString().trimEnd('/')
        Reel.setelan.alamatWorker.atur(alamat)
        Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, "k".repeat(40))
    }

    @After
    fun mati() = server.close()

    private fun buka() {
        pasang {
            vm = viewModel { MediaVm() }
            LayarMedia {}
        }
    }

    private fun tunggu(syarat: () -> Boolean) = layar.waitUntil(15_000) {
        shadowOf(Looper.getMainLooper()).idle()
        syarat()
    }

    /**
     * Kursor isian di dalam dialog membuat Compose tidak pernah "diam" di Robolectric: jam dijalankan manual, dialog
     * hanya dipotret (tidak bisa diketik dari uji), dan simpannya dipanggil langsung ke [MediaVm].
     */
    private fun potretDialogTeks(nama: String, buka: () -> Unit) {
        layar.mainClock.autoAdvance = false
        buka()
        layar.mainClock.advanceTimeBy(1_000)
        captureScreenRoboImage("build/potret/$nama.png")
        layar.runOnUiThread { vm.tutup() }
        layar.mainClock.advanceTimeBy(1_000)
        layar.mainClock.autoAdvance = true
        layar.waitForIdle()
    }

    private fun tungguTeks(teks: String) = tunggu { layar.onAllNodesWithText(teks, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun muat() {
        buka()
        tungguTeks("Contoh Klip 2.mp4")
        jeda()
    }

    /** Beri waktu gambar kecil termuat sebelum dipotret. */
    private fun jeda() {
        repeat(6) {
            Thread.sleep(150)
            layar.waitForIdle()
        }
    }

    private fun ket(teks: String): SemanticsNodeInteraction = layar.onNodeWithContentDescription(teks)
    private fun teks(t: String): SemanticsNodeInteraction = layar.onNodeWithText(t)

    private fun kirimanKe(jalur: String): List<JSONObject> {
        tunggu { kiriman.any { it.first == jalur } }
        tunggu { !vm.sibuk }
        return kiriman.filter { it.first == jalur }.map { it.second }
    }

    private fun tahan(nama: String) = teks(nama).performTouchInput { longClick() }

    private fun JSONArray.teks() = (0 until length()).map { getString(it) }

    private fun daftar() {
        vm.gantiKisi(false)
        layar.waitForIdle()
    }

    @Test
    fun tanpa_kunci_tidak_menghubungi_server() {
        Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, "")
        buka()
        teks("Belum ada kunci Admin").assertExists()
        potret("media_tanpa_kunci")
        assertEquals(0, server.requestCount)
        teks("Isi kunci Admin").performClick()
        assertEquals(Tab.PENGATURAN, Reel.kemudi.tab)
        Reel.kemudi.ke(Tab.FILE)
    }

    @Test
    fun kisi_daftar_dan_penjelajahan() {
        muat()
        potret("media_kisi")
        daftar()
        jeda()
        potret("media_daftar")
        teks("Liburan").performClick()
        teks("Pantai").assertExists()
        potret("media_folder")
        layar.onNodeWithText("Media ReelOFF").performClick()
        teks("Arsip Lama").assertExists()
        layar.onNode(hasSetTextAction()).performTextInput("studio")
        tunggu { layar.onAllNodesWithText("Arsip Lama").fetchSemanticsNodes().isEmpty() }
        teks("Contoh Klip 10.mp4").assertExists()
        // Pilihan tampilan diingat.
        assertEquals(false, Reel.setelan.sp.getBoolean("media_kisi", true))
    }

    @Test
    fun tersimpan_tampil_saat_luring() {
        muat()
        val berkas = File(Reel.app.filesDir, "media_katalog.json")
        tunggu { berkas.exists() }
        luring = true
        vm.segarkan()
        tungguTeks("Yang tampil adalah daftar tersimpan.")
        teks("Contoh Klip 2.mp4").assertExists()
        daftar()
        jeda()
        potret("media_luring")
        assertEquals(6, muatDb(berkas).media.size)
    }

    @Test
    fun pilih_lalu_hapus_dengan_konfirmasi() {
        muat()
        tahan("Contoh Klip 2.mp4")
        teks("Contoh Klip 10.mp4").performClick()
        teks("2 dipilih").assertExists()
        assertTrue(Reel.kemudi.sembunyikanBilah)
        jeda()
        potret("media_pilih")
        ket("Hapus").performClick()
        teks("Hapus 2 media?").assertExists()
        layar.onNodeWithText("Internet Archive tidak ikut terhapus", substring = true).assertExists()
        potretSemua("media_hapus")
        teks("Hapus").performClick()
        val b = kirimanKe("/v1/delete").single()
        assertEquals(listOf("m0", "m1"), b.getJSONArray("ids").teks().sorted())
        tunggu { vm.pilih.isEmpty() }
        assertEquals(false, Reel.kemudi.sembunyikanBilah)
        tungguTeks("2 media dihapus")
    }

    @Test
    fun ganti_nama_satuan() {
        muat()
        tahan("Contoh Klip 2.mp4")
        potretDialogTeks("media_nama_satu") { ket("Ganti nama").performClick() }
        layar.runOnUiThread { vm.gantiNama("m0", "Pagi hari.mp4") }
        val b = kirimanKe("/v1/rename").single().getJSONArray("items").getJSONObject(0)
        assertEquals("m0", b.getString("id"))
        assertEquals("Pagi hari.mp4", b.getString("name"))
        tunggu { vm.pilih.isEmpty() }
    }

    @Test
    fun ganti_nama_massal_dengan_pratinjau_dan_galat_server() {
        balasPost = { _, _ -> 409 to """{"error":"Nama sudah digunakan","conflicts":["Seri.001.mp4"]}""" }
        muat()
        tahan("Contoh Klip 10.mp4")
        teks("Contoh Klip 2.mp4").performClick()
        ket("Ganti nama").performClick()
        layar.onNode(hasSetTextAction() and hasText("Judul playlist")).performTextInput("Seri")
        teks("→ Seri.Part-01.mp4").assertExists()
        teks("Judul.001").performClick()
        teks("→ Seri.002.mp4").assertExists()
        potretSemua("media_nama_massal")
        layar.onNode(androidx.compose.ui.test.hasClickAction() and hasText("Ganti nama")).performClick()
        val b = kirimanKe("/v1/rename").single()
        assertEquals("Seri", b.getJSONObject("playlist").getString("title"))
        assertEquals("number", b.getJSONObject("playlist").getString("style"))
        assertEquals(setOf("m0", "m1"), b.getJSONArray("ids").teks().toSet())
        // Gagal: lembar tetap terbuka dengan alasannya.
        tungguTeks("Nama sudah digunakan: Seri.001.mp4")
        assertNotNull(vm.jendela)
    }

    /** m2 dan m5 (gambar) satu playlist. */
    private fun pakaiPlaylist() {
        seri = mapOf(2 to ""","series_id":"s1","part_no":1""", 5 to ""","series_id":"s1","part_no":2""")
    }

    @Test
    fun ganti_nama_massal_menulis_hasil_tampilnya() {
        muat()
        layar.runOnUiThread { vm.buka(Jendela.NamaBanyak(listOf("m2", "m5"))) }
        tungguTeks("Akan tampil sebagai album")
        layar.runOnUiThread { vm.buka(Jendela.NamaBanyak(listOf("m2", "m4"))) } // GIF
        tungguTeks("Akan tampil sebagai Daftar Putar")
    }

    @Test
    fun tambah_ke_playlist_dengan_pratinjau_dan_bentrok() {
        pakaiPlaylist()
        var bentrok = """"Matahari terbenam.003.mp4""""
        balasPost = { _, b ->
            if (b.optBoolean("dry")) 200 to """{"dry":true,"items":[{"id":"m0","name":"Matahari terbenam.003.mp4","part_no":3}],"conflicts":[$bentrok]}"""
            else 200 to """{"added":1}"""
        }
        muat()
        ket("Playlist Matahari terbenam · part 1").assertExists()
        jeda()
        potret("media_playlist_kisi")
        daftar()
        layar.onNodeWithText("Playlist: Matahari terbenam · part 2", substring = true).assertExists()
        jeda()
        potret("media_playlist_daftar")
        tahan("Contoh Klip 2.mp4")
        ket("Playlist").performClick()
        teks("Album · 2 media").assertExists()
        potretSemua("media_playlist_pilih")
        teks("Album · 2 media").performClick()
        tungguTeks("1 nama sudah digunakan media lain")
        teks("→ Matahari terbenam.003.mp4 (sudah dipakai)").assertExists()
        teks("Akan tampil sebagai Daftar Putar").assertExists() // videonya mengubah album
        potretSemua("media_playlist_bentrok")
        layar.onNodeWithText("Tambahkan 1 media").assertIsNotEnabled()
        bentrok = ""
        layar.runOnUiThread { vm.siapTambahPlaylist(listOf("m0", "m2"), "s1") }
        tungguTeks("1 media sudah ada di playlist ini, dilewati.")
        tunggu { (vm.jendela as? Jendela.TambahPlaylist)?.hasil != null }
        potretSemua("media_playlist_tambah")
        teks("Tambahkan 1 media").performClick()
        val b = kirimanKe("/v1/playlist").last()
        assertEquals("add" to "s1", b.getString("action") to b.getString("series_id"))
        assertEquals(listOf("m0"), b.getJSONArray("ids").teks())
        assertEquals(false, b.has("dry"))
        tungguTeks("1 media ditambahkan ke playlist")
    }

    @Test
    fun keluarkan_dari_playlist_lalu_tawarkan_ganti_nama() {
        pakaiPlaylist()
        balasPost = { _, _ -> 200 to """{"removed":1}""" }
        muat()
        tahan("Taman kota.jpg")
        teks("Contoh Klip 2.mp4").performClick()
        ket("Playlist").performClick()
        potretSemua("media_playlist_menu")
        teks("Keluarkan dari playlist (1 media)").performClick()
        teks("Keluarkan 1 media dari playlist?").assertExists()
        potretSemua("media_playlist_keluar")
        teks("Keluarkan").performClick()
        val b = kirimanKe("/v1/playlist").single()
        assertEquals("remove", b.getString("action"))
        assertEquals(listOf("m5"), b.getJSONArray("ids").teks())
        tungguTeks("1 media dikeluarkan dari playlist")
        layar.mainClock.autoAdvance = false // kursor dialog nama tidak pernah diam di Robolectric
        teks("Ganti nama").performClick()
        layar.mainClock.advanceTimeBy(1_000)
        assertEquals(Jendela.NamaSatu("m5"), vm.jendela)
    }

    @Test
    fun playlist_di_server_lama_dijelaskan() {
        pakaiPlaylist()
        balasPost = { _, _ -> 404 to """{"error":"Alamat tidak ada"}""" }
        muat()
        layar.runOnUiThread { vm.siapTambahPlaylist(listOf("m0"), "s1") }
        tungguTeks("Server perlu diperbarui supaya playlist bisa diubah.")
    }

    @Test
    fun label_massal_hanya_mengirim_yang_diubah() {
        muat()
        tahan("Contoh Klip 2.mp4")
        teks("Contoh Klip 10.mp4").performClick()
        ket("Atur label").performClick()
        teks("Indonesia · sebagian").assertExists()
        jeda()
        potretSemua("media_label")
        teks("Studio Contoh").performClick()
        layar.onNode(hasSetTextAction() and hasText("Cari atau tambah negara")).performTextInput("Jepang")
        teks("Indonesia · sebagian").assertDoesNotExist() // pilihan menyempit mengikuti ketikan
        ket("Tambah negara").performClick()
        teks("Simpan 2 perubahan").performClick()
        val b = kirimanKe("/v1/label").single()
        assertEquals(setOf("m0", "m1"), b.getJSONArray("ids").teks().toSet())
        assertEquals("Jepang", b.getJSONArray("add").getJSONObject(0).getString("name"))
        assertEquals("country", b.getJSONArray("add").getJSONObject(0).getString("type"))
        assertEquals("Studio Contoh", b.getJSONArray("remove").getJSONObject(0).getString("name"))
        assertEquals(1, b.getJSONArray("remove").length())
    }

    @Test
    fun saringan_folder_baru_dan_pindah() {
        muat()
        ket("Urutkan dan saring").performClick()
        teks("Urutkan dan saring").assertExists()
        potretSemua("media_saring")
        teks("Gambar").performClick()
        teks("Terbaru dulu").assertDoesNotExist()
        teks("Tanggal").performClick()
        teks("Terbaru dulu").assertExists()
        vm.tutup()
        layar.waitForIdle()
        assertEquals(Saring(jenis = setOf("image")), vm.saring)
        teks("Contoh Klip 2.mp4").assertDoesNotExist()
        jeda()
        potret("media_tersaring")
        vm.saring = Saring()

        layar.mainClock.autoAdvance = false
        potretDialogTeks("media_folder_baru") { ket("Folder baru").performClick() }
        layar.runOnUiThread { vm.folderBaru("Koleksi") }
        val f = kirimanKe("/v1/folders").single()
        assertEquals("create", f.getString("action"))
        assertEquals("Koleksi", f.getString("name"))
        assertEquals("", f.getString("parent_id"))
        tungguTeks("Folder dibuat")

        tahan("Contoh Klip 2.mp4")
        ket("Potong").performClick()
        ket("Pilih dari daftar folder").performClick()
        teks("Media ReelOFF (paling atas)").assertExists()
        potretSemua("media_pindah")
        layar.onNode(hasText("Pantai") and androidx.compose.ui.test.hasClickAction()).performClick()
        val p = kirimanKe("/v1/move").single()
        assertEquals("f3", p.getString("folder_id"))
        assertEquals(listOf("m0"), p.getJSONArray("ids").teks())
    }

    @Test
    fun potong_folder_dan_media_lalu_tempel() {
        muat()
        tahan("Arsip Lama")
        teks("Contoh Klip 2.mp4").performClick()
        teks("2 dipilih").assertExists()
        jeda()
        potret("media_pilih_campur")
        teks("Potong").performClick()
        teks("1 folder dan 1 media").assertExists()
        teks("Buka folder tujuannya").assertExists()
        teks("Tempel").assertIsNotEnabled()
        // Tidak bisa ditempel di dalam dirinya sendiri.
        teks("Arsip Lama").performClick()
        layar.onNodeWithText("di dalam dirinya sendiri", substring = true).assertExists()
        teks("Tempel").assertIsNotEnabled()
        ket("Kembali").performClick()
        jeda()
        potret("media_tempel")
        teks("Liburan").performClick()
        teks("Tempel ke Liburan").assertExists()
        teks("Tempel").performClick()
        tungguTeks("1 folder dan 1 media dipindahkan ke Liburan")
        val f = kirimanKe("/v1/folders").single()
        assertEquals(listOf("update", "f2", "f1"), listOf(f.getString("action"), f.getString("id"), f.getString("parent_id")))
        assertEquals(listOf("m0"), kirimanKe("/v1/move").single().getJSONArray("ids").teks())
        assertEquals(null, vm.potongan)

        // Gagal: yang dipotong tidak hilang, jadi bisa dicoba lagi.
        balasPost = { _, _ -> 409 to """{"error":"Nama folder sudah dipakai"}""" }
        layar.runOnUiThread { vm.potong(listOf("m1")); vm.tempel("f1") }
        tungguTeks("Nama folder sudah dipakai")
        assertEquals(listOf("m1"), vm.potongan!!.media)
        ket("Batal memindahkan").performClick()
        assertEquals(null, vm.potongan)
    }

    @Test
    fun urutkan_playlist_dari_media() {
        pakaiPlaylist()
        balasPost = { _, _ -> 200 to """{"ordered":2}""" }
        muat()
        ket("Menu").performClick()
        teks("Urutkan playlist").performClick()
        teks("Album · 2 media").performClick()
        layar.onNodeWithText("Matahari terbenam · 2 media").assertExists()
        teks("Simpan").assertIsNotEnabled()
        teks("Balik").performClick()
        jeda()
        potret("media_urut")
        // Belum disimpan: keluar ditanya dulu.
        ket("Kembali").performClick()
        teks("Buang urutan baru?").assertExists()
        teks("Batal").performClick()
        teks("Simpan").performClick()
        val b = kirimanKe("/v1/playlist").single()
        assertEquals("order" to "s1", b.getString("action") to b.getString("series_id"))
        assertEquals(listOf("m5", "m2"), b.getJSONArray("ids").teks())
        tungguTeks("Urutan playlist disimpan")
        assertEquals(Tempat.Daftar, vm.tempat)

        // Dari media terpilih juga bisa.
        tahan("Taman kota.jpg")
        ket("Playlist").performClick()
        teks("Urutkan isi Matahari terbenam").performClick()
        assertEquals(Tempat.UrutPlaylist("s1"), vm.tempat)
        val y = ket("Seret Taman kota.jpg").fetchSemanticsNode().positionInRoot.y - ket("Seret Matahari terbenam.jpg").fetchSemanticsNode().positionInRoot.y
        ket("Seret Matahari terbenam.jpg").performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, y / 10)) }; up() }
        teks("Simpan").performClick()
        assertEquals(listOf("m5", "m2"), kirimanKe("/v1/playlist").last().getJSONArray("ids").teks())
    }

    private fun akunIa(urutan: Int?, item: Int, vararg isi: Pair<String, Pair<Int, Long>>) = JSONObject().put("id", urutan?.let { "a$it" }).put("urutan", urutan)
        .put("last4", urutan?.let { "k${it}Pq" }).put("item", item).apply { isi.forEach { (k, v) -> put(k, JSONObject().put("n", v.first).put("byte", v.second)) } }

    @Test
    fun rincian_storage() {
        Reel.setelan.alamatVps.atur(alamat)
        ukuran = 512L * 1024 * 1024
        val akun = JSONArray(listOf(
            akunIa(1, 4, "video" to (2 to 1_610_612_736L), "gambar" to (3 to 7_516_192_768L), "poster" to (5 to 52_428_800L), "thumbnail" to (5 to 3_145_728L), "lepas" to (2 to 199_000_000L), "sementara" to (3 to 1_540_147_964L)),
            akunIa(2, 1, "video" to (1 to 2_147_483_648L), "poster" to (1 to 98_000L), "thumbnail" to (1 to 25_000L)), akunIa(3, 0),
        ))
        val siap = JSONObject().put("berjalan", false).put("selesai", 5).put("total", 5).put("waktu", 1_766_890_000L).put("akun", akun).put("gagal", JSONArray())
            .put("lepas", JSONArray(listOf(JSONObject().put("item", "contoh-item").put("file", "012.mp4").put("byte", 150_000_000L))))
        rincian = listOf("""{"berjalan":true,"selesai":2,"total":5,"galat":null,"waktu":null,"akun":[],"gagal":[],"lepas":[]}""", siap.toString())
        muat()
        potret("media_kisi_rincian")
        ket("Rincian Storage").performClick()
        tungguTeks("Membaca isi Archive: 2 dari 5 item")
        potret("rincian_menghitung")
        tungguTeks("Akun 1 · ••••k1Pq")
        layar.onNodeWithText("10,55 GB").assertExists() // media 10,5 GB ditambah poster dan thumbnail
        teks("5 media di 4 item").assertExists()
        teks("Belum ada media di akun ini.").assertExists()
        potret("rincian_atas")
        teks("Kreator").performScrollTo().performClick()
        teks("Studio Contoh").assertExists()
        teks("Tanpa kreator").assertExists()
        teks("Bulan").performClick()
        teks("Oktober 2025").performScrollTo()
        potret("rincian_tengah")
        teks("2 file tanpa media").performScrollTo().performClick()
        teks("contoh-item/012.mp4 · 143,1 MB").assertExists()
        teks("3 potongan upload").performScrollTo()
        potret("rincian_bawah")
        ket("Hitung ulang").performClick()
        tunggu { kiriman.any { it.first == "/api/rincian" } }
        layar.onNodeWithText("Taman kota.jpg").performScrollTo().performClick()
        assertEquals("m5" to Tempat.Daftar, vm.tonton to vm.tempat)
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi", fontScale = 1.3f)
    fun rincian_storage_mesin_lama() {
        Reel.setelan.alamatVps.atur(alamat)
        muat()
        ket("Rincian Storage").performClick()
        tungguTeks("Mesin VPS perlu diperbarui supaya poster")
        teks("6 media di 1 item Archive").assertExists() // hitungan dari HP tetap tampil
        potret("rincian_mesin_lama")
    }

    @Test
    fun menu_folder_dan_kunci_salah() {
        balasPost = { _, _ -> 401 to """{"error":"Kunci salah"}""" }
        muat()
        daftar()
        ket("Menu folder Liburan").performClick()
        teks("Hapus (kosongkan dulu)").assertExists()
        potretSemua("media_menu_folder")
        potretDialogTeks("media_nama_folder") { teks("Ganti nama").performClick() }
        layar.runOnUiThread { vm.gantiNamaFolder("f1", "Cuti") }
        val b = kirimanKe("/v1/folders").single()
        assertEquals("update", b.getString("action"))
        assertEquals("f1", b.getString("id"))
        tungguTeks("Kunci Admin salah")
        teks("Pengaturan").performClick()
        tunggu { Reel.kemudi.tab == Tab.PENGATURAN }
        Reel.kemudi.ke(Tab.FILE)
    }

    @Test
    fun penampil_gambar_dan_video() {
        muat()
        teks("Matahari terbenam.jpg").performClick()
        ket("Tutup").assertExists()
        assertTrue(Reel.kemudi.sembunyikanBilah)
        jeda()
        potret("media_penampil_gambar")
        ket("Info").performClick()
        teks("1280×720").assertExists()
        potretSemua("media_info")
        vm.tutup()
        ket("Tutup").performClick()
        teks("Contoh Klip 2.mp4").performClick()
        tungguTeks("1 dari 6")
        potret("media_penampil_video")
        ket("Tutup").performClick()
        layar.waitForIdle()
        assertEquals(false, Reel.kemudi.sembunyikanBilah)
    }

    @Test
    fun kreator_manager_gabung_hapus_dan_nama_kembar() {
        balasPost = { _, b ->
            when {
                b.optString("action") == "rename" -> 409 to """{"error":"Nama sudah digunakan","id":2,"name":"Studio Contoh"}"""
                else -> 200 to """{"media":2,"dry":${b.optBoolean("dry")}}"""
            }
        }
        muat()
        ket("Menu").performClick()
        teks("Kreator Manager").performClick()
        teks("Studio Contoh").assertExists()
        jeda()
        potret("media_kreator")

        ket("Menu Kreator Dua").performClick()
        potretSemua("media_kreator_menu")
        potretDialogTeks("media_kreator_nama") { teks("Ganti nama").performClick() }
        layar.runOnUiThread { vm.gantiNamaKreator(3, "studio contoh") }
        // Nama kembar menawarkan gabung, dengan hitungan dari server.
        tungguTeks("2 media pindah dari \"Kreator Dua\" ke \"Studio Contoh\"")
        potretSemua("media_kreator_gabung")
        teks("Gabungkan").performClick()
        tunggu { kiriman.size == 3 && !vm.sibuk }
        val gabung = kiriman.map { it.second }
        assertEquals("rename", gabung[0].getString("action"))
        assertTrue(gabung[1].getBoolean("dry"))
        assertEquals(false, gabung[2].has("dry"))
        assertEquals(3, gabung[2].getInt("id"))
        assertEquals(2, gabung[2].getInt("into"))

        kiriman.clear()
        tahan("Kreator Dua")
        teks("Studio Contoh").performClick()
        ket("Hapus kreator").performClick()
        tungguTeks("2 media yang terdampak tetap ada")
        potretSemua("media_kreator_hapus")
        teks("Hapus").performClick()
        tunggu { kiriman.size == 2 && !vm.sibuk }
        assertTrue(kiriman[0].second.getBoolean("dry"))
        assertEquals("delete", kiriman[1].second.getString("action"))
        assertEquals(false, kiriman[1].second.has("dry"))
        assertEquals(setOf(2, 3), kiriman[1].second.getJSONArray("ids").let { setOf(it.getInt(0), it.getInt(1)) })
    }

    @Test
    fun tag_manager_hapus_ganti_jenis_dan_server_lama() {
        balasPost = { jalur, b -> if (jalur == "/v1/labels") 200 to """{"media":2,"dry":${b.optBoolean("dry")}}""" else 500 to "{}" }
        muat()
        ket("Menu").performClick()
        teks("Tag Manager").performClick()
        teks("2 tag").assertExists()
        teks("Studio Contoh").assertDoesNotExist()
        jeda()
        potret("media_tag")
        ket("Menu pantai").performClick()
        teks("Ganti foto").assertDoesNotExist()
        teks("Hapus").performClick()
        tungguTeks("Label ini hilang dari semua media. 2 media yang terdampak tetap ada")
        potretSemua("media_tag_hapus")
        teks("Hapus").performClick()
        tunggu { kiriman.size == 2 && !vm.sibuk }
        assertTrue(kiriman.all { (jalur, b) -> jalur == "/v1/labels" && b.getString("type") == "tag" && b.getJSONArray("ids").getInt(0) == 5 })
        assertEquals(listOf(true, false), kiriman.map { it.second.has("dry") })

        kiriman.clear()
        teks("Pemeran").assertDoesNotExist()
        teks("Negara").performClick()
        layar.runOnUiThread { vm.gantiNamaKreator(1, "Inggris") }
        tunggu { kiriman.size == 1 && !vm.sibuk }
        assertEquals("country", kiriman[0].second.getString("type"))
        // Ketuk = lihat medianya, lalu kembali ke layar ini.
        teks("Indonesia").performClick()
        teks("2 media").assertExists()
        ket("Kembali").performClick()
        teks("Tag Manager").assertExists()

        balasPost = { _, _ -> 404 to """{"error":"Alamat tidak ada"}""" }
        ket("Menu Indonesia").performClick()
        teks("Hapus").performClick()
        tungguTeks("Server perlu diperbarui supaya label ini bisa diubah.")
    }

    /** PNG transparan 1500x2400: kotak merah di tengah. */
    private fun fotoPng(): android.net.Uri {
        val g = Bitmap.createBitmap(1500, 2400, Bitmap.Config.ARGB_8888)
        Canvas(g).drawOval(300f, 200f, 1200f, 2200f, Paint().apply { color = 0xffb56576.toInt() })
        val f = File(Reel.app.filesDir, "pilihan.png")
        f.outputStream().use { g.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return android.net.Uri.fromFile(f)
    }

    @Test
    fun pemeran_bio_alias_dan_foto_disimpan() {
        orang = """{"bio":"Bio lama","alias":["Lala"],"photos":[{"id":"00000000000000a1","w":800,"h":1200,"size":900000}]}"""
        muat()
        ket("Menu").performClick()
        teks("Pemeran Manager").performClick()
        layar.runOnUiThread { vm.cariKreator = "lala" }
        teks("Tokoh A").assertExists() // ketemu lewat nama lain
        jeda()
        potret("media_pemeran")
        teks("Tokoh A").performClick()
        val isian = (vm.tempat as Tempat.UbahPemeran).isian
        assertEquals(false, isian.berubah)
        val asli = File(fotoPng().path!!).readBytes()
        layar.runOnUiThread { vm.tambahFoto(isian, fotoPng()) }
        tunggu { isian.foto.size == 2 && isian.kerja == null }
        assertEquals(1500 to 2400, isian.foto[1].let { it.lebar to it.tinggi })
        val siap = isian.siap[isian.foto[1].id]!!
        for ((ukuran, sisi) in listOf("sedang" to 1280, "kecil" to 480)) {
            val b = android.graphics.BitmapFactory.decodeFile(siap.berkas[ukuran]!!.path)
            assertEquals(sisi, b.height)
            assertEquals("transparansi $ukuran", 0, b.getPixel(2, 2) ushr 24)
        }
        // Foto baru dijadikan utama lewat seret, lalu keluar tanpa menyimpan ditanya dulu.
        layar.runOnUiThread {
            isian.foto = isian.foto.reversed()
            isian.bio = " Bio baru\nbaris dua "
            isian.teksAlias = "Lala, lili, LALA, Tokoh A,"
        }
        jeda()
        potret("media_pemeran_ubah")
        ket("Kembali").performClick()
        teks("Buang perubahan?").assertExists()
        teks("Batal").performClick()

        // Unggahan pertama putus: isian tetap ada, dan yang sudah terkirim tidak diulang.
        layar.runOnUiThread { vm.simpanPemeran(isian) }
        tunggu { kiriman.size == 2 && !vm.sibuk }
        assertEquals(listOf("sedang", "kecil", "asli"), unggahan.map { it.first.substringAfterLast('/') })
        assertEquals(listOf("image/webp", "image/webp", "image/png"), unggahan.map { it.second })
        assertTrue(asli.contentEquals(unggahan[2].third))
        val (jalur, b) = kiriman[0]
        assertEquals("/v1/person", jalur)
        assertEquals("Bio baru\nbaris dua", b.getString("bio"))
        assertEquals("""["Lala","lili"]""", b.getJSONArray("alias").toString())
        assertEquals(listOf(isian.foto[0].id, "00000000000000a1"), b.getJSONArray("photos").let { p -> listOf(0, 1).map { p.getJSONObject(it).getString("id") } })
        val bulat = java.util.Base64.getDecoder().decode(kiriman[1].second.getString("data"))
        assertEquals("/v1/avatar", kiriman[1].first)
        assertEquals("image/webp", jenisGambar(bulat))
        assertTrue(bulat.size < MAKS_FOTO)
        assertEquals(Tempat.Pemeran, vm.tempat)
    }

    @Test
    fun pemeran_unggahan_putus_dilanjutkan_dan_server_lama() {
        muat()
        layar.runOnUiThread { vm.bukaPengelola(Tempat.Pemeran); vm.ubahPemeran(4) }
        val isian = (vm.tempat as Tempat.UbahPemeran).isian
        layar.runOnUiThread { vm.tambahFoto(isian, fotoPng()) }
        tunggu { isian.foto.size == 1 && isian.kerja == null }
        gagalPut = 1
        layar.runOnUiThread { vm.simpanPemeran(isian) }
        tunggu { unggahan.size == 1 && !vm.sibuk }
        assertEquals(0, kiriman.size)
        assertTrue(vm.tempat is Tempat.UbahPemeran)
        balasPost = { _, _ -> 404 to """{"error":"Alamat tidak ada"}""" }
        layar.runOnUiThread { vm.simpanPemeran(isian) }
        tungguTeks("Server perlu diperbarui supaya bio dan foto bisa disimpan.")
        tunggu { !vm.sibuk }
        assertEquals(4, unggahan.size)
        balasPost = { _, _ -> 200 to "{}" }
        layar.runOnUiThread { vm.simpanPemeran(isian) }
        tunggu { vm.tempat == Tempat.Pemeran && !vm.sibuk }
        assertEquals("yang sudah terkirim tidak diulang", 4, unggahan.size)

        // Potongan bulat buatan sendiri tidak ditimpa saat menyimpan.
        layar.runOnUiThread { vm.ubahPemeran(4) }
        val lagi = (vm.tempat as Tempat.UbahPemeran).isian
        layar.runOnUiThread { vm.tambahFoto(lagi, fotoPng()) }
        tunggu { lagi.foto.size == 1 && lagi.kerja == null }
        kiriman.clear()
        layar.runOnUiThread { vm.aturBulat(lagi) }
        tunggu { vm.tempat is Tempat.Potong }
        layar.waitForIdle()
        teks("Simpan foto").performScrollTo().performClick()
        tunggu { vm.tempat is Tempat.UbahPemeran && !vm.sibuk }
        layar.runOnUiThread { vm.simpanPemeran(lagi) }
        tunggu { vm.tempat == Tempat.Pemeran && !vm.sibuk }
        assertEquals(listOf("/v1/avatar", "/v1/person"), kiriman.map { it.first })
    }

    @Test
    fun ketuk_kreator_menyaring_dan_server_lama() {
        balasPost = { _, _ -> 404 to """{"error":"Alamat tidak ada"}""" }
        muat()
        vm.tempat = Tempat.Kreator
        layar.waitForIdle()
        ket("Menu Studio Contoh").performClick()
        teks("Hapus").performClick()
        tungguTeks("Server perlu diperbarui")
        potretSemua("media_server_lama")
        vm.tutup()
        teks("Studio Contoh").performClick()
        teks("Foto bulat yang sekarang tetap dipakai.").assertExists()
        jeda()
        potret("media_kreator_ubah")
        teks("Lihat 2 media").performClick()
        teks("2 media").assertExists()
        teks("Matahari terbenam.jpg").assertDoesNotExist()
        jeda()
        potret("media_milik_kreator")
        ket("Kembali").performClick()
        teks("Urut nama").assertExists()
    }

    @Test
    fun kreator_bio_dan_foto_tanpa_menimpa_foto_bulat() {
        muat()
        layar.runOnUiThread { vm.bukaPengelola(Tempat.Kreator); vm.ubahPemeran(2) }
        val isian = (vm.tempat as Tempat.UbahPemeran).isian
        layar.runOnUiThread { isian.bio = "Studio kecil"; vm.tambahFoto(isian, fotoPng()) }
        tunggu { isian.foto.size == 1 && isian.kerja == null }
        layar.runOnUiThread { vm.simpanPemeran(isian) }
        tungguTeks("Kreator disimpan")
        assertEquals(listOf("/v1/person"), kiriman.map { it.first })
        assertEquals("Studio kecil", kiriman[0].second.getString("bio"))
        assertEquals(Tempat.Kreator, vm.tempat)

        // Kreator tanpa foto bulat mendapat yang otomatis.
        kiriman.clear()
        layar.runOnUiThread { vm.ubahPemeran(3) }
        val dua = (vm.tempat as Tempat.UbahPemeran).isian
        layar.runOnUiThread { vm.tambahFoto(dua, fotoPng()) }
        tunggu { dua.foto.size == 1 && dua.kerja == null }
        layar.runOnUiThread { vm.simpanPemeran(dua) }
        tunggu { vm.tempat == Tempat.Kreator && !vm.sibuk }
        assertEquals(listOf("/v1/person", "/v1/avatar"), kiriman.map { it.first })
    }

    @Test
    fun foto_dikirim_dan_dihapus() {
        muat()
        val g = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff2a7f62.toInt()) }
        Canvas(g).drawCircle(300f, 200f, 120f, Paint().apply { color = 0xffe9c46a.toInt() })
        vm.tempat = Tempat.Potong(2, g)
        layar.waitForIdle()
        potret("media_potong")
        teks("Simpan foto").performScrollTo().performClick()
        val b = kirimanKe("/v1/avatar").single()
        assertEquals(2, b.getInt("label_id"))
        val jpeg = java.util.Base64.getDecoder().decode(b.getString("data"))
        assertTrue(jpeg.size < MAKS_FOTO)
        val hasil = android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(256, hasil.width)
        assertEquals(256, hasil.height)
        tunggu { vm.tempat == Tempat.Kreator }
        kiriman.clear()
        ket("Menu Studio Contoh").performClick()
        teks("Hapus foto bulat").performClick()
        teks("Hapus").performClick()
        assertTrue(kirimanKe("/v1/avatar").single().isNull("data"))
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.3f)
    fun huruf_besar() {
        muat()
        potret("media_besar_kisi")
        tahan("Contoh Klip 2.mp4")
        jeda()
        potret("media_besar_pilih")
        vm.pilih = emptySet()
        daftar()
        jeda()
        potret("media_besar_daftar")
    }
}
