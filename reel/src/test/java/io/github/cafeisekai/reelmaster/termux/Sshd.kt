package io.github.cafeisekai.reelmaster.termux

import android.os.Looper
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.robolectric.Shadows.shadowOf

/** sshd dan tmux sungguhan sebagai anak proses uji. Dilewati bila tidak terpasang. */
class Sshd(nama: String, barisKunci: String, tambahan: String = "") : AutoCloseable {
    // Harus di bawah folder yang tidak bisa ditulisi orang lain (StrictModes menolak /tmp).
    val dir = File("build/uji-ssh/$nama").absoluteFile
    val port = portBebas()
    val pengguna: String = System.getProperty("user.name")
    private val proses: Process
    private val tmux = File(dir, "t")

    init {
        assumeTrue("sshd dan tmux tidak terpasang", File(SSHD).canExecute() && File("/usr/bin/tmux").canExecute())
        dir.deleteRecursively()
        tmux.mkdirs()
        if (pengguna == "root") File("/run/sshd").mkdirs()
        jalan("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", "$dir/host")
        File(dir, "kunci").writeText(barisKunci + "\n")
        jalan("chmod", "-R", "go-rwx", dir.path)
        // Sama dengan konfigurasi buatan perintah PRD, ditambah folder soket tmux sendiri.
        File(dir, "sshd_config").writeText(
            """
            Port $port
            ListenAddress 127.0.0.1
            HostKey $dir/host
            AuthorizedKeysFile $dir/kunci
            PidFile $dir/sshd.pid
            PasswordAuthentication no
            KbdInteractiveAuthentication no
            PubkeyAuthentication yes
            SetEnv TMUX_TMPDIR=$tmux
            """.trimIndent() + "\n" + tambahan + "\n"
        )
        proses = ProcessBuilder(SSHD, "-D", "-e", "-f", "$dir/sshd_config")
            .redirectErrorStream(true).redirectOutput(File(dir, "sshd.log")).start()
        tungguPort(port)
    }

    fun sidik(): String = jalan("ssh-keygen", "-lf", "$dir/host.pub").split(' ')[1]

    fun tmux(vararg argumen: String): String = jalan("env", "TMUX_TMPDIR=$tmux", "tmux", *argumen)

    override fun close() {
        runCatching { tmux("kill-server") }
        proses.destroy()
        proses.waitFor()
    }

    companion object {
        const val SSHD = "/usr/sbin/sshd"

        fun portBebas() = ServerSocket(0).use { it.localPort }

        fun jalan(vararg perintah: String): String {
            val p = ProcessBuilder(*perintah).redirectErrorStream(true).start()
            val keluaran = p.inputStream.readBytes().decodeToString()
            check(p.waitFor() == 0) { "${perintah.joinToString(" ")}: $keluaran" }
            return keluaran
        }

        fun tungguPort(port: Int) = repeat(100) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) }
                return
            } catch (_: Exception) {
                Thread.sleep(50)
            }
        }
    }
}

/** Penerus TCP yang bisa diputus mendadak, meniru sambungan yang hilang. */
class Penerus(private val tujuan: Int) : AutoCloseable {
    private val server = ServerSocket(0)
    private val soket = mutableListOf<Socket>()
    val port = server.localPort

    init {
        thread(isDaemon = true) {
            while (true) {
                val masuk = runCatching { server.accept() }.getOrNull() ?: break
                val keluar = Socket("127.0.0.1", tujuan)
                synchronized(soket) { soket += masuk; soket += keluar }
                salurkan(masuk, keluar)
                salurkan(keluar, masuk)
            }
        }
    }

    private fun salurkan(dari: Socket, ke: Socket) = thread(isDaemon = true) {
        runCatching { dari.getInputStream().copyTo(ke.getOutputStream()) }
        runCatching { ke.close() }
    }

    fun putus() = synchronized(soket) {
        soket.forEach { runCatching { it.close() } }
        soket.clear()
    }

    override fun close() {
        putus()
        server.close()
    }
}

/** Tunggu sambil menjalankan antrean thread utama Robolectric. */
fun tunggu(apa: String, ms: Long = 15_000, syarat: () -> Boolean) {
    val batas = System.currentTimeMillis() + ms
    while (System.currentTimeMillis() < batas) {
        shadowOf(Looper.getMainLooper()).idle()
        if (syarat()) return
        Thread.sleep(20)
    }
    fail("Terlalu lama menunggu: $apa")
}
