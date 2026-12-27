package io.github.cafeisekai.reelmaster.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.remoter.KeadaanRemoter
import io.github.cafeisekai.reelmaster.remoter.LayarRemoter
import io.github.cafeisekai.reelmaster.remoter.ServerUji
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

class MesinTiruan : MesinWeb {
    val catatan = mutableListOf<String>()
    override fun buka(tab: TabWeb, url: String) { catatan += "buka $url"; tab.aman = url.startsWith("https"); tab.judul = "Situs " + situs(url); if ("/unduh" !in url) KeadaanBrowser.sampai(tab, url) }
    override fun muatUlang(tab: TabWeb) { catatan += "ulang" }
    override fun berhenti(tab: TabWeb) {}
    override fun mundur(tab: TabWeb) { catatan += "mundur" }
    override fun maju(tab: TabWeb) {}
    override fun tutup(tab: TabWeb) { catatan += "tutup ${tab.url}" }
    override fun modeDesktop(tab: TabWeb) {}
    override fun keluarLayarPenuh(tab: TabWeb) { catatan += "keluar penuh" }
    override fun tampilkan(tab: TabWeb?) {}
    override fun bukaPerisai(tab: TabWeb) {}
    override fun setelanPerisai() {}
    override suspend fun kuki(url: String) = if ("rahasia.test" in url) "sesi=abc; b=2" else ""
    override suspend fun ua(tab: TabWeb) = "Firefox/162"
    override suspend fun hapusData() { catatan += "hapus" }

    @Composable override fun Halaman(tab: TabWeb, modifier: Modifier) = Box(modifier.background(Color.White)) { Text("Isi ${tab.url}", color = Color.Black) }
    @Composable override fun Perisai(modifier: Modifier) = Box(modifier)
}

class UjiAturanBrowser {
    @Test
    fun ketikan_jadi_alamat() {
        assertEquals("https://contoh.com", alamatDari(" contoh.com "))
        assertEquals("https://sub.contoh.co.id/a?b=1", alamatDari("sub.contoh.co.id/a?b=1"))
        assertEquals("http://contoh.com/x", alamatDari("http://contoh.com/x"))
        assertEquals("http://localhost:8088/situs", alamatDari("localhost:8088/situs"))
        assertEquals("https://www.google.com/search?q=resep+nasi.+goreng", alamatDari("resep nasi. goreng"))
        assertEquals("https://www.google.com/search?q=javascript%3Aalert%281%29", alamatDari("javascript:alert(1)"))
        assertEquals("", alamatDari("  "))
    }
}

@Config(qualifiers = "w360dp-h780dp-xhdpi")
class UjiBrowser : ServerUji() {
    private val mesin = MesinTiruan()
    private fun ada(teks: String) = tunggu { layar.onAllNodesWithText(teks, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Before
    fun pasangTiruan() {
        Reel.app.getSharedPreferences("reel_browser", 0).edit().clear().commit()
        KeadaanBrowser.kosongkan()
        KeadaanBrowser.mesin = mesin
    }

    @After
    fun kembalikan() = KeadaanBrowser.kosongkan()

    @Test
    fun nama_dari_header_atau_alamat() {
        assertEquals("video 1.mp4", namaBerkas("https://a.test/x", "attachment; filename=\"video 1.mp4\""))
        assertEquals("ピアノ+1.zip", namaBerkas("https://a.test/x", "attachment; filename=\"x.zip\"; filename*=UTF-8''%E3%83%94%E3%82%A2%E3%83%8E+1.zip"))
        assertEquals("passwd", namaBerkas("https://a.test/x", "attachment; filename=../../etc/passwd"))
        assertEquals("film a.mkv", namaBerkas("https://a.test/dl/film%20a.mkv?token=1#z", null))
        assertEquals("a.test", namaBerkas("https://a.test/", ""))
    }

    @Test
    fun buka_tangkap_dan_kirim_dengan_cookie() {
        pakaiKunci()
        jawab = { m -> if (m.jalur == "/api/jobs") balas("""{"id":31,"akses":true}""") else null }
        pasang { LayarRemoter() }
        layar.onNodeWithContentDescription("Browser").performClick()
        ada("Cara mengambil file")
        potret("browser-awal")
        layar.onNodeWithContentDescription("Alamat").performClick()
        layar.onNodeWithContentDescription("Alamat").performTextReplacement("rahasia.test/halaman")
        layar.onNodeWithContentDescription("Alamat").performImeAction()
        ada("Isi https://rahasia.test/halaman")
        assertEquals(listOf("buka https://rahasia.test/halaman"), mesin.catatan)
        val tab = KeadaanBrowser.aktif!!
        KeadaanBrowser.perisaiSiap = true
        tab.diblokir = "12"
        potret("browser-halaman")

        KeadaanBrowser.tangkap("https://dl.rahasia.test/f/1", "Perjalanan Senja.mp4", 734_003_200, true, tab)
        ada("File siap diunduh")
        ada("Sertakan cookie")
        potretSemua("browser-tangkap")
        layar.onNodeWithText("Kirim ke Remoter").performClick()
        ada("Job #31 masuk antrean.")
        val b = JSONObject(masuk.single { it.metode == "POST" }.badan)
        assertEquals("""["https://dl.rahasia.test/f/1"]""", b.getJSONArray("links").toString().replace("\\/", "/"))
        val a = b.getJSONObject("akses").getJSONObject("https://dl.rahasia.test/f/1")
        assertEquals(listOf("sesi=abc; b=2", "Firefox/162", "https://rahasia.test/halaman", true), listOf(a["kuki"], a["ua"], a["rujukan"], a["berkas"]))
        assertEquals("cookie tidak tersimpan di HP", false, Reel.app.getSharedPreferences("reel_browser", 0).all.values.any { "sesi=abc" in it.toString() })
    }

    @Test
    fun kumpulkan_lalu_satu_job_dan_mesin_lama_diberi_tahu() {
        pakaiKunci()
        jawab = { m -> if (m.jalur == "/api/jobs") balas("""{"id":32}""") else null }
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        KeadaanBrowser.buka("rahasia.test")
        val tab = KeadaanBrowser.aktif!!
        for ((i, link) in listOf("https://rahasia.test/1", "https://rahasia.test/2", "https://bebas.test/3").withIndex()) {
            KeadaanBrowser.tangkap(link, "video $i.mp4", 1000, true, tab)
            ada("Kumpulkan dulu")
            if (i == 1) KeadaanBrowser.sertakanKuki = false
            layar.onNodeWithText("Kumpulkan dulu").performClick()
            ada("${i + 1} link terkumpul")
        }
        layar.onNodeWithText("3 link terkumpul").performClick()
        ada("Kirim jadi satu job")
        potretSemua("browser-terkumpul")
        layar.onNodeWithText("Kirim jadi satu job").performClick()
        ada("Cookie tidak ikut: mesin VPS perlu diperbarui.")
        val akses = JSONObject(masuk.single { it.metode == "POST" }.badan).getJSONObject("akses")
        assertEquals(listOf(true, false, false), listOf("https://rahasia.test/1", "https://rahasia.test/2", "https://bebas.test/3").map { akses.getJSONObject(it).has("kuki") })
        assertTrue(KeadaanBrowser.terkumpul.isEmpty())
    }

    @Test
    fun gagal_kirim_tidak_menghilangkan_link() {
        pakaiKunci()
        jawab = { balas("""{"detail":"Link tidak dikenali"}""", 400) }
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        KeadaanBrowser.tangkap("https://a.test/1", "a.mp4", 0, true, KeadaanBrowser.aktif)
        ada("Kirim ke Remoter")
        layar.onNodeWithText("Kirim ke Remoter").performClick()
        ada("Link tidak dikenali")
        assertEquals("a.mp4", KeadaanBrowser.tangkapan!!.nama)
        KeadaanBrowser.tangkapan = null
        KeadaanBrowser.tangkap("blob:https://a.test/1", "a.mp4", 0, true, KeadaanBrowser.aktif)
        ada("tidak punya link untuk VPS")
    }

    @Test
    fun unduhan_di_tab_baru() {
        KeadaanBrowser.mulai()
        KeadaanBrowser.buka("rahasia.test/halaman")
        val asal = KeadaanBrowser.aktif!!
        KeadaanBrowser.tabBaru("https://lain.test")
        KeadaanBrowser.pilih(asal)

        // Isinya file: tabnya tidak pernah terlihat, dan halaman asalnya ikut terkirim.
        val file = KeadaanBrowser.tabAnak(asal)
        assertEquals(asal, KeadaanBrowser.aktif)
        KeadaanBrowser.tangkap("https://dl.test/1", "a.mp4", 1, true, file)
        tunggu { KeadaanBrowser.tangkapan != null }
        assertEquals("https://rahasia.test/halaman", KeadaanBrowser.tangkapan!!.rujukan)
        assertEquals("Firefox/162", KeadaanBrowser.tangkapan!!.ua)
        assertEquals(2, KeadaanBrowser.tabs.size)
        assertEquals(asal, KeadaanBrowser.aktif)

        // Isinya halaman: diperlihatkan, dan tidak ditutup walau kemudian memberi file.
        KeadaanBrowser.tangkapan = null
        val halaman = KeadaanBrowser.tabAnak(asal)
        KeadaanBrowser.sampai(halaman, "https://tunggu.test/hitung-mundur")
        assertEquals(halaman, KeadaanBrowser.aktif)
        KeadaanBrowser.tangkap("https://dl.test/2", "b.mp4", 1, true, halaman)
        tunggu { KeadaanBrowser.tangkapan != null }
        assertEquals("https://tunggu.test/hitung-mundur", KeadaanBrowser.tangkapan!!.rujukan)
        assertEquals(halaman, KeadaanBrowser.aktif)
        KeadaanBrowser.tutup(halaman)
        assertEquals("kembali ke pembukanya, bukan tab di sebelahnya", asal, KeadaanBrowser.aktif)

        // Tekan lama lalu buka file di tab baru, dan alamat file yang diketik sendiri.
        KeadaanBrowser.tangkapan = null
        val dibuka = KeadaanBrowser.tabBaru("https://dl.test/unduh/3").also { it.induk = asal }
        KeadaanBrowser.tangkap("https://dl.test/unduh/3", "c.mp4", 1, true, dibuka)
        tunggu { KeadaanBrowser.tangkapan != null }
        assertEquals("https://rahasia.test/halaman", KeadaanBrowser.tangkapan!!.rujukan)
        assertEquals(asal, KeadaanBrowser.aktif)
        KeadaanBrowser.tangkapan = null
        KeadaanBrowser.buka("https://dl.test/unduh/4")
        KeadaanBrowser.tangkap("https://dl.test/unduh/4", "d.mp4", 1, true, asal)
        tunggu { KeadaanBrowser.tangkapan != null }
        assertEquals("", KeadaanBrowser.tangkapan!!.rujukan)
        assertEquals("https://rahasia.test/halaman", asal.url)

        // Jawabannya lama: diperlihatkan supaya ketukan tidak terasa diabaikan.
        val lambat = KeadaanBrowser.tabAnak(asal)
        assertEquals(asal, KeadaanBrowser.aktif)
        KeadaanBrowser.perlihatkan(lambat)
        assertEquals(lambat, KeadaanBrowser.aktif)
    }

    @Test
    fun tab_favorit_dan_kembali() {
        KeadaanBrowser.mulai()
        KeadaanBrowser.buka("satu.test")
        val satu = KeadaanBrowser.aktif!!
        KeadaanBrowser.ubahFavorit(satu.url, satu.judul)
        val iklan = KeadaanBrowser.tabBaru("https://iklan.test", anak = true)
        KeadaanBrowser.layarPenuh = true
        assertTrue(KeadaanBrowser.mundur())
        assertEquals("keluar penuh", mesin.catatan.last())
        KeadaanBrowser.layarPenuh = false
        iklan.bisaMundur = true
        assertTrue(KeadaanBrowser.mundur())
        assertEquals("mundur", mesin.catatan.last())
        iklan.bisaMundur = false
        assertTrue("tab yang dibuka halaman lain ditutup", KeadaanBrowser.mundur())
        assertEquals(satu, KeadaanBrowser.aktif)
        assertEquals("halaman pertama: kembali ke Remoter", false, KeadaanBrowser.mundur())
        KeadaanBrowser.ingatTab()

        KeadaanBrowser.kosongkan() // aplikasi dimulai ulang
        KeadaanBrowser.mulai()
        assertEquals(listOf("https://satu.test"), KeadaanBrowser.tabs.map { it.url })
        assertEquals(listOf(Favorit("https://satu.test", "Situs satu.test")), KeadaanBrowser.favorit)
        KeadaanBrowser.tutup(KeadaanBrowser.aktif!!)
        assertEquals("selalu ada satu tab", "", KeadaanBrowser.aktif!!.url)
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Favorit")
        potret("browser-favorit")
    }

    @Test
    fun pertanyaan_dari_halaman() {
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        var jawaban: List<String>? = null
        KeadaanBrowser.tanya += Pertanyaan(
            "", "Pilih mutu", Pertanyaan.Jenis.SATU, pilihan = listOf(Pertanyaan.Opsi("0", "Video", judul = true), Pertanyaan.Opsi("1", "1080p", terpilih = true), Pertanyaan.Opsi("2", "720p"), Pertanyaan.Opsi("3", "4K", mati = true)),
            jawab = { jawaban = it; KeadaanBrowser.tanya.clear() }, batal = {},
        )
        ada("720p")
        potretSemua("browser-pilihan")
        layar.onNodeWithText("720p").performClick()
        assertEquals(listOf("2"), jawaban)
    }
}
