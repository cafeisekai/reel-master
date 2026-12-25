package io.github.cafeisekai.reelmaster.termux

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import io.github.cafeisekai.reelmaster.MintaTerminal
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.Setelan
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

const val PAKET_TERMUX = "com.termux"
const val IZIN_PERINTAH = "com.termux.permission.RUN_COMMAND"

enum class Jenis { BELUM, MENYAMBUNG, TERSAMBUNG, PUTUS, SELESAI, GAGAL, KUNCI, SIDIK }

data class Keadaan(val jenis: Jenis, val pesan: String = "")

/** Satu tab terminal. [id] = nama sesi tmux, [nama] = label yang bisa diganti. */
class SesiTab internal constructor(id: String, nama: String, internal var baru: Boolean, klien: TerminalSessionClient) {
    var id by mutableStateOf(id)
        internal set
    var nama by mutableStateOf(nama)
    var keadaan by mutableStateOf(Keadaan(Jenis.BELUM))
        internal set

    @Volatile internal var sambungan: SambunganSsh? = null
    internal var job: Job? = null

    /** Teks yang menunggu diketikkan. */
    internal val antrean = mutableListOf<String>()

    /** Program di server sudah menampilkan sesuatu, jadi aman diketiki. */
    internal var siapKetik = false

    val terminal = TerminalSession(object : TerminalSession.Saluran {
        override fun kirim(data: ByteArray) {
            sambungan?.kirim(data)
        }

        override fun ukuran(kolom: Int, baris: Int, lebarPx: Int, tinggiPx: Int) {
            sambungan?.ukuran(kolom, baris, lebarPx, tinggiPx)
        }
    }, 4000, klien).apply { updateSize(80, 24, 8, 16) }
}

/**
 * Pemegang tunggal sesi terminal: hidup selama aplikasi, jadi pindah tab tidak memutus sambungan.
 * Semua fungsi dipanggil dari thread utama.
 */
class PengelolaSesi private constructor(private val setelan: Setelan) {
    var host = "127.0.0.1"
    var port = 8023

    /** Termux mengabaikan nama pengguna. */
    var pengguna = "reel"

    var nyalakanServer: () -> Unit = ::kirimRunCommand
    var tundaKetikMs = 500L
    var batasSambungMs = 8_000L

    val siap = setelan.saklar("termux_siap", false)
    val sidik = setelan.teks("termux_sidik", "")
    val ukuranHuruf = setelan.angka("termux_huruf", 13)
    private val simpananPerintah = setelan.teks("termux_perintah", "")
    private val simpananTombol = setelan.teks("termux_tombol", "")
    private val simpananTab = setelan.teks("termux_tab", "")

    var perintahCepat by mutableStateOf(bacaPerintah(simpananPerintah.nilai))
        private set
    var tombol by mutableStateOf(bacaTombol(simpananTombol.nilai))
        private set

    /** Dipasang tampilan yang sedang terlihat. */
    var saatLayarBerubah: (TerminalSession) -> Unit = {}

    private val klien = KlienTerminal { saatLayarBerubah(it) }

    val tab = mutableStateListOf<SesiTab>()
    var aktif by mutableStateOf<SesiTab?>(null)
        private set

    var sedangUji by mutableStateOf(false)
        private set
    var galatUji by mutableStateOf<String?>(null)
        private set
    var ujiSidikBerubah by mutableStateOf(false)
        private set

    init {
        runCatching {
            val a = JSONArray(simpananTab.nilai)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.getString("id")
                if (namaSesiSah(id)) tab += SesiTab(id, o.getString("nama"), false, klien)
            }
        }
        if (tab.isEmpty()) tab += SesiTab(SESI_UTAMA, SESI_UTAMA, false, klien)
        aktif = tab.first()
    }

    fun aturPerintah(daftar: List<PerintahCepat>) {
        perintahCepat = daftar
        simpananPerintah.atur(tulisPerintah(daftar))
    }

    fun aturTombol(urutan: List<TombolTambahan>) {
        tombol = urutan
        simpananTombol.atur(urutan.joinToString(",") { it.name })
    }

    private fun simpanTab() =
        simpananTab.atur(JSONArray(tab.map { JSONObject().put("id", it.id).put("nama", it.nama) }).toString())

    fun tambah(nama: String? = null): SesiTab {
        val id = namaSesiBaru(tab.map { it.id })
        val t = SesiTab(id, nama?.takeIf { it.isNotBlank() } ?: id, id != SESI_UTAMA, klien)
        tab += t
        aktif = t
        simpanTab()
        return t
    }

    fun pilih(t: SesiTab) {
        aktif = t
        sambungBilaPerlu(t)
    }

    fun gantiNama(t: SesiTab, nama: String) {
        t.nama = nama
        simpanTab()
    }

    /** Tutup tab dan hentikan sesi tmux-nya bila masih tersambung. */
    fun tutup(t: SesiTab) {
        val urutan = tab.indexOf(t)
        if (urutan < 0) return
        tab.removeAt(urutan)
        if (aktif === t) aktif = tab.getOrNull(minOf(urutan, tab.lastIndex))
        simpanTab()
        t.job?.cancel()
        val s = t.sambungan
        t.sambungan = null
        t.terminal.tutup()
        if (s != null) Reel.lingkup.launch(Dispatchers.IO) {
            runCatching { s.jalankan("tmux kill-session -t " + kutip("=" + t.id)) }
            s.tutup()
        }
    }

    /** Sambungkan yang belum pernah atau terputus; sidik berubah dan kunci ditolak menunggu pemakai. */
    fun sambungBilaPerlu(t: SesiTab? = aktif) {
        if (t != null && (t.keadaan.jenis == Jenis.BELUM || t.keadaan.jenis == Jenis.PUTUS)) sambung(t)
    }

    fun sambung(t: SesiTab) {
        if (t.job?.isActive == true) return
        t.sambungan?.tutup()
        t.sambungan = null
        val pernah = t.keadaan.jenis != Jenis.BELUM
        t.siapKetik = false
        t.keadaan = Keadaan(Jenis.MENYAMBUNG)
        t.job = Reel.lingkup.launch(Dispatchers.Main) {
            try {
                val s = hubungkan()
                t.sambungan = s
                if (pernah) t.terminal.reset()
                withContext(Dispatchers.IO) {
                    if (t.baru) pilihNama(s, t)
                }
                t.baru = false
                simpanTab()
                val emulator = t.terminal.emulator
                val kolom = emulator.mColumns
                val baris = emulator.mRows
                var adaData = false
                withContext(Dispatchers.IO) {
                    // -u: paksa UTF-8, locale sshd di Termux bisa kosong.
                    s.mulaiTerminal("tmux -u new-session -A -s ${t.id}", kolom, baris, saatData = { data, n ->
                        t.terminal.terima(data, 0, n)
                        if (!adaData) {
                            adaData = true
                            Reel.lingkup.launch(Dispatchers.Main) {
                                delay(tundaKetikMs)
                                if (t.sambungan === s) {
                                    t.siapKetik = true
                                    kuras(t)
                                }
                            }
                        }
                    }, saatAkhir = { akhir ->
                        Reel.lingkup.launch(Dispatchers.Main) { berakhir(t, s, akhir) }
                    })
                }
                if (t.sambungan === s) {
                    // Ukuran bisa berubah selagi kanal dibuka.
                    s.ukuran(emulator.mColumns, emulator.mRows)
                    t.keadaan = Keadaan(Jenis.TERSAMBUNG)
                    kuras(t)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                t.sambungan?.tutup()
                t.sambungan = null
                t.keadaan = keadaanGagal(e)
            }
        }
    }

    private fun berakhir(t: SesiTab, s: SambunganSsh, akhir: Akhir) {
        if (t.sambungan !== s) return
        s.tutup()
        t.sambungan = null
        t.siapKetik = false
        t.keadaan = if (akhir == Akhir.SELESAI) Keadaan(Jenis.SELESAI, "Sesi ini sudah keluar. Buka lagi untuk memulai shell baru.")
        else Keadaan(Jenis.PUTUS, "Sambungan ke Termux terputus. Programmu tetap berjalan di dalam tmux.")
    }

    /** Sesi tmux lama bisa masih hidup di server; tab baru tidak boleh menempel ke sana. */
    private fun pilihNama(s: SambunganSsh, t: SesiTab) {
        val (kode, keluaran) = s.jalankan("tmux ls -F '#{session_name}' 2>/dev/null")
        val diServer = if (kode == 0) keluaran.lines() else emptyList()
        if (t.id !in diServer) return
        val lama = t.id
        val baru = namaSesiBaru(diServer + tab.map { it.id } + SESI_UTAMA)
        t.id = baru
        if (t.nama == lama) t.nama = baru
    }

    /** Nyalakan server di Termux, lalu coba sambung berulang sebentar. */
    private suspend fun hubungkan(): SambunganSsh {
        nyalakanServer()
        var hasil: SambunganSsh? = null
        var diserahkan = false
        try {
            withContext(Dispatchers.IO) {
                val kunci = KunciSsh.ambil(Reel.brankas)
                val batas = System.nanoTime() + batasSambungMs * 1_000_000
                while (hasil == null) {
                    ensureActive()
                    try {
                        hasil = SambunganSsh.buka(host, port, pengguna, kunci, sidik.nilai.ifEmpty { null })
                    } catch (e: SidikBerubah) {
                        throw e
                    } catch (e: KunciDitolak) {
                        throw e
                    } catch (e: IOException) {
                        if (System.nanoTime() > batas) throw e
                        delay(400)
                    }
                }
            }
            val s = hasil!!
            if (sidik.nilai.isEmpty()) sidik.atur(s.sidik)
            diserahkan = true
            return s
        } finally {
            if (!diserahkan) hasil?.tutup()
        }
    }

    private fun keadaanGagal(e: Exception) = when (e) {
        is SidikBerubah -> Keadaan(
            Jenis.SIDIK,
            "Sambungan ditolak karena sidik server berubah. Ini wajar hanya bila Termux dipasang ulang atau folder .reelmaster dihapus.\n\nLama: ${e.lama}\nBaru: ${e.baru}",
        )
        is KunciDitolak -> Keadaan(Jenis.KUNCI, "Termux menolak kunci aplikasi. Tempel ulang perintah penyambungan di Termux.")
        else -> Keadaan(Jenis.GAGAL, "Server di Termux belum bisa dihubungi. Buka Termux sebentar, lalu coba lagi.")
    }

    fun lupakanSidik() {
        sidik.atur("")
        tab.filter { it.keadaan.jenis == Jenis.SIDIK }.forEach { it.keadaan = Keadaan(Jenis.PUTUS) }
        galatUji = null
        ujiSidikBerubah = false
        sambungBilaPerlu()
    }

    /** Langkah ketiga panduan. Berhasil = [siap]. */
    fun ujiSambungan() {
        if (sedangUji) return
        sedangUji = true
        galatUji = null
        ujiSidikBerubah = false
        Reel.lingkup.launch(Dispatchers.Main) {
            try {
                val s = hubungkan()
                val ada = try {
                    withContext(Dispatchers.IO) { s.jalankan("command -v tmux").first == 0 }
                } finally {
                    s.tutup()
                }
                if (ada) {
                    siap.atur(true)
                    tab.forEach { if (it.keadaan.jenis != Jenis.TERSAMBUNG) it.keadaan = Keadaan(Jenis.BELUM) }
                    sambungBilaPerlu()
                } else {
                    galatUji = "Tersambung, tetapi tmux belum terpasang. Tempel ulang perintahnya di Termux."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                galatUji = keadaanGagal(e).pesan
                ujiSidikBerubah = e is SidikBerubah
            } finally {
                sedangUji = false
            }
        }
    }

    /** Satu perintah di Termux lewat sambungan sendiri, untuk hal yang tidak bisa dilakukan izin folder. */
    suspend fun jalankanSekali(perintah: String): Pair<Int, String> = withContext(Dispatchers.Main) {
        val s = hubungkan()
        try {
            withContext(Dispatchers.IO) { s.jalankan(perintah, detik = 120) }
        } finally {
            s.tutup()
        }
    }

    /** Permintaan dari bagian lain (Kemudi): perintah diketikkan begitu sesi siap. */
    fun tangani(m: MintaTerminal) {
        val t = (if (m.sesiBaru) null else aktif) ?: tambah(m.nama)
        m.perintah?.let { t.antrean += tanpaKendali(it) + if (m.jalankan) "\r" else "" }
        aktif = t
        // Permintaan baru mencoba lagi; sidik berubah dan kunci ditolak tetap menunggu pemakai.
        if (siap.nilai && t.keadaan.jenis !in listOf(Jenis.TERSAMBUNG, Jenis.SIDIK, Jenis.KUNCI)) sambung(t)
        kuras(t)
    }

    /** Ketikkan perintah cepat ke tab aktif, tanpa Enter. */
    fun ketik(perintah: String) = tangani(MintaTerminal(perintah))

    private fun kuras(t: SesiTab) {
        if (!t.siapKetik || t.keadaan.jenis != Jenis.TERSAMBUNG) return
        val antre = t.antrean.toList()
        t.antrean.clear()
        antre.forEach { t.terminal.write(it) }
    }

    /** Tempel dari papan klip: lewat emulator supaya bracketed paste berlaku. */
    fun tempel(t: SesiTab) {
        val klip = Reel.app.getSystemService(ClipboardManager::class.java).primaryClip ?: return
        val teks = klip.getItemAt(0)?.coerceToText(Reel.app)?.toString() ?: return
        t.terminal.emulator.paste(teks)
    }

    /** Putuskan semuanya (dipakai uji). */
    fun lepas() {
        tab.forEach {
            it.job?.cancel()
            it.sambungan?.tutup()
            it.sambungan = null
            it.terminal.tutup()
        }
    }

    private inner class KlienTerminal(val berubah: (TerminalSession) -> Unit) : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) = berubah(changedSession)
        override fun onTitleChanged(changedSession: TerminalSession) = Unit
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            Reel.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Terminal", text ?: return))
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) {
            tab.firstOrNull { it.terminal === session }?.let(::tempel)
        }

        override fun onBell(session: TerminalSession) = Unit
        override fun onColorsChanged(session: TerminalSession) = berubah(session)
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        override fun getTerminalCursorStyle(): Int? = null

        // Isi terminal bisa memuat rahasia, jadi tidak ada yang dicatat ke log.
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

    companion object {
        private var simpanan: PengelolaSesi? = null

        /** Satu per proses (satu per [Reel.setelan], supaya tiap uji mulai bersih). */
        val satu: PengelolaSesi
            get() = simpanan?.takeIf { it.setelan === Reel.setelan }
                ?: PengelolaSesi(Reel.setelan).also {
                    simpanan?.lepas()
                    simpanan = it
                }
    }
}

fun termuxTerpasang(konteks: Context): Boolean = try {
    konteks.packageManager.getPackageInfo(PAKET_TERMUX, 0)
    true
} catch (_: PackageManager.NameNotFoundException) {
    false
}

fun bolehMenjalankan(konteks: Context) = konteks.checkSelfPermission(IZIN_PERINTAH) == PackageManager.PERMISSION_GRANTED

/** Minta Termux menjalankan skrip yang menyalakan server SSH khusus. Gagal = diam; sambungan yang melaporkan. */
private fun kirimRunCommand() {
    val konteks = Reel.app
    if (!bolehMenjalankan(konteks)) return
    val niat = Intent("com.termux.RUN_COMMAND")
        .setComponent(ComponentName(PAKET_TERMUX, "com.termux.app.RunCommandService"))
        .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/home/.reelmaster/nyalakan")
        .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) konteks.startForegroundService(niat) else konteks.startService(niat)
    }
}
