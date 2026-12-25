package io.github.cafeisekai.reelmaster.termux

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.termux.terminal.TerminalSession
import io.github.cafeisekai.reelmaster.MintaTerminal
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.brankasUji
import java.io.File
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Klien SSH, emulator, dan pengelola sesi terhadap OpenSSH sungguhan. */
@RunWith(RobolectricTestRunner::class)
class UjiSsh {
    private val tutup = mutableListOf<AutoCloseable>()

    @Before
    fun siapkan() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("reel_setelan", 0).edit().clear().commit()
        app.getSharedPreferences("reel_brankas", 0).edit().clear().commit()
        Reel.mulai(app, brankasUji(app))
    }

    @After
    fun bereskan() {
        PengelolaSesi.satu.lepas()
        tutup.reversed().forEach { it.close() }
    }

    private fun server(nama: String) = Sshd(nama, KunciSsh.barisPublik(KunciSsh.ambil(Reel.brankas))).also { tutup += it }

    private fun TerminalSession.teks(): String = emulator.screen.transcriptText

    /** Sambungan langsung ke emulator, tanpa pengelola. */
    private fun terminal(s: SambunganSsh, perintah: String, akhir: MutableList<Akhir> = mutableListOf()): TerminalSession {
        val t = TerminalSession(object : TerminalSession.Saluran {
            override fun kirim(data: ByteArray) = s.kirim(data)
            override fun ukuran(kolom: Int, baris: Int, lebarPx: Int, tinggiPx: Int) = s.ukuran(kolom, baris)
        }, 1000, KlienBisu)
        t.updateSize(80, 24, 8, 16)
        s.mulaiTerminal(perintah, 80, 24, { d, n -> t.terima(d, 0, n) }, { synchronized(akhir) { akhir += it } })
        return t
    }

    private fun buka(sshd: Sshd, port: Int = sshd.port, sidikLama: String? = null) =
        SambunganSsh.buka("127.0.0.1", port, sshd.pengguna, KunciSsh.ambil(Reel.brankas), sidikLama).also { s -> tutup += AutoCloseable { s.tutup() } }

    @Test
    fun kunci_publik_berformat_openssh_dan_tetap() {
        val baris = KunciSsh.barisPublik(KunciSsh.ambil(Reel.brankas))
        assertTrue(baris.matches(Regex("ecdsa-sha2-nistp256 [A-Za-z0-9+/=]+ reel-master")))
        assertEquals("dibuat sekali", baris, KunciSsh.barisPublik(KunciSsh.ambil(Reel.brankas)))
        val f = File("build/uji-ssh/pub").apply { parentFile!!.mkdirs(); writeText(baris + "\n") }
        if (File(Sshd.SSHD).exists()) assertTrue(Sshd.jalan("ssh-keygen", "-lf", f.path).contains("ECDSA"))
    }

    @Test
    fun perintah_diketik_terbaca_ukuran_sampai_dan_sesi_bertahan() {
        val sshd = server("tmux")
        val s = buka(sshd)
        assertEquals("sidik sama dengan ssh-keygen", sshd.sidik(), s.sidik)
        val t = terminal(s, "tmux -u new-session -A -s reel")
        t.write("echo halo-\$((6*7)) é✓ \$TERM; export TANDA=ingat\r")
        tunggu("keluaran echo") { "halo-42" in t.teks() }
        assertTrue(t.teks(), "é✓" in t.teks())

        t.updateSize(101, 33, 8, 16)
        // Baris status tmux memakai satu baris.
        tunggu("ukuran di server") { sshd.tmux("display-message", "-p", "-t", "reel", "#{pane_width}x#{pane_height}").trim() == "101x32" }
        t.write("clear; stty size\r")
        tunggu("stty size") { "32 101" in t.teks() }

        val benangSebelum = benang()
        s.tutup()
        tunggu("thread selesai") { benang().none { it.startsWith("reel-ssh") } && benang().none { "sshj" in it || it.startsWith("Reader") } }
        assertTrue(benangSebelum.isNotEmpty())

        val lagi = buka(sshd, sidikLama = s.sidik)
        val t2 = terminal(lagi, "tmux -u new-session -A -s reel")
        t2.write("clear; echo [\$TANDA]\r")
        tunggu("sesi yang sama") { "[ingat]" in t2.teks() }
        assertEquals(1, sshd.tmux("ls").trim().lines().size)
    }

    private fun benang() = Thread.getAllStackTraces().keys.filter { it.isAlive }.map { it.name }
        .filter { it.startsWith("reel-ssh") || "sshj" in it || it.startsWith("Reader") || "Keep-Alive" in it }

    @Test
    fun kunci_salah_dan_sidik_berubah_ditolak() {
        val sshd = server("tolak")
        val lain = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertThrows(KunciDitolak::class.java) { SambunganSsh.buka("127.0.0.1", sshd.port, sshd.pengguna, lain, null) }
        val e = assertThrows(SidikBerubah::class.java) { buka(sshd, sidikLama = "SHA256:bukanSidikYangBenar") }
        assertEquals(sshd.sidik(), e.baru)
    }

    /** Algoritma bawaan OpenSSH 10 (Termux): tanpa ssh-rsa/SHA-1 dan tanpa DH modp. */
    @Test
    fun algoritma_openssh_terbaru_disepakati() {
        val sshd = Sshd(
            "modern", KunciSsh.barisPublik(KunciSsh.ambil(Reel.brankas)),
            """
            KexAlgorithms sntrup761x25519-sha512@openssh.com,curve25519-sha256,curve25519-sha256@libssh.org,ecdh-sha2-nistp256,ecdh-sha2-nistp384,ecdh-sha2-nistp521
            Ciphers chacha20-poly1305@openssh.com,aes128-gcm@openssh.com,aes256-gcm@openssh.com,aes128-ctr,aes192-ctr,aes256-ctr
            MACs umac-128-etm@openssh.com,hmac-sha2-256-etm@openssh.com,hmac-sha2-512-etm@openssh.com,hmac-sha2-256,hmac-sha2-512
            HostKeyAlgorithms ssh-ed25519
            PubkeyAcceptedAlgorithms ecdsa-sha2-nistp256
            LogLevel DEBUG1
            """.trimIndent(),
        ).also { tutup += it }
        assertEquals(0 to "ok\n", buka(sshd).jalankan("echo ok"))
        val log = File(sshd.dir, "sshd.log").readLines().filter { "kex: " in it }
        println(log.joinToString("\n"))
    }

    @Test
    fun putus_dan_keluar_dibedakan() {
        val sshd = server("putus")
        val penerus = Penerus(sshd.port).also { tutup += it }
        val akhir = mutableListOf<Akhir>()
        val t = terminal(buka(sshd, penerus.port), "tmux -u new-session -A -s reel", akhir)
        tunggu("tmux tampil") { "[reel]" in t.teks() }
        penerus.putus()
        tunggu("putus terdeteksi") { synchronized(akhir) { akhir.toList() } == listOf(Akhir.PUTUS) }

        val akhir2 = mutableListOf<Akhir>()
        val t2 = terminal(buka(sshd), "tmux -u new-session -A -s reel", akhir2)
        tunggu("tmux tampil lagi") { "[reel]" in t2.teks() }
        t2.write("exit\r")
        tunggu("keluar terdeteksi") { synchronized(akhir2) { akhir2.toList() } == listOf(Akhir.SELESAI) }
    }

    @Test
    fun pengelola_menyambung_mengetik_tanpa_enter_dan_memulihkan() {
        val sshd = server("kelola")
        val penerus = Penerus(sshd.port).also { tutup += it }
        val p = PengelolaSesi.satu
        p.port = penerus.port
        p.pengguna = sshd.pengguna
        p.tundaKetikMs = 0
        var dinyalakan = 0
        p.nyalakanServer = { dinyalakan++ }

        p.ujiSambungan()
        tunggu("uji sambungan") { p.siap.nilai }
        assertEquals(sshd.sidik(), p.sidik.nilai)
        val utama = p.aktif!!
        tunggu("sesi utama") { utama.keadaan.jenis == Jenis.TERSAMBUNG }
        assertTrue(dinyalakan >= 1)

        // Hanya diketikkan: baris baru dibuang, perintah tidak jalan sebelum Enter.
        p.tangani(MintaTerminal("echo ra\nhasia-\$((1+1))\r\n"))
        tunggu("teks diketik") { "rahasia-" in utama.terminal.teks() }
        Thread.sleep(500)
        assertTrue("belum dijalankan", "rahasia-2" !in utama.terminal.teks())
        utama.terminal.write("\r")
        tunggu("dijalankan") { "rahasia-2" in utama.terminal.teks() }

        // Sesi tmux sisa di server tidak boleh ditempeli tab baru.
        sshd.tmux("new-session", "-d", "-s", "reel-2")
        p.tangani(MintaTerminal("echo baru-\$((2+3))", sesiBaru = true, jalankan = true, nama = "VPS"))
        val kedua = p.aktif!!
        tunggu("sesi kedua") { "baru-5" in kedua.terminal.teks() }
        assertEquals("reel-3", kedua.id)
        assertEquals("VPS", kedua.nama)

        penerus.putus()
        tunggu("terputus") { utama.keadaan.jenis == Jenis.PUTUS && kedua.keadaan.jenis == Jenis.PUTUS }
        p.pilih(utama)
        tunggu("sambung lagi") { utama.keadaan.jenis == Jenis.TERSAMBUNG && "rahasia-2" in utama.terminal.teks() }

        p.pilih(kedua)
        tunggu("kedua tersambung") { kedua.keadaan.jenis == Jenis.TERSAMBUNG }
        p.tutup(kedua)
        tunggu("sesi tmux dihentikan") { "reel-3" !in sshd.tmux("ls") }

        // Server diganti: ditolak sampai sidik dilupakan.
        p.sidik.atur("SHA256:lama")
        penerus.putus()
        tunggu("terputus lagi") { utama.keadaan.jenis == Jenis.PUTUS }
        p.sambung(utama)
        tunggu("ditolak") { utama.keadaan.jenis == Jenis.SIDIK }
        p.lupakanSidik()
        tunggu("diterima lagi") { utama.keadaan.jenis == Jenis.TERSAMBUNG }
        assertEquals(sshd.sidik(), p.sidik.nilai)
    }

    /** Perintah penyambungan PRD dijalankan apa adanya di Linux dengan HOME/PREFIX tiruan. */
    @Test
    fun perintah_penyambungan_prd_menerima_kunci_aplikasi() {
        assumeTrue(File(Sshd.SSHD).canExecute())
        assumeTrue("port 8023 dipakai", runCatching { java.net.ServerSocket(8023).close() }.isSuccess)
        val dasar = File("build/uji-ssh/prd").absoluteFile.apply { deleteRecursively() }
        val rumah = File(dasar, "home").apply { mkdirs() }
        val awalan = File(dasar, "usr/bin").apply { mkdirs() }
        Sshd.jalan("ln", "-s", "/bin/sh", "$awalan/sh")
        Sshd.jalan("ln", "-s", Sshd.SSHD, "$awalan/sshd")
        File(awalan, "pkg").apply { writeText("#!/bin/sh\nexit 0\n"); setExecutable(true) }
        Sshd.jalan("chmod", "-R", "go-w", dasar.path)
        if (System.getProperty("user.name") == "root") File("/run/sshd").mkdirs()
        File(rumah, ".termux").mkdirs()
        File(rumah, ".termux/termux.properties").writeText("bell-character = ignore\n# allow-external-apps = false\n")
        val perintah = perintahPenyambungan(KunciSsh.barisPublik(KunciSsh.ambil(Reel.brankas)))
        fun tempel() = Sshd.jalan("env", "HOME=$rumah", "PREFIX=${dasar}/usr", "PATH=$awalan:/usr/sbin:/usr/bin:/bin", "bash", "-c", perintah)
        val pid = File(rumah, ".reelmaster/sshd.pid")
        try {
            val keluaran = tempel()
            assertTrue(keluaran, "Siap. Kode sidik server:" in keluaran)
            Sshd.tungguPort(8023)
            val s = SambunganSsh.buka("127.0.0.1", 8023, System.getProperty("user.name"), KunciSsh.ambil(Reel.brankas), null)
            assertTrue(keluaran, s.sidik in keluaran)
            assertEquals(0 to "ok\n", s.jalankan("echo ok"))
            s.tutup()
            tempel() // boleh diulang
            assertEquals(1, File(rumah, ".reelmaster/kunci").readLines().size)
            val setelan = File(rumah, ".termux/termux.properties").readText()
            assertTrue(setelan, "bell-character = ignore" in setelan && "\nallow-external-apps = true" in setelan)
        } finally {
            if (pid.exists()) Sshd.jalan("kill", pid.readText().trim())
        }
    }
}

internal object KlienBisu : com.termux.terminal.TerminalSessionClient {
    override fun onTextChanged(changedSession: TerminalSession) = Unit
    override fun onTitleChanged(changedSession: TerminalSession) = Unit
    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) = Unit
    override fun onPasteTextFromClipboard(session: TerminalSession?) = Unit
    override fun onBell(session: TerminalSession) = Unit
    override fun onColorsChanged(session: TerminalSession) = Unit
    override fun onTerminalCursorStateChange(state: Boolean) = Unit
    override fun getTerminalCursorStyle(): Int? = null
    override fun logError(tag: String?, message: String?) = Unit
    override fun logWarn(tag: String?, message: String?) = Unit
    override fun logInfo(tag: String?, message: String?) = Unit
    override fun logDebug(tag: String?, message: String?) = Unit
    override fun logVerbose(tag: String?, message: String?) = Unit
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
    override fun logStackTrace(tag: String?, e: Exception?) = Unit
    override fun hasLogLevelDebug() = false
    override fun hasLogLevelVerbose() = false
}
