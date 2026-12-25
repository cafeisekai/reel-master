package io.github.cafeisekai.reelmaster.vps

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.Tab
import io.github.cafeisekai.reelmaster.UjiLayar
import io.github.cafeisekai.reelmaster.pengaturan.ServerTiruan
import io.github.cafeisekai.reelmaster.pengaturan.maju
import io.github.cafeisekai.reelmaster.pengaturan.tunggu
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private fun pantauan(mesin: String = "active", rata: Double = 78.4, sisa: Long = 30_000_000_000): String {
    val riwayat = (0 until 120).joinToString(",") { "[${1766650000 - (120 - it) * 60},${30 + (it * 7) % 60}.0]" }
    return """{"waktu":1766650000,
    "cpu":{"persen":62.3,"inti":[70.0,54.6,61.0,12.0],"rata6jam":$rata,"cakupan":21600,"riwayat":[$riwayat]},
    "ram":{"pakai":7500000000,"total":8000000000,"swap_pakai":100000000,"swap_total":2000000000},
    "disk":{"pakai":50000000000,"total":80000000000,"sisa":$sisa,"kerja":9000000000,"jatah":25000000000},
    "jaringan":{"unduh":2500000,"unggah":120000},
    "layanan":{"mesin":"$mesin","commit":"abc1234","menyala":186400,"job":[{"id":4,"stage":"olah","note":"rahasia 203.0.113.7","batch":"contoh-batch"}]}}"""
}

private const val RUANG = """{"jatah":25000000000,"terpakai":9000000000,"sisa_disk":30000000000,"folder":[
{"nama":"j3","job":3,"ukuran":5000000000,"asal":"contoh-batch","status":"jalan","stage":"olah","bisa_hapus":false,"alasan":"Job sedang jalan"},
{"nama":"j5","job":5,"ukuran":2000000000,"asal":"https://contoh.com/video-panjang-sekali-namanya.mkv","status":"gagal","stage":"unduh","bisa_hapus":true,"alasan":""},
{"nama":"j7","job":7,"ukuran":1000000000,"asal":"Kiriman dari HP","status":"gagal","stage":"olah","bisa_hapus":true,"alasan":""},
{"nama":"j9","job":null,"ukuran":1000000,"asal":"","status":"tanpa_job","stage":"","bisa_hapus":true,"alasan":""}]}"""

class UjiAmbang {
    @Test
    fun ambang() {
        assertEquals(Tingkat.AMAN, tingkatCpu(null))
        assertEquals(Tingkat.AMAN, tingkatCpu(74.9))
        assertEquals(Tingkat.WASPADA, tingkatCpu(75.0))
        assertEquals(Tingkat.WASPADA, tingkatCpu(84.9))
        assertEquals(Tingkat.BAHAYA, tingkatCpu(85.0))
        assertEquals(Tingkat.AMAN, tingkatMemori(899, 1000))
        assertEquals(Tingkat.BAHAYA, tingkatMemori(900, 1000))
        assertEquals(Tingkat.AMAN, tingkatMemori(0, 0))
        assertEquals(Tingkat.AMAN, tingkatDisk(20, 100))
        assertEquals(Tingkat.BAHAYA, tingkatDisk(19, 100))
        assertEquals(Tingkat.AMAN, tingkatMesin("active"))
        assertEquals(Tingkat.BAHAYA, tingkatMesin("failed"))
        assertEquals(Tingkat.BAHAYA, tingkatMesin("inactive"))
        assertEquals(Tingkat.WASPADA, tingkatMesin(""))
    }

    @Test
    fun teks_konfirmasi_dan_hasil() {
        val r = Ruang.dari(JSONObject(RUANG))
        val t = teksKonfirmasi(r.folder.filter { it.nama == "j9" })
        assertFalse(t.contains("mengunduh") || t.contains("Kiriman"))
        assertEquals(
            "Tidak ada yang dibersihkan. Ditolak: j3: Job sedang jalan",
            teksHasil(JSONObject("""{"detail":"x","dibersihkan":[],"byte":0,"ditolak":[{"nama":"j3","alasan":"Job sedang jalan"}]}""")),
        )
    }
}

@Config(qualifiers = "w360dp-h780dp-xhdpi")
class UjiVps : UjiLayar() {
    private lateinit var server: ServerTiruan

    private class Pemilik : LifecycleOwner {
        val daur = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = daur
    }

    @Before
    fun bersih() {
        Reel.kemudi.mintaTerminal = null
    }

    @After
    fun mati() = server.tutup()

    private fun siapkan(denganKunci: Boolean = true) {
        server = ServerTiruan(denganKunci)
    }

    private fun ada(teks: String, sebagian: Boolean = false) = layar.onAllNodesWithText(teks, substring = sebagian).fetchSemanticsNodes().isNotEmpty()

    @Test
    @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun pantau() {
        siapkan()
        server.balas("GET /api/vps", pantauan())
        layar.mainClock.autoAdvance = false
        pasang { LayarVps() }
        layar.tunggu { ada("Layanan") }
        layar.mainClock.advanceTimeBy(500)
        potret("vps")
        assertTrue(ada("Tinggi"))
        assertTrue(ada("Hampir penuh"))
        assertTrue(ada("Antrean hidup"))
        assertFalse("catatan job (bisa memuat alamat) tidak ditampilkan", ada("203.0.113.7", sebagian = true))
        layar.onNodeWithText("Terminal VPS").performClick()
        layar.mainClock.advanceTimeBy(100)
        val t = Reel.kemudi.mintaTerminal!!
        assertEquals("ssh vps", t.perintah)
        assertTrue(t.sesiBaru && t.jalankan)
        assertEquals("VPS", t.nama)
        assertEquals(Tab.TERMUX, Reel.kemudi.tab)
    }

    @Test
    @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun merah_dan_gagal_sesekali() {
        siapkan()
        server.balas("GET /api/vps", pantauan("failed", 90.0, 1_000_000_000))
        layar.mainClock.autoAdvance = false
        RuntimeEnvironment.setFontScale(1.3f)
        pasang { LayarVps() }
        layar.tunggu { ada("Antrean mati") }
        assertTrue(ada("Lewat batas"))
        server.balas("GET /api/vps", """{"detail":"Server sibuk"}""", 500)
        layar.maju(3100)
        layar.tunggu { ada("Gagal memperbarui: Server sibuk", sebagian = true) }
        assertTrue("data terakhir tetap tampil", ada("Antrean mati"))
        layar.mainClock.advanceTimeBy(500)
        potret("vps-merah-gagal-huruf-13")
    }

    @Test
    fun berhenti_saat_ditinggalkan() {
        siapkan()
        server.balas("GET /api/vps", pantauan())
        val pemilik = Pemilik()
        val tampil = mutableStateOf(true)
        layar.mainClock.autoAdvance = false
        layar.runOnUiThread { pemilik.daur.currentState = Lifecycle.State.RESUMED }
        pasang { CompositionLocalProvider(LocalLifecycleOwner provides pemilik) { if (tampil.value) LayarVps() } }
        fun jumlah() = server.hitung("GET /api/vps")
        fun majuLama() = repeat(10) {
            layar.maju(3000)
            Thread.sleep(30)
        }
        layar.tunggu { jumlah() >= 1 && ada("Layanan") }
        majuLama()
        assertTrue("diperbarui berkala: ${jumlah()}", jumlah() >= 4)

        // Aplikasi ke latar.
        layar.runOnUiThread { pemilik.daur.currentState = Lifecycle.State.CREATED }
        layar.maju(100)
        Thread.sleep(200)
        val diam = jumlah()
        majuLama()
        assertEquals(diam, jumlah())

        layar.runOnUiThread { pemilik.daur.currentState = Lifecycle.State.RESUMED }
        layar.tunggu { jumlah() > diam }

        // Pindah tab.
        layar.runOnUiThread { tampil.value = false }
        layar.maju(100)
        Thread.sleep(200)
        val pergi = jumlah()
        majuLama()
        assertEquals(pergi, jumlah())
    }

    @Test
    fun mesin_lama_dan_tanpa_kunci() {
        siapkan()
        layar.mainClock.autoAdvance = false
        pasang { LayarVps() }
        layar.tunggu { ada("Mesin VPS perlu diperbarui") }
        assertTrue(ada("Terminal VPS"))
        layar.mainClock.advanceTimeBy(500)
        potret("vps-mesin-lama")
        layar.runOnUiThread { Reel.brankas.hapus("kunci_admin") }
        layar.tunggu { ada("Perlu kunci Admin") }
        assertTrue(ada("Terminal VPS"))
        layar.mainClock.advanceTimeBy(500)
        potret("vps-tanpa-kunci")
    }

    @Test
    @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun bersihkan_ruang() {
        siapkan()
        server.balas("GET /api/vps", pantauan())
        server.balas("GET /api/ruang", RUANG)
        server.balas("POST /api/ruang/bersihkan", """{"dibersihkan":["j5","j7"],"byte":3000000000,"ditolak":[]}""")
        layar.mainClock.autoAdvance = false
        pasang { LayarVps() }
        layar.tunggu { ada("Bersihkan ruang") }
        layar.onNodeWithText("Bersihkan ruang").performClick()
        layar.tunggu { ada("Kiriman dari HP") }
        layar.mainClock.autoAdvance = true
        potret("vps-ruang")
        layar.onAllNodes(isToggleable(), useUnmergedTree = true)[0].assertIsNotEnabled()
        assertTrue(ada("Job sedang jalan", sebagian = true))
        // Yang berjalan tidak bisa dipilih.
        layar.onNodeWithText("contoh-batch").performClick()
        assertTrue(ada("Centang folder yang mau dihapus."))
        layar.onNodeWithText("video-panjang", substring = true).performClick()
        layar.onNodeWithText("Kiriman dari HP").performClick()
        potret("vps-ruang-dipilih")
        layar.onNodeWithText("Bersihkan 2 folder", substring = true).performClick()
        layar.onNodeWithText("total 3,0 GB", substring = true).assertExists()
        layar.onNodeWithText("2 job gagal harus mengunduh ulang", substring = true).assertExists()
        layar.onNodeWithText("dikirim ulang dari HP", substring = true).assertExists()
        potretSemua("vps-ruang-konfirmasi")
        assertEquals(0, server.hitung("POST /api/ruang/bersihkan"))
        layar.onNodeWithText("Hapus").performClick()
        layar.tunggu { ada("Dibersihkan 2 folder", sebagian = true) }
        assertEquals("""["j5","j7"]""", server.badan("POST /api/ruang/bersihkan").getJSONArray("nama").toString())
    }
}
