package io.github.cafeisekai.reelmaster.termux

import java.io.IOException
import java.security.KeyPair
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Security
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import net.schmizz.keepalive.KeepAliveProvider
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.connection.channel.direct.PTYMode
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.connection.channel.direct.SessionChannel
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.userauth.UserAuthException
import org.bouncycastle.jce.provider.BouncyCastleProvider

/** Sidik server tidak sama dengan yang dicatat. Sambungan ditolak sebelum kunci aplikasi dikirim. */
class SidikBerubah(val lama: String, val baru: String) : IOException("Sidik server berubah")

/** Server tidak menerima kunci aplikasi. */
class KunciDitolak : IOException("Kunci aplikasi ditolak")

/** Cara kanal terminal berakhir. */
enum class Akhir {
    /** Program di server selesai dengan sendirinya (keluar dari shell/tmux). */
    SELESAI,

    /** Sambungan hilang di tengah jalan. */
    PUTUS,
}

/**
 * Satu sambungan SSH (Kotlin/JVM murni). [buka], [jalankan], [mulaiTerminal] memblokir: panggil di thread latar.
 * [kirim], [ukuran], [tutup] aman dipanggil dari thread utama.
 */
class SambunganSsh private constructor(private val klien: SSHClient, val sidik: String) {
    private val penulis = Executors.newSingleThreadExecutor { r -> Thread(r, "reel-ssh-tulis").apply { isDaemon = true } }
    private var sesi: Session? = null
    private var kanal: Session.Command? = null

    @Volatile private var ditutup = false

    val tersambung: Boolean get() = !ditutup && klien.isConnected

    /** Jalankan satu perintah tanpa PTY. Mengembalikan kode keluar dan keluarannya. */
    fun jalankan(perintah: String, detik: Long = 15): Pair<Int, String> = klien.startSession().use { s ->
        val c = s.exec(perintah)
        val keluaran = c.inputStream.readBytes().decodeToString()
        val galat = c.errorStream.readBytes().decodeToString()
        c.join(detik, TimeUnit.SECONDS)
        (c.exitStatus ?: -1) to (keluaran.ifEmpty { galat })
    }

    /** Buka PTY dan jalankan [perintah]. [saatData] dan [saatAkhir] dipanggil dari thread pembaca. */
    fun mulaiTerminal(perintah: String, kolom: Int, baris: Int, saatData: (ByteArray, Int) -> Unit, saatAkhir: (Akhir) -> Unit) {
        val s = klien.startSession()
        s.allocatePTY("xterm-256color", kolom, baris, 0, 0, emptyMap<PTYMode, Int>())
        val c = s.exec(perintah)
        sesi = s
        kanal = c
        thread(name = "reel-ssh-baca", isDaemon = true) {
            val penampung = ByteArray(8192)
            try {
                while (true) {
                    val n = c.inputStream.read(penampung)
                    if (n < 0) break
                    saatData(penampung, n)
                }
                c.join(2, TimeUnit.SECONDS)
            } catch (_: Exception) {
                // Putus: ditangani di bawah.
            }
            // Kode keluar (atau sinyal) hanya ada bila server sempat melaporkannya.
            val selesai = klien.isConnected && (c.exitStatus != null || c.exitSignal != null)
            if (!ditutup) saatAkhir(if (selesai) Akhir.SELESAI else Akhir.PUTUS)
        }
    }

    private fun antre(kerja: () -> Unit) {
        try {
            penulis.execute {
                // Kegagalan tulis berarti sambungan putus; pembaca yang melaporkannya.
                runCatching(kerja)
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    fun kirim(data: ByteArray) = antre {
        kanal?.outputStream?.run {
            write(data)
            flush()
        }
    }

    fun ukuran(kolom: Int, baris: Int, lebar: Int = 0, tinggi: Int = 0) = antre {
        (kanal as? SessionChannel)?.changeWindowDimensions(kolom, baris, lebar, tinggi)
    }

    /** Putuskan dan lepaskan semua thread. Tidak memblokir. */
    fun tutup() {
        if (ditutup) return
        ditutup = true
        penulis.shutdown()
        thread(name = "reel-ssh-tutup", isDaemon = true) {
            runCatching { penulis.awaitTermination(1, TimeUnit.SECONDS) }
            runCatching { klien.disconnect() }
            runCatching { klien.close() }
        }
    }

    companion object {
        /**
         * sshj memerlukan BouncyCastle asli (X25519, Ed25519). Android punya penyedia "BC" terpangkas dengan nama
         * sama, jadi diganti. Ditaruh paling belakang supaya penyedia sistem tetap didahulukan.
         */
        @Synchronized
        fun siapkanPenyedia() {
            if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) !is BouncyCastleProvider) {
                Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
                Security.addProvider(BouncyCastleProvider())
            }
            SecurityUtils.setSecurityProvider(BouncyCastleProvider.PROVIDER_NAME)
        }

        /** Sama dengan keluaran `ssh-keygen -lf`: SHA256:base64 tanpa "=". */
        fun sidik(kunci: PublicKey): String {
            val isi = Buffer.PlainBuffer().putPublicKey(kunci).compactData
            return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(isi))
        }

        /** [sidikLama] null = sidik pertama diterima dan dikembalikan lewat [SambunganSsh.sidik] untuk dicatat. */
        fun buka(host: String, port: Int, pengguna: String, kunci: KeyPair, sidikLama: String?): SambunganSsh {
            siapkanPenyedia()
            val config = DefaultConfig().apply { keepAliveProvider = KeepAliveProvider.KEEP_ALIVE }
            val klien = SSHClient(config)
            var dilihat = ""
            klien.addHostKeyVerifier(object : HostKeyVerifier {
                override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
                    dilihat = sidik(key)
                    return sidikLama == null || sidikLama == dilihat
                }

                override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
            })
            klien.connectTimeout = 5_000
            klien.transport.timeoutMs = 10_000
            klien.connection.timeoutMs = 10_000
            try {
                klien.connect(host, port)
                klien.authPublickey(pengguna, klien.loadKeys(kunci))
                klien.connection.keepAlive.keepAliveInterval = 15
                return SambunganSsh(klien, dilihat)
            } catch (e: Exception) {
                runCatching { klien.disconnect() }
                runCatching { klien.close() }
                if (sidikLama != null && dilihat.isNotEmpty() && dilihat != sidikLama) throw SidikBerubah(sidikLama, dilihat)
                if (e is UserAuthException) throw KunciDitolak()
                throw if (e is IOException) e else IOException(e)
            }
        }
    }
}
