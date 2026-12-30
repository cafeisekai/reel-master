package io.github.cafeisekai.reelmaster.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.pengaturan.PintuSidik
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
    override suspend fun potret(tab: TabWeb): Boolean {
        val b = android.graphics.Bitmap.createBitmap(60, 90, android.graphics.Bitmap.Config.ARGB_8888)
        b.eraseColor(if ("satu" in tab.url) 0xFF35608A.toInt() else 0xFF7A4B2A.toInt())
        KeadaanBrowser.simpanPotret(tab, b.asImageBitmap())
        return true
    }
    var kukiTerabox = ""
    override suspend fun kuki(url: String) = if ("rahasia.test" in url) "sesi=abc; b=2" else if ("terabox.com" in url) kukiTerabox else ""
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

    @Test
    fun link_berbagi_yang_dikenal_mesin() {
        val k = "k".repeat(43)
        for ((url, nama) in listOf(
            "https://mega.nz/file/AbCdEfGh#$k" to "Mega", "https://mega.nz/folder/AbCdEfGh#${"k".repeat(22)}" to "Mega", "https://mega.nz/#!AbCdEfGh!$k" to "Mega",
            "https://mega.nz/file/AbCdEfGh" to null, "https://mega.nz/file/AbCdEfGh#kurang" to null, "https://mega.nz/login" to null,
            "https://www.terabox.com/sharing/link?surl=AbC-dEf123" to "Terabox", "https://1024terabox.com/s/1AbC-dEf123" to "Terabox",
            "https://dm.1024terabox.com/indonesian/sharing/link?surl=AbC123xyz&clearCache=1" to "Terabox", "https://www.terabox.com/main?category=all" to null,
            "https://gofile.io/d/AbC123" to "Gofile", "https://gofile.io/home" to null, "https://bunkr.cr/a/AbC123" to "Bunkr", "https://turbo.cr/a/AbC123" to "Turbo",
            "https://filester.si/d/AbC123" to "Filester", "https://pixeldrain.com/u/AbC123" to "Pixeldrain", "https://www.mediafire.com/file/abcdefgh12345/a.zip/file" to "MediaFire",
            "https://drive.uc.cn/s/abc123" to "UC", "https://contoh.com/?u=https://gofile.io/d/AbC123" to null, "https://gofile.io.jahat.test/d/AbC123" to null,
        )) assertEquals(url, nama, layananBerbagi(url))
    }
}

@Config(qualifiers = "w360dp-h780dp-xhdpi")
class UjiBrowser : ServerUji() {
    private val mesin = MesinTiruan()
    private fun ada(teks: String) = tunggu { layar.onAllNodesWithText(teks, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Before
    fun pasangTiruan() {
        for (n in listOf("reel_browser", "reel_akun", "reel_brankas")) Reel.app.getSharedPreferences(n, 0).edit().clear().commit()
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
    fun link_layanan_langsung_ditawarkan() {
        pakaiKunci()
        jawab = { m -> if (m.jalur == "/api/jobs") balas("""{"id":33,"akses":false}""") else null }
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        KeadaanBrowser.buka("rahasia.test/daftar")
        val asal = KeadaanBrowser.aktif!!
        val link = "https://www.terabox.com/sharing/link?surl=AbC123"
        assertEquals("link biasa tetap dibuka", false, KeadaanBrowser.cegat(asal, "https://rahasia.test/lain", false))
        assertTrue(KeadaanBrowser.cegat(asal, link, false))
        ada("Link Terabox")
        ada("Terabox butuh akun")
        potretSemua("browser-layanan")

        // Buka halamannya: tab sendiri, pengalihan di dalam layanan itu tidak ditawarkan lagi, Kembali pulang ke halaman asal.
        layar.onNodeWithText("Buka halamannya").performClick()
        ada("Isi $link")
        val anak = KeadaanBrowser.aktif!!
        assertEquals(null, KeadaanBrowser.tangkapan)
        assertEquals(false, KeadaanBrowser.cegat(anak, link, true))
        assertEquals(false, KeadaanBrowser.cegat(anak, "https://www.1024terabox.com/s/1AbC123", false))
        assertTrue("layanan lain tetap ditawarkan", KeadaanBrowser.cegat(anak, "https://gofile.io/d/AbC123", false))
        ada("Link Gofile")
        KeadaanBrowser.tangkapan = null
        assertTrue(KeadaanBrowser.mundur())
        assertEquals(asal, KeadaanBrowser.aktif)
        assertTrue("setelah kembali, ditawarkan lagi", KeadaanBrowser.cegat(asal, link, false))
        ada("Link Terabox")

        // Terkirim persis seperti ditempel di Remoter, walau situsnya punya cookie.
        layar.onNodeWithText("Kirim ke Remoter").performClick()
        ada("Job #33 masuk antrean.")
        val b = JSONObject(masuk.single { it.metode == "POST" }.badan)
        assertEquals(link, b.getJSONArray("links").getString(0))
        assertEquals(false, b.has("akses"))

        // Tab kosong yang dibuka situs untuk link itu ikut ditutup.
        val kosong = KeadaanBrowser.tabAnak(asal)
        assertTrue(KeadaanBrowser.cegat(kosong, link, false))
        ada("Link Terabox")
        assertEquals(listOf(asal), KeadaanBrowser.tabs.toList())
        KeadaanBrowser.tangkapan = null

        // Mega merakit filenya di halaman: yang ditawarkan alamat halamannya.
        val mega = "https://mega.nz/file/AbCdEfGh#" + "k".repeat(43)
        KeadaanBrowser.buka(mega)
        KeadaanBrowser.tangkap("blob:https://mega.nz/1", "a.mp4", 0, true, asal)
        ada("Link Mega")
        assertEquals(mega, KeadaanBrowser.tangkapan!!.link)
    }

    @Test
    fun akun_terabox_disalin_sendiri() {
        assertEquals("ndus=abc", AKUN[0].ambil("lang=id; ndus=abc; x=1"))
        assertEquals(null, AKUN[0].ambil("lang=id; ndus=; xndus=1"))
        assertEquals("a=1; __pus=z", AKUN[1].ambil("a=1; __pus=z"))
        for ((url, harap) in listOf(
            "https://www.terabox.com/main" to true, "https://www.1024terabox.com/x" to true, "http://www.terabox.com/" to false,
            "https://terabox.com.jahat.test/" to false, "https://jahatterabox.com/" to false,
        )) assertEquals(url, harap, AKUN[0].punya(url))

        pakaiKunci()
        var tersimpan = ""
        jawab = { m ->
            when (m.jalur) {
                "/api/sources" -> {
                    if (m.metode == "POST") tersimpan = JSONObject(m.badan).getString("cookie")
                    balas("""{"sources":[{"id":"s9","name":"Punyaku","domain":"terabox.com","tool":"otomatis","connections":6,"headers":["X-A"],"cookie":${tersimpan.isNotEmpty()}}]}""")
                }
                "/api/jobs" -> balas("""{"id":34,"akses":false}""")
                else -> null
            }
        }
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        val mesin = KeadaanBrowser.mesin as MesinTiruan
        KeadaanBrowser.buka("rahasia.test/daftar")
        val link = "https://www.terabox.com/sharing/link?surl=AbC123"
        assertTrue(KeadaanBrowser.cegat(KeadaanBrowser.aktif!!, link, false))
        ada("masuk sekali di browser ini")
        potretSemua("browser-akun")
        assertEquals("belum masuk akun: tidak ada yang dikirim", emptyList<String>(), masuk.filter { it.metode == "POST" }.map { it.jalur })

        // Masuk akun, lalu halamannya berganti: disalin sendiri dan linknya ditawarkan lagi.
        layar.onNodeWithText("Masuk ke Terabox").performClick()
        assertEquals("https://www.terabox.com/", KeadaanBrowser.aktif!!.url)
        mesin.kukiTerabox = "lang=id; ndus=rahasia1; browserid=9"
        KeadaanBrowser.sampai(KeadaanBrowser.aktif!!, "https://www.terabox.com/main")
        ada("sudah tersambung ke VPS")
        assertEquals(link, KeadaanBrowser.tangkapan!!.link)
        val b = JSONObject(masuk.single { it.metode == "POST" }.badan)
        assertEquals("hanya cookie yang dibutuhkan", "ndus=rahasia1", b.getString("cookie"))
        assertEquals(listOf("s9", "Punyaku", "terabox.com", "6"), listOf(b.getString("id"), b.getString("name"), b.getString("domain"), "${b.getInt("connections")}"))

        // Tidak dikirim ulang selama sama; dikirim lagi bila berganti sebelum job dibuat.
        mesin.kukiTerabox = "ndus=rahasia2"
        layar.onNodeWithText("Kirim ke Remoter").performClick()
        ada("Job #34 masuk antrean.")
        val pos = masuk.filter { it.metode == "POST" }
        assertEquals(listOf("/api/sources", "/api/sources", "/api/jobs"), pos.map { it.jalur })
        assertEquals("ndus=rahasia2", tersimpan)
        assertEquals(false, "rahasia" in pos.last().badan)
        // Yang tersimpan di HP hanya sidiknya.
        assertEquals(false, "rahasia" in io.github.cafeisekai.reelmaster.Reel.app.getSharedPreferences("reel_akun", 0).all.toString())

        // Formulir langsung dari browser, lalu kembali ke browser.
        layar.onNodeWithText("Isi formulir").performClick()
        ada("Formulir job #34")
        layar.runOnUiThread { KeadaanRemoter.tutupFormulir("Formulir job #34 tersimpan.") }
        ada("Formulir job #34 tersimpan.")
        assertEquals(io.github.cafeisekai.reelmaster.remoter.Tampil.Browser, KeadaanRemoter.tampil)
    }

    @Test
    fun geser_bilah_bawah_pindah_tab() {
        pakaiKunci()
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        KeadaanBrowser.buka("satu.test")
        KeadaanBrowser.tabBaru("dua.test")
        ada("Isi https://dua.test")
        fun geser(x: Float) = layar.onNodeWithText("Muat ulang").performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(x / 10, 0f)) }; up() }
        geser(400f)
        ada("Isi https://satu.test")
        geser(400f) // sudah paling kiri
        layar.waitForIdle()
        assertEquals("https://satu.test", KeadaanBrowser.aktif!!.url)
        geser(-400f)
        ada("Isi https://dua.test")
        assertEquals("geseran bukan ketukan", false, "ulang" in mesin.catatan)
        geser(20f)
        layar.waitForIdle()
        assertEquals("https://dua.test", KeadaanBrowser.aktif!!.url)

        // HP sedang berat: gerakannya cepat tetapi cuma dilaporkan dua kali, dan jari terangkat belakangan.
        fun sentak(x: Float) = layar.onNodeWithText("Muat ulang").performTouchInput { down(center); repeat(2) { moveBy(androidx.compose.ui.geometry.Offset(x / 2, 0f), 110) }; advanceEventTime(70); up() }
        sentak(320f)
        ada("Isi https://satu.test")
        sentak(-320f)
        ada("Isi https://dua.test")

        // Digeser pelan setengah jalan: kedua halaman terlihat berdampingan, dan kembali bila dilepas sebelum cukup jauh.
        layar.onNodeWithText("Muat ulang").performTouchInput { down(center); repeat(6) { advanceEventTime(200); moveBy(androidx.compose.ui.geometry.Offset(40f, 0f)) } }
        potret("browser-geser")
        layar.onNodeWithText("Muat ulang").performTouchInput { advanceEventTime(600); up() }
        layar.waitForIdle()
        assertEquals("https://dua.test", KeadaanBrowser.aktif!!.url)

        // Dari bilah alamat juga bisa, kecuali sedang diketik.
        layar.onNodeWithContentDescription("Alamat").performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(30f, 0f)) }; up() }
        ada("Isi https://satu.test")
        KeadaanBrowser.mengetik = true
        layar.onNodeWithContentDescription("Alamat").performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-30f, 0f)) }; up() }
        layar.waitForIdle()
        assertEquals("https://satu.test", KeadaanBrowser.aktif!!.url)
    }

    private fun sandi(situs: String, nama: String, isi: String) = SandiWeb("", "https://$situs", nama, isi, "https://$situs")

    @Test
    fun ketuk_alamat_lalu_ketik_mengganti_yang_lama() {
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        KeadaanBrowser.buka("satu.test/halaman")
        ada("Isi https://satu.test/halaman")
        layar.onNodeWithContentDescription("Alamat").performTouchInput { down(center); advanceEventTime(60); up() }
        layar.mainClock.advanceTimeBy(500)
        layar.waitForIdle()
        layar.onNodeWithContentDescription("Alamat").performTextInput("dua.test")
        layar.onNodeWithContentDescription("Alamat").performImeAction()
        ada("Isi https://dua.test")
    }

    @Test
    fun simpanan_sandi() {
        for ((teks, asal) in listOf(
            "contoh.com" to "https://contoh.com", " https://Contoh.com/masuk?x=1 " to "https://contoh.com", "http://a.test:8080/x" to "http://a.test:8080",
            "google.com" to "https://google.com", "situsku" to null, "dua kata" to null, "" to null,
        )) assertEquals(teks, asal, asalDari(teks))
        repeat(50) { val s = sandiAcak(); assertTrue(s, s.length == 18 && s.any { it.isDigit() } && s.any { it.isUpperCase() } && s.any { it.isLowerCase() } && s.any { !it.isLetterOrDigit() }) }

        val a = sandi("masuk.contoh.com", "budi", "satu-rahasia")
        assertEquals(null, SimpananSandi.tawaran(a)!!.lama)
        SimpananSandi.simpan(a)
        assertEquals("sudah tersimpan: tidak ditanya", null, SimpananSandi.tawaran(a))
        assertEquals("satu-rahasia", SimpananSandi.tawaran(a.copy(sandi = "dua-rahasia"))!!.lama!!.sandi)
        SimpananSandi.simpan(a.copy(sandi = "dua-rahasia"))
        SimpananSandi.simpan(sandi("lain.test", "budi", "tiga-rahasia"))
        SimpananSandi.lupakanIngatan() // aplikasi dimulai ulang
        assertEquals(listOf("lain.test" to "tiga-rahasia", "masuk.contoh.com" to "dua-rahasia"), SimpananSandi.semua.map { situs(it.asal) to it.sandi })
        assertEquals(listOf("budi"), SimpananSandi.untuk("contoh.com").map { it.nama })
        assertEquals(emptyList<SandiWeb>(), SimpananSandi.untuk("ontoh.com"))
        assertEquals("terenkripsi", false, "rahasia" in Reel.app.getSharedPreferences("reel_brankas", 0).all.toString())
        assertEquals("tidak ikut tercetak", false, "rahasia" in SimpananSandi.semua.toString())
        // Situsnya diganti: keterangan formulir lamanya tidak ikut.
        SimpananSandi.simpan(SimpananSandi.semua[1].copy(asal = "https://baru.test", aksi = null))
        assertEquals(listOf("baru.test" to null, "lain.test" to "https://lain.test"), SimpananSandi.semua.map { situs(it.asal) to it.aksi })
        SimpananSandi.aturJangan("https://bank.test", true)
        assertEquals(null, SimpananSandi.tawaran(sandi("bank.test", "x", "y")))
    }

    @Test
    fun manajer_sandi() {
        KeadaanRemoter.tampil = io.github.cafeisekai.reelmaster.remoter.Tampil.Browser
        pasang { LayarRemoter() }
        ada("Cara mengambil file")
        KeadaanBrowser.buka("contoh.com/masuk")
        ada("Isi https://contoh.com/masuk")

        // Setelah masuk akun, ditanya lalu disimpan.
        KeadaanBrowser.tawarkanSandi(sandi("contoh.com", "budi@contoh.com", "satu-rahasia"))
        ada("Simpan sandi untuk contoh.com?")
        potretSemua("sandi-tawaran")
        layar.onNodeWithText("Simpan").performClick()
        ada("Sandi disimpan")
        KeadaanBrowser.tawarkanSandi(sandi("bank.test", "budi", "x"))
        ada("Jangan tanya lagi di situs ini")
        layar.onNodeWithText("Jangan tanya lagi di situs ini").performClick()

        // Kembali ke formulirnya: satu ketukan mengisi.
        var terisi = -1
        KeadaanBrowser.pilihanSandi = PilihanSandi(KeadaanBrowser.aktif!!, SimpananSandi.semua + sandi("contoh.com", "", "z"), { terisi = it; KeadaanBrowser.pilihanSandi = null }, {})
        ada("Tanpa nama pengguna")
        potret("sandi-isi")
        layar.onNodeWithText("budi@contoh.com").performClick()
        assertEquals(0, terisi)

        // Manajernya dikunci sidik jari.
        val (tersedia, minta) = PintuSidik.tersedia to PintuSidik.minta
        var jawab: ((String?) -> Unit)? = null
        PintuSidik.tersedia = { true }
        PintuSidik.minta = { _, _, hasil -> jawab = hasil }
        try {
            layar.onNodeWithContentDescription("Menu browser").performClick()
            ada("Manajer Sandi")
            potretSemua("browser-menu")
            layar.onNodeWithText("Manajer Sandi").performClick()
            tunggu { jawab != null }
            assertEquals(0, layar.onAllNodesWithText("budi@contoh.com").fetchSemanticsNodes().size)
            layar.runOnUiThread { jawab!!("") }
            ada("Manajer Sandi terkunci")
            jawab = null
            layar.onNodeWithText("Buka").performClick()
            layar.runOnUiThread { jawab!!(null) }
        } finally {
            PintuSidik.tersedia = tersedia
            PintuSidik.minta = minta
        }
        ada("budi@contoh.com")
        ada("Tidak ditanya lagi")
        potret("sandi-daftar")

        layar.onNodeWithContentDescription("Tambah sandi").performClick()
        ada("Buat sandi acak")
        layar.onNodeWithText("Situs").performTextReplacement("bukan situs")
        layar.onNodeWithText("Buat sandi acak").performClick()
        layar.onNodeWithText("Simpan").performClick()
        ada("Tulis alamat situsnya")
        layar.onNodeWithText("Situs").performTextReplacement("lain.test")
        layar.onNodeWithContentDescription("Lihat sandi").performClick()
        potretSemua("sandi-tambah")
        layar.onNodeWithText("Simpan").performClick()
        ada("lain.test")
        assertEquals(18, SimpananSandi.semua.single { it.asal == "https://lain.test" }.sandi.length)
        layar.onNodeWithText("lain.test").performClick()
        ada("Hapus sandi ini")
        layar.onNodeWithText("Hapus sandi ini").performClick()
        ada("Hapus sandi ini?")
        layar.onNodeWithText("Hapus").performClick()
        layar.waitForIdle()
        assertEquals(listOf("https://contoh.com"), SimpananSandi.semua.map { it.asal })
        layar.onNodeWithContentDescription("Kembali").performClick()
        ada("Isi https://contoh.com/masuk")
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
