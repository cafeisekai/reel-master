package io.github.cafeisekai.reelmaster.pengaturan

import android.app.Activity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.Tab
import io.github.cafeisekai.reelmaster.UjiLayar
import io.github.cafeisekai.reelmaster.jaringan.Jaringan
import io.github.cafeisekai.reelmaster.kunci.SidikJari
import io.github.cafeisekai.reelmaster.pembaruan.Pembaruan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h780dp-xhdpi")
class UjiPengaturan : UjiLayar() {
    private var server: ServerTiruan? = null
    private val bukaan = mutableListOf<HalamanKArchiver>()

    @Before
    fun bersih() {
        Reel.kemudi.mintaPengaturan = null
        Reel.kemudi.mintaTerminal = null
        Pembaruan.ganti(null)
    }

    @After
    fun mati() {
        server?.tutup()
        PintuSidik.tersedia = SidikJari::tersedia
        PintuSidik.minta = { a, j, h -> SidikJari.minta(a, j, h) }
    }

    private fun buka(halaman: String? = null) {
        Reel.kemudi.mintaPengaturan = halaman
        pasang { LayarPengaturan { bukaan.add(it) } }
    }

    private fun ada(teks: String, sebagian: Boolean = false) = layar.onAllNodesWithText(teks, substring = sebagian).fetchSemanticsNodes().isNotEmpty()
    /** Teks yang benar-benar tergambar (InputText menyimpan isi asli walau disamarkan, jadi tidak dihitung). */
    private fun terlihat(teks: String) = layar.onAllNodes(
        SemanticsMatcher("tergambar: $teks") { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { teks in it.text } ||
                n.config.getOrNull(SemanticsProperties.EditableText)?.text?.contains(teks) == true
        }
    ).fetchSemanticsNodes().isNotEmpty()

    private fun tunggu(teks: String, sebagian: Boolean = false) = layar.tunggu { ada(teks, sebagian) }
    private fun klik(teks: String) = layar.onNodeWithText(teks).performScrollTo().performClick()
    private fun isian(label: String) = layar.onNode(hasSetTextAction() and hasText(label, substring = true))
    private fun ketik(label: String, teks: String) = isian(label).performScrollTo().performTextInput(teks)

    private fun serverLengkap() = ServerTiruan().apply {
        balas("GET /api/accounts", AKUN)
        balas("GET /api/rclone", RCLONE)
        balas("GET /api/ytdlp", YTDLP)
        balas("GET /api/sources", SUMBER)
        balas("GET /api/profiles", PROFIL)
        balas("GET /api/jalur", """{"upload":2,"maks":4,"titip":"pikpak:reel-titipan"}""")
        balas("GET /api/presets", preset())
        balas("GET /api/fonts", FONT)
    }.also { server = it }

    // ---------- halaman utama ----------

    @Test
    fun utama_dan_halaman_statis() {
        buka()
        potret("atur-utama")
        klik("Tampilan")
        assertEquals(listOf(HalamanKArchiver.TAMPILAN), bukaan)
        klik("File dan arsip")
        potret("atur-file-arsip")
        klik("Akses tinggi")
        assertEquals(HalamanKArchiver.AKSES_TINGGI, bukaan.last())
        layar.onNodeWithContentDescription("Kembali").performClick()
        klik("Yang baru")
        potret("atur-yang-baru")
        layar.onNodeWithContentDescription("Kembali").performClick()
        klik("Kredit")
        potret("atur-kredit")
        klik("Tentang KArchiver dan log")
        assertEquals(HalamanKArchiver.TENTANG, bukaan.last())
    }

    @Test
    fun kunci_reeloff() {
        val s = ServerTiruan().also { server = it }
        val kunci = "7K2QF-9XWMA-3T8RC-BV5ND-H4ZEP"
        s.balas("POST /v1/viewers", """{"error":"Alamat tidak ada"}""", 404)
        buka(Halaman.PENONTON)
        tunggu("Server belum mengenal kunci ReelOFF", sebagian = true)
        s.balas("POST /v1/viewers", """{"required":false,"viewers":[]}""")
        layar.onNodeWithText("Coba lagi").performClick()
        tunggu("Buat satu kunci dulu")
        klik("Wajibkan kunci")
        assertFalse("tanpa kunci tidak bisa diwajibkan", ada("Wajibkan kunci?"))
        ketik("Untuk siapa", "HP utama")
        s.balas("POST /v1/viewers", """{"required":false,"key":"$kunci","viewers":[{"id":"aa","name":"HP utama","created_at":1798680000}]}""")
        klik("Buat kunci")
        tunggu(kunci)
        assertEquals("""{"action":"add","name":"HP utama"}""", s.badan("POST /v1/viewers").toString())
        potretSemua("atur-penonton-kunci")
        layar.onNodeWithText("Salin").performClick()
        val papan = RuntimeEnvironment.getApplication().getSystemService(android.content.ClipboardManager::class.java).primaryClip!!
        assertEquals(kunci, papan.getItemAt(0).text.toString())
        assertTrue(papan.description.extras.getBoolean("android.content.extra.IS_SENSITIVE"))
        layar.onNodeWithText("Sudah kusimpan").performClick()
        assertFalse(terlihat(kunci))
        tunggu("Kunci yang aktif (1)")
        potret("atur-penonton")

        klik("Wajibkan kunci")
        tunggu("Wajibkan kunci?")
        potretSemua("atur-penonton-wajib")
        s.balas("POST /v1/viewers", """{"required":true,"viewers":[{"id":"aa","name":"HP utama","created_at":1798680000}]}""")
        layar.onNodeWithText("Wajibkan").performClick()
        tunggu("Tanpa kunci, ReelOFF tidak menampilkan koleksimu")
        assertEquals("""{"action":"require","on":true}""", s.badan("POST /v1/viewers").toString())
        klik("Cabut")
        tunggu("Cabut kunci HP utama?")
        layar.onAllNodesWithText("Cabut")[1].performClick()
        layar.tunggu { s.badan("POST /v1/viewers").toString() == """{"action":"delete","id":"aa"}""" }
    }

    @Test
    fun utama_huruf_besar() {
        RuntimeEnvironment.setFontScale(1.3f)
        buka()
        potret("atur-utama-huruf-13")
    }

    @Test
    fun sidik_jari() {
        var punyaKunci = false
        var jawab: ((String?) -> Unit)? = null
        PintuSidik.tersedia = { punyaKunci }
        PintuSidik.minta = { _: Activity, _, h -> jawab = h }
        buka()
        klik("Kunci sidik jari")
        assertFalse(Reel.setelan.kunciSidikJari.nilai)
        assertNull(jawab)
        layar.onNodeWithText("belum punya kunci layar", substring = true).assertExists()
        potretSemua("atur-tanpa-kunci-layar")
        layar.onNodeWithText("Mengerti").performClick()

        punyaKunci = true
        klik("Kunci sidik jari")
        assertFalse("belum dijawab", Reel.setelan.kunciSidikJari.nilai)
        layar.runOnUiThread { jawab!!(null) }
        assertTrue(Reel.setelan.kunciSidikJari.nilai)
        // Mematikan juga minta sidik jari; ditutup pemakai = tetap nyala.
        klik("Kunci sidik jari")
        layar.runOnUiThread { jawab!!("") }
        assertTrue(Reel.setelan.kunciSidikJari.nilai)
        klik("Kunci sidik jari")
        layar.runOnUiThread { jawab!!(null) }
        assertFalse(Reel.setelan.kunciSidikJari.nilai)
    }

    // ---------- kunci admin ----------

    @Test
    fun kunci_benar_disimpan_salah_tidak() {
        val s = ServerTiruan(denganKunci = false).also { server = it }
        s.balas("POST /v1/label", """{"error":"Unauthorized"}""", 401)
        buka(Halaman.KUNCI_ADMIN)
        potret("atur-kunci-kosong")
        ketik("Kunci Admin", "salah-123")
        klik("Uji dan simpan")
        tunggu("Kunci salah", sebagian = true)
        assertNull(Reel.jaringan.kunci())
        assertFalse(ada("Simpan tanpa diuji"))

        s.balas("POST /v1/label", """{"error":"ids kosong"}""", 400)
        isian("Kunci Admin").performTextClearance()
        ketik("Kunci Admin", "  benar-rahasia \n")
        assertFalse("disamarkan", terlihat("benar-rahasia"))
        klik("Uji dan simpan")
        tunggu("Kunci tersimpan")
        assertEquals("benar-rahasia", Reel.jaringan.kunci())
        assertFalse(terlihat("benar-rahasia"))
        potret("atur-kunci-tersimpan")

        klik("Hapus dari HP ini")
        potretSemua("atur-kunci-hapus")
        layar.onNodeWithText("Hapus").performClick()
        assertNull(Reel.jaringan.kunci())
    }

    @Test
    fun kunci_saat_luring_hanya_disimpan_bila_dipilih() {
        Reel.setelan.alamatWorker.atur("http://127.0.0.1:1")
        buka(Halaman.KUNCI_ADMIN)
        ketik("Kunci Admin", "kunci-luring")
        klik("Uji dan simpan")
        tunggu("Simpan tanpa diuji")
        assertNull(Reel.jaringan.kunci())
        potret("atur-kunci-luring")
        klik("Simpan tanpa diuji")
        assertEquals("kunci-luring", Reel.jaringan.kunci())
    }

    @Test
    fun alamat_vps() {
        buka(Halaman.KUNCI_ADMIN)
        klik("Lanjutan: alamat VPS")
        ketik("Alamat VPS", "http://jahat.contoh")
        klik("Simpan alamat")
        assertEquals("", Reel.setelan.alamatVps.nilai)
        layar.onNodeWithText("Alamat harus seperti", substring = true).assertExists()
        potret("atur-kunci-alamat")
        isian("Alamat VPS").performTextClearance()
        ketik("Alamat VPS", "https://vps.contoh.com/")
        klik("Simpan alamat")
        assertEquals("https://vps.contoh.com", Reel.setelan.alamatVps.nilai)
    }

    // ---------- akun ----------

    @Test
    fun akun_ia() {
        val s = serverLengkap()
        s.balas("POST /api/accounts/a2/tes", AKUN.dropLast(1) + ""","message":"Kunci sah (cadangan), antrean IA lancar."}""")
        s.balas("POST /api/accounts/a2/utama", AKUN)
        buka(Halaman.AKUN_IA)
        tunggu("Tambah akun")
        potret("atur-akun")
        layar.onAllNodesWithText("Uji")[1].performScrollTo().performClick()
        tunggu("antrean IA lancar", sebagian = true)
        klik("Jadikan utama")
        layar.tunggu { s.hitung("POST /api/accounts/a2/utama") == 1 }
        tunggu("Akun utama diganti.")
        layar.onAllNodesWithText("Hapus")[0].performScrollTo().assertIsEnabled().performClick()
        layar.onNodeWithText("Hapus akun ••••Q7xp?").assertExists()
        potretSemua("atur-akun-hapus")
    }

    @Test
    fun akun_terakhir_dan_upload_terblokir() {
        val s = ServerTiruan().also { server = it }
        s.balas("GET /api/accounts", """{"blocked":"IA membalas 503 SlowDown","accounts":[{"id":"a1","name":"","last4":"Q7xp"}]}""")
        s.balas("POST /api/upload/buka", AKUN)
        buka(Halaman.AKUN_IA)
        tunggu("Buka upload lagi")
        assertFalse(ada("Hapus"))
        potret("atur-akun-terblokir")
        klik("Buka upload lagi")
        tunggu("Upload dibuka lagi.")
    }

    @Test
    fun akun_tambah_mengirim_kunci_lalu_mengosongkan() {
        val s = serverLengkap()
        s.balas("POST /api/accounts", AKUN)
        buka(Halaman.AKUN_IA)
        tunggu("Access key")
        ketik("Access key", "AKSES-CONTOH-1")
        ketik("Secret key", "RAHASIA-CONTOH-1")
        assertFalse(terlihat("RAHASIA-CONTOH-1"))
        layar.onAllNodesWithText("Tambah akun")[1].performScrollTo().performClick()
        tunggu("Akun tersimpan.")
        assertEquals("RAHASIA-CONTOH-1", s.badan("POST /api/accounts").getString("secret"))
        assertFalse(ada("AKSES-CONTOH-1", sebagian = true))
    }

    // ---------- remoter ----------

    @Test
    fun remoter_dan_cli() {
        serverLengkap()
        buka(Halaman.REMOTER)
        tunggu("2 remote", sebagian = true)
        tunggu("Versi 2026.12.01")
        potret("atur-remoter")
        layar.onAllNodesWithText("Atur lewat CLI")[0].performClick()
        assertEquals("ssh -t vps rclone config", Reel.kemudi.mintaTerminal!!.perintah)
        assertTrue(Reel.kemudi.mintaTerminal!!.sesiBaru)
        assertFalse(Reel.kemudi.mintaTerminal!!.jalankan)
        assertEquals(Tab.TERMUX, Reel.kemudi.tab)
    }

    @Test
    fun remoter_mesin_lama() {
        val s = ServerTiruan().also { server = it }
        s.balas("GET /api/sources", SUMBER)
        buka(Halaman.REMOTER)
        tunggu("Mesin VPS perlu diperbarui. rclone", sebagian = true)
        potret("atur-remoter-mesin-lama")
        klik("Sumber per situs")
        tunggu("Situs contoh")
        layar.onNodeWithContentDescription("Kembali").performClick()
        klik("rclone")
        tunggu("Mesin VPS perlu diperbarui")
        potret("atur-rclone-mesin-lama")
    }

    @Test
    fun tanpa_kunci() {
        server = ServerTiruan(denganKunci = false)
        buka(Halaman.REMOTER)
        potret("atur-tanpa-kunci")
        assertEquals(0, server!!.permintaan.size)
        layar.onNodeWithText("Buka Kunci Admin").performClick()
        layar.onNodeWithText("Uji dan simpan").assertExists()
    }

    @Test
    fun rclone_tambah_dengan_isian_dinamis() {
        val s = serverLengkap()
        s.balas("POST /api/rclone", RCLONE)
        s.balas("POST /api/rclone/uji", """{"ok":false,"pesan":"sambungan ditolak"}""")
        buka(Halaman.REMOTER)
        klik("rclone")
        tunggu("gdrive")
        layar.onAllNodesWithText("Uji")[0].performClick()
        tunggu("Gagal: sambungan ditolak")
        potret("atur-rclone")
        klik("Tambah remote")
        ketik("Nama remote", "drive2")
        layar.onNodeWithText("Simpan remote").assertDoesNotExist()
        klik("Google Drive")
        assertTrue(ada("rclone authorize \"drive\""))
        layar.onNodeWithText("Simpan remote").performScrollTo().assertIsNotEnabled()
        potret("atur-rclone-tambah-drive")
        klik("Buka di Termux")
        assertEquals("rclone authorize \"drive\"", Reel.kemudi.mintaTerminal!!.perintah)

        klik("SFTP")
        assertFalse(ada("rclone authorize \"drive\""))
        assertFalse(ada("Token (wajib)"))
        ketik("Host", "contoh.com")
        ketik("Kata sandi", "sandi-rahasia")
        assertFalse("rahasia tidak tampil", terlihat("sandi-rahasia"))
        potret("atur-rclone-tambah-sftp")
        klik("Simpan remote")
        tunggu("Remote drive2 tersimpan.")
        val b = s.badan("POST /api/rclone")
        assertEquals("sftp", b.getString("jenis"))
        assertEquals("sandi-rahasia", b.getJSONObject("isian").getString("pass"))
        assertFalse(b.getJSONObject("isian").has("user"))
        assertFalse(terlihat("sandi-rahasia"))
        layar.tunggu { layar.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).fetchSemanticsNodes().isEmpty() }
        layar.onAllNodesWithText("Hapus")[0].performScrollTo().assertIsEnabled().performClick()
        layar.onNodeWithText("Hapus remote gdrive?").assertExists()
        potretSemua("atur-rclone-hapus")
    }

    @Test
    fun ytdlp() {
        val s = serverLengkap()
        s.balas("POST /api/ytdlp", YTDLP)
        s.balas("POST /api/ytdlp/perbarui", YTDLP.replace("2026.12.01", "2026.12.20"))
        buka(Halaman.REMOTER)
        klik("yt-dlp")
        tunggu("Perbarui yt-dlp")
        potret("atur-ytdlp")
        layar.onNodeWithText("Simpan").performScrollTo().assertIsNotEnabled()
        klik("720p")
        layar.tunggu { layar.onAllNodes(hasText("Simpan") and androidx.compose.ui.test.isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        klik("Simpan")
        layar.tunggu { s.hitung("POST /api/ytdlp") == 1 }
        assertEquals(720, s.badan("POST /api/ytdlp").getInt("tinggi_maks"))
        // Tombolnya mati selama penyimpanan masih berjalan.
        layar.tunggu { layar.onAllNodes(hasText("Perbarui yt-dlp") and androidx.compose.ui.test.isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        klik("Perbarui yt-dlp")
        tunggu("yt-dlp sekarang versi 2026.12.20.")
    }

    @Test
    fun sumber_dan_upload() {
        val s = serverLengkap()
        s.balas("POST /api/sources", SUMBER)
        s.balas("POST /api/profiles", PROFIL)
        buka(Halaman.REMOTER)
        klik("Sumber per situs")
        tunggu("Situs contoh")
        potret("atur-sumber")
        klik("Ubah")
        potret("atur-sumber-ubah")
        klik("Simpan sumber")
        layar.tunggu { s.hitung("POST /api/sources") == 1 }
        assertEquals("s1", s.badan("POST /api/sources").getString("id"))
        assertEquals("", s.badan("POST /api/sources").getString("cookie"))
        tunggu("Sumber tersimpan.")
        layar.onNodeWithContentDescription("Kembali").performClick()
        klik("Upload")
        tunggu("Simpan profil")
        tunggu("Upload bersamaan")
        potret("atur-upload")
        s.balas("POST /api/jalur", """{"upload":3,"maks":4,"titip":"pikpak:reel-titipan"}""")
        klik("3 file")
        layar.tunggu { s.hitung("POST /api/jalur") == 1 }
        assertEquals(3, s.badan("POST /api/jalur").getInt("upload"))
        tunggu("Tersimpan. Berlaku untuk file berikutnya.")
        layar.onNodeWithContentDescription("Tutup pesan").performClick()
        klik("Simpan profil")
        layar.tunggu { s.hitung("POST /api/profiles") == 1 }
        assertEquals(3, s.badan("POST /api/profiles").getJSONArray("profiles").length())
    }

    // ---------- preset ----------

    @Test
    fun preset_salin_dan_simpan() {
        val s = serverLengkap()
        s.balas("POST /api/presets", preset())
        buka(Halaman.PRESET)
        tunggu("Hemat kuota")
        potret("atur-preset")
        klik("2D")
        tunggu("Salin jadi preset baru")
        potret("atur-preset-lihat")
        klik("Salin jadi preset baru")
        layar.onNodeWithText("Salinan 2D").assertExists()
        isian("CRF").performScrollTo().performTextClearance()
        ketik("CRF", "60")
        layar.onNodeWithText("Simpan preset").performScrollTo().assertIsNotEnabled()
        isian("CRF").performScrollTo().performTextClearance()
        ketik("CRF", "28")
        klik("Simpan preset")
        tunggu("Preset tersimpan.")
        val b = s.badan("POST /api/presets")
        assertFalse(b.has("id"))
        assertEquals("Salinan 2D", b.getString("nama"))
        assertEquals(28, b.getInt("crf"))
        tunggu("Buatan kamu")
    }

    @Test
    @Config(qualifiers = "w360dp-h1900dp-xhdpi")
    fun preset_ubah_uji_dan_font() {
        val s = serverLengkap()
        s.balas("POST /api/presets/uji", """{"uji":"u1"}""", 202)
        s.balas("GET /api/presets/uji/u1", """{"status":"jalan","persen":40}""")
        buka(Halaman.PRESET)
        tunggu("Hemat kuota")
        klik("Hemat kuota")
        tunggu("Ubah")
        klik("Ubah")
        tunggu("Simpan preset")
        assertTrue("peringatan kecepatan 6", ada("Jauh lebih lama dan membebani CPU"))
        klik("Uji 10 detik")
        layar.tunggu { s.hitung("POST /api/presets/uji") == 1 }
        tunggu("0%")
        assertEquals("belum dua detik", 0, s.hitung("GET /api/presets/uji/u1"))
        layar.maju(2100)
        tunggu("40%")
        layar.onNodeWithText("Sedang diuji…").assertIsNotEnabled()
        s.balas("GET /api/presets/uji/u1", """{"status":"selesai","ukuran":1234567,"detik":10.0,"lama":48.2,"fps":5.0,"kbps":987}""")
        layar.maju(2100)
        tunggu("Bitrate 987 kbps")
        layar.onNodeWithText("Kecepatan 0,21×", substring = true).assertExists()
        potret("atur-preset-ubah")
        val n = s.hitung("GET /api/presets/uji/u1")
        layar.maju(10_000)
        assertEquals("berhenti bertanya setelah selesai", n, s.hitung("GET /api/presets/uji/u1"))

        klik("Font SRT")
        tunggu("Huruf Saya")
        potretSemua("atur-preset-font")
    }

    @Test
    fun preset_sibuk_dan_hapus() {
        val s = serverLengkap()
        s.balas("GET /api/presets", preset(sibuk = true))
        buka(Halaman.PRESET)
        tunggu("Hemat kuota")
        klik("Hemat kuota")
        tunggu("Uji 10 detik")
        layar.onNodeWithText("Uji 10 detik").performScrollTo().assertIsNotEnabled()
        layar.onNodeWithText("Ada job berjalan", substring = true).assertExists()
        klik("Hapus")
        layar.onNodeWithText("Hapus preset Hemat kuota?").assertExists()
        potretSemua("atur-preset-hapus")
    }

    @Test
    fun preset_mesin_lama_pakai_profil() {
        val s = ServerTiruan().also { server = it }
        s.balas("GET /api/profiles", PROFIL)
        buka(Halaman.PRESET)
        tunggu("Simpan profil")
        potret("atur-preset-mesin-lama")
    }
}
