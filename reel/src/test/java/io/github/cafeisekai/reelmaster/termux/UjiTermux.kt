package io.github.cafeisekai.reelmaster.termux

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.provider.DocumentsContract
import android.view.KeyEvent
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.UjiLayar
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class UjiTermux : UjiLayar() {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @After
    fun bereskan() = PengelolaSesi.satu.lepas()

    @Test
    fun perintah_cepat_tombol_nama_dan_rahasia() {
        assertEquals(PERINTAH_BAWAAN, bacaPerintah(""))
        assertEquals(listOf("ssh vps", "ssh -t vps rclone config", "ssh vps reelctl preset", "ssh vps reelctl daftar"), PERINTAH_BAWAAN.map { it.perintah })
        val d = PERINTAH_BAWAAN.geser(0, 1)
        assertEquals(d, bacaPerintah(tulisPerintah(d)))
        assertEquals(emptyList<PerintahCepat>(), bacaPerintah("[]"))
        assertEquals(PERINTAH_BAWAAN, PERINTAH_BAWAAN.geser(0, -1))
        assertEquals("ssh vpsls", tanpaKendali("ssh vps\r\nls\u001b\u0003"))
        assertEquals(TombolTambahan.entries, bacaTombol(""))
        assertEquals(TombolTambahan.TEMPEL, bacaTombol("TEMPEL,ngawur,TEMPEL").first())
        assertEquals(12, bacaTombol("TEMPEL").size)
        assertEquals("reel", namaSesiBaru(emptyList()))
        assertEquals("reel-3", namaSesiBaru(listOf("reel", "reel-2")))
        assertFalse(namaSesiSah("a; rm"))
        assertEquals("'a'\\''b'", kutip("a'b"))
        for (j in listOf("/h/.ssh/id_ed25519", "/h/.ssh/config", "/h/x.pem", "/h/id_rsa", "/h/.ssh/kunci_vps")) assertTrue(j, tampakRahasia(j))
        assertTrue(tampakRahasia("/h/catatan.txt", "-----BEGIN OPENSSH PRIVATE KEY-----"))
        assertFalse(tampakRahasia("/h/.ssh/catatan.txt"))
        assertFalse(tampakRahasia("/h/.bashrc", "export A=1"))
        val p = perintahPenyambungan("ecdsa-sha2-nistp256 AAAA reel-master")
        assertTrue(p.startsWith("pkg install -y openssh tmux >/dev/null && (umask 077;"))
        assertTrue("K='ecdsa-sha2-nistp256 AAAA reel-master'" in p && "KUNCI_APLIKASI" !in p)
    }

    @Test
    fun ctrl_dan_alt_lengket_sekali() {
        val keluar = mutableListOf<List<Int>>()
        val sesi = TerminalSession(object : TerminalSession.Saluran {
            override fun kirim(data: ByteArray) {
                keluar += data.map { it.toInt() }
            }

            override fun ukuran(kolom: Int, baris: Int, lebarPx: Int, tinggiPx: Int) = Unit
        }, 100, KlienBisu)
        val kendali = KendaliTerminal()
        val v = TerminalView(app, null)
        v.setTerminalViewClient(KlienTampilan(kendali) {})
        v.setTextSize(20)
        v.attachSession(sesi)
        v.layout(0, 0, 800, 600)
        kendali.tampilan = v
        fun ketik(c: Char) = v.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD, c.code, false, false)
        kendali.tombol(TombolTambahan.CTRL) {}
        ketik('c'); ketik('c')
        kendali.tombol(TombolTambahan.ALT) {}
        kendali.tombol(TombolTambahan.MIRING) {}
        kendali.tombol(TombolTambahan.ESC) {}
        kendali.tombol(TombolTambahan.ATAS) {}
        kendali.tombol(TombolTambahan.CTRL) {}
        kendali.tombol(TombolTambahan.KIRI) {}
        kendali.tombol(TombolTambahan.TAB) {}
        kendali.tombol(TombolTambahan.PIPA) {}
        v.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        assertEquals(
            listOf(listOf(3), listOf(99), listOf(27, 47), listOf(27), listOf(27, 91, 65), "\u001b[1;5D".map { it.code }, listOf(9), listOf(124), listOf(13)),
            keluar,
        )
        assertFalse(kendali.ctrl || kendali.alt)
    }

    // --- Potret ---

    private fun pasangTermux() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = PAKET_TERMUX })
    }

    private fun siapTerminal(): PengelolaSesi {
        pasangTermux()
        Reel.setelan.sp.edit().putBoolean("termux_siap", true).commit()
        return PengelolaSesi.satu.apply { nyalakanServer = {} }
    }

    private fun SesiTab.isi(teks: String) = teks.toByteArray().let { terminal.terima(it, 0, it.size) }

    private val contoh = "\u001b[32m~\u001b[0m \u001b[1;34m$\u001b[0m ls\r\n\u001b[1;34mstorage\u001b[0m  \u001b[1;34mskrip\u001b[0m  catatan.txt  \u001b[32msalin.sh\u001b[0m\r\n" +
        "\u001b[32m~\u001b[0m \u001b[1;34m$\u001b[0m warna\r\n" + (0..7).joinToString("") { "\u001b[3${it}m warna$it\u001b[0m" + if (it == 3) "\r\n" else "" } + "\r\n" +
        (0..7).joinToString("") { "\u001b[9${it}m terang$it\u001b[0m" + if (it == 3) "\r\n" else "" } + "\r\n" +
        "\u001b[32m~\u001b[0m \u001b[1;34m$\u001b[0m ssh vps\r\nroot@vps:~# reelctl daftar\r\n 12  berjalan  contoh-video  45%\r\n 13  antre     contoh-lain\r\n" +
        "\u001b[7m[reel] 0:ssh*                              10:24 \u001b[0m\r\nroot@vps:~# "

    @Test
    fun potret_panduan() {
        pasangTermux()
        pasang { LayarTermux() }
        potret("termux-panduan")
    }

    @Test
    fun potret_termux_belum_terpasang() {
        pasang { LayarTermux() }
        layar.onNodeWithText("Unduh Termux").assertExists()
        potret("termux-belum-terpasang")
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test
    fun potret_terminal_dan_lembar() {
        val p = siapTerminal()
        val t = p.tab.first()
        t.keadaan = Keadaan(Jenis.TERSAMBUNG)
        val vps = p.tambah("VPS").also { it.keadaan = Keadaan(Jenis.TERSAMBUNG) }
        p.pilih(t)
        assertEquals("reel-2", vps.id)
        pasang { LayarTermux() }
        layar.waitForIdle()
        t.isi(contoh)
        potret("termux-terminal")
        layar.onNodeWithContentDescription("Ctrl").performClick()
        potret("termux-ctrl")
        layar.onNodeWithContentDescription("Perintah cepat").performClick()
        potretSemua("termux-perintah-cepat")
        // Kursor isian di dialog membuat Compose tidak pernah diam di Robolectric: jam dijalankan manual.
        layar.mainClock.autoAdvance = false
        layar.onNodeWithText("Tambah perintah").performClick()
        layar.mainClock.advanceTimeBy(1_000)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/potret/termux-tambah-perintah.png")
    }

    @Test
    fun potret_menu_dan_atur_tombol() {
        val p = siapTerminal()
        p.tab.first().keadaan = Keadaan(Jenis.TERSAMBUNG)
        pasang { LayarTermux() }
        layar.onNodeWithContentDescription("Menu lainnya").performClick()
        potretSemua("termux-menu")
        layar.onNodeWithText("Atur baris tombol").performClick()
        potretSemua("termux-atur-tombol")
    }

    @Test
    fun potret_terputus_gagal_sidik() {
        val p = siapTerminal()
        val t = p.tab.first()
        t.keadaan = Keadaan(Jenis.SELESAI, "Sesi ini sudah keluar. Buka lagi untuk memulai shell baru.")
        pasang { LayarTermux() }
        layar.waitForIdle()
        t.isi(contoh)
        t.keadaan = Keadaan(Jenis.PUTUS, "Sambungan ke Termux terputus. Programmu tetap berjalan di dalam tmux.")
        potret("termux-terputus")
        t.keadaan = Keadaan(Jenis.GAGAL, "Server di Termux belum bisa dihubungi. Buka Termux sebentar, lalu coba lagi.")
        potret("termux-gagal")
        t.keadaan = Keadaan(
            Jenis.SIDIK,
            "Sambungan ditolak karena sidik server berubah. Ini wajar hanya bila Termux dipasang ulang atau folder .reelmaster dihapus.\n\nLama: SHA256:ContohSidikLamaAbcdefghijklmnopqrstuvwxyz012\nBaru: SHA256:ContohSidikBaruAbcdefghijklmnopqrstuvwxyz345",
        )
        potret("termux-sidik")
        layar.onNodeWithText("Lupakan sidik lama").performClick()
        potretSemua("termux-lupakan")
    }

    @Test
    fun potret_terminal_terang() {
        val p = siapTerminal()
        val t = p.tab.first()
        t.keadaan = Keadaan(Jenis.TERSAMBUNG)
        layar.setContent {
            androidx.compose.material3.MaterialExpressiveTheme(colorScheme = androidx.compose.material3.lightColorScheme()) {
                androidx.compose.material3.Surface { LayarTermux() }
            }
        }
        layar.waitForIdle()
        t.isi(contoh)
        potret("termux-terang")
    }

    // --- File Termux ---

    private fun rumahContoh(): Pair<File, TermuxPalsu> {
        val rumah = File("build/uji-ssh/rumah").absoluteFile.apply { deleteRecursively(); mkdirs() }
        File(rumah, ".ssh").mkdirs()
        File(rumah, ".ssh/id_ed25519").writeText("-----BEGIN OPENSSH PRIVATE KEY-----\ncontoh\n")
        File(rumah, ".bashrc").writeText("alias ll='ls -l'\n")
        File(rumah, "skrip/cadangan harian").mkdirs()
        File(rumah, "unduhan").mkdirs()
        File(rumah, "catatan belanja yang namanya panjang sekali supaya terlihat terpotong atau tidak.txt").writeText("x".repeat(1800))
        File(rumah, "salin.sh").writeText("#!/bin/sh\n")
        return rumah to TermuxPalsu.pasang(rumah)
    }

    private fun beriIzin() {
        val pohon = DocumentsContract.buildTreeDocumentUri(OTORITAS_TERMUX, RUMAH_TERMUX)
        app.contentResolver.takePersistableUriPermission(pohon, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        KeadaanBerkas.satu.izin(pohon)
    }

    private fun adaTeks(teks: String) = tunggu(teks) {
        layar.waitForIdle()
        layar.onAllNodesWithText(teks).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun potret_file_tanpa_izin() {
        pasangTermux()
        pasang { LayarFileTermux {} }
        layar.onNodeWithText("Pilih folder Termux").assertExists()
        potret("termux-file-izin")
    }

    @Test
    fun file_dijelajahi_dan_kunci_minta_konfirmasi() {
        pasangTermux()
        rumahContoh()
        beriIzin()
        pasang { LayarFileTermux {} }
        adaTeks(".ssh")
        potret("termux-file")
        layar.onNodeWithContentDescription("Sembunyikan file tersembunyi").performClick()
        layar.onNodeWithText(".ssh").assertDoesNotExist()
        layar.onNodeWithContentDescription("Tampilkan file tersembunyi").performClick()
        layar.onNodeWithText(".ssh").performClick()
        adaTeks("id_ed25519")
        layar.onNodeWithText("id_ed25519").performClick()
        potretSemua("termux-file-aksi")
        layar.onNodeWithText("Bagikan").performClick()
        adaTeks("Ini tampak seperti berkas kunci")
        potretSemua("termux-file-kunci")
        assertNull("belum dibagikan", shadowOf(app).nextStartedActivity)
        layar.onNodeWithText("Tetap bagikan").performClick()
        layar.waitForIdle()
        assertEquals(Intent.ACTION_CHOOSER, shadowOf(app).nextStartedActivity.action)
    }

    @Test
    fun hapus_ganti_nama_dan_folder_baru_aman() {
        val (rumah, _) = rumahContoh()
        beriIzin()
        val k = KeadaanBerkas.satu
        val akses = BerkasTermux(app.contentResolver, DocumentsContract.buildTreeDocumentUri(OTORITAS_TERMUX, RUMAH_TERMUX))
        val perintah = mutableListOf<String>()
        k.jalankanDiTermux = { c ->
            perintah += c
            val p = ProcessBuilder("bash", "-c", c.replace(RUMAH_TERMUX, rumah.path)).start()
            p.waitFor() to ""
        }
        // Tautan ke folder di luar: yang hilang hanya tautannya, seperti ~/storage.
        val luar = File("build/uji-ssh/luar").absoluteFile.apply { deleteRecursively(); mkdirs() }
        File(luar, "foto.jpg").writeText("jangan hilang")
        Sshd.jalan("ln", "-s", luar.path, "$rumah/tautan")

        fun cari(nama: String) = akses.daftar(RUMAH_TERMUX).first { it.nama == nama }
        runBlocking {
            akses.folderBaru(RUMAH_TERMUX, "it's baru")
            assertTrue(File(rumah, "it's baru").isDirectory)
            k.hapus(akses, cari("it's baru"))
            assertTrue("folder kosong dan file tidak butuh SSH", perintah.isEmpty())
            k.gantiNama(akses, cari("salin.sh"), "a'b \$(touch x).sh")
            assertTrue(File(rumah, "a'b \$(touch x).sh").exists())
            assertFalse(File("x").exists() || File(rumah, "x").exists())
            assertThrows(GalatBerkas::class.java) { runBlocking { k.gantiNama(akses, cari(".bashrc"), "unduhan") } }
            k.hapus(akses, cari("skrip"))
            assertFalse(File(rumah, "skrip").exists())
            k.hapus(akses, cari("tautan"))
            assertFalse(File(rumah, "tautan").exists())
            assertTrue("isi di luar tetap ada", File(luar, "foto.jpg").exists())
            assertThrows(GalatBerkas::class.java) { runBlocking { k.hapus(akses, cari(".ssh").copy(id = RUMAH_TERMUX)) } }
        }
        assertEquals("Nama sudah dipakai", periksaNama("a", listOf("a")))
        assertTrue(periksaNama("..", emptyList()) != null && periksaNama("a/b", emptyList()) != null)
    }
}
