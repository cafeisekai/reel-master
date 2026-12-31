package io.github.cafeisekai.reelmaster.remoter

import android.os.Handler
import android.os.Looper
import io.github.cafeisekai.reelmaster.Reel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job as Tugas
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

enum class Sambungan { MENYAMBUNG, TERSAMBUNG, TERPUTUS, KUNCI_SALAH, TANPA_KUNCI }

/** [jobs] null = belum pernah menerima daftar. [laju] byte/detik unduhan beserta waktu hitungnya. */
data class Antrean(
    val jobs: List<Job>? = null,
    val sambungan: Sambungan = Sambungan.MENYAMBUNG,
    val laju: Map<Int, Long> = emptyMap(),
    val waktu: Long = 0,
    /** Cloud Transfer; null = belum diketahui atau mesin lama. */
    val transfer: List<Job>? = null,
)

/**
 * Pemegang tunggal antrean job lewat WebSocket. Kerangka memanggil [mulai] saat aplikasi di depan dan
 * [berhenti] saat ditinggalkan; keduanya boleh dipanggil berulang.
 */
object PemantauJob {
    private val isi = MutableStateFlow(Antrean())
    val antrean: StateFlow<Antrean> = isi

    /** Jeda sambung ulang menurut urutan percobaan. */
    internal var jedaUlang: (Int) -> Long = { minOf(30_000L, 1000L shl minOf(it, 5)) }

    private var tugas: List<Tugas> = emptyList()
    private var ulang: Tugas? = null
    private var soket: WebSocket? = null
    private var generasi = 0
    private var percobaan = 0
    private var kunciTerakhir: String? = null
    private val laju = PenghitungLaju()

    @Synchronized
    fun mulai() {
        if (tugas.isNotEmpty()) return
        generasi++
        val rahasia = Reel.lingkup.launch {
            combine(Reel.brankas.perubahan, Reel.setelan.alamatVps.aliran) { _, _ -> }.collect { sambungUlang() }
        }
        val wifi = Reel.lingkup.launch {
            Reel.setelan.hanyaWifi.aliran.drop(1).collect { AntreanKirim.jadwalkan(ganti = true) }
        }
        tugas = listOf(rahasia, wifi)
        if (AntreanKirim.berjalan.value == null) AntreanKirim.jadwalkan()
    }

    @Synchronized
    fun berhenti() {
        if (tugas.isEmpty()) return
        tugas.forEach { it.cancel() }
        tugas = emptyList()
        tutup()
        if (isi.value.sambungan == Sambungan.TERSAMBUNG) isi.value = isi.value.copy(sambungan = Sambungan.MENYAMBUNG)
    }

    /** Untuk uji: lupakan semuanya. */
    @Synchronized
    internal fun kosongkan() {
        berhenti()
        kunciTerakhir = null
        laju.hitung(emptyList(), 0)
        isi.value = Antrean()
    }

    private fun tutup() {
        generasi++
        ulang?.cancel()
        ulang = null
        soket?.cancel()
        soket = null
    }

    /** Kunci atau alamat berubah: mulai sambungan baru. */
    @Synchronized
    private fun sambungUlang() {
        if (tugas.isEmpty()) return
        ulang?.cancel()
        soket?.cancel()
        soket = null
        generasi++
        percobaan = 0
        val kunci = Reel.jaringan.kunci()
        if (kunci == null) {
            kunciTerakhir = null
            isi.value = Antrean(sambungan = Sambungan.TANPA_KUNCI)
            segarkanPenanda(emptyList())
            return
        }
        // Daftar dari kunci lain tidak boleh tetap terpampang.
        if (kunciTerakhir != null && kunciTerakhir != kunci) isi.value = Antrean()
        kunciTerakhir = kunci
        isi.value = isi.value.copy(sambungan = Sambungan.MENYAMBUNG)
        buka(generasi)
    }

    @Synchronized
    private fun buka(g: Int) {
        if (g != generasi) return
        val kunci = Reel.jaringan.kunci() ?: return
        val klien = Reel.jaringan.klien.newBuilder().pingInterval(20, TimeUnit.SECONDS).build()
        val permintaan = Request.Builder().url("${Reel.jaringan.vps}/api/ws").build()
        soket = klien.newWebSocket(permintaan, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("key", kunci).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val (jobs, transfer) = try {
                    JSONObject(text).also { require(it.has("jobs")) }.let { bacaJobs(it) to bacaTransfer(it) }
                } catch (_: Exception) {
                    return
                }
                terima(g, jobs, transfer)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                putus(g, code)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = putus(g, 0)
        })
    }

    private fun terima(g: Int, jobs: List<Job>, transfer: List<Job>?) {
        val semua = jobs + transfer.orEmpty()
        synchronized(this) {
            if (g != generasi) return
            percobaan = 0
            val kini = System.currentTimeMillis()
            isi.value = Antrean(jobs, Sambungan.TERSAMBUNG, laju.hitung(semua, kini), kini, transfer)
        }
        segarkanPenanda(jobs)
        SimpananIsian.sisakan(jobs.map { it.id }.toSet())
        Notifikasi.proses(Reel.app, semua)
        PekerjaJob.atur(Reel.app, semua.any(::aktif))
    }

    @Synchronized
    private fun putus(g: Int, kode: Int) {
        if (g != generasi) return
        generasi++
        soket = null
        if (kode == 4401) {
            isi.value = isi.value.copy(sambungan = Sambungan.KUNCI_SALAH)
            return
        }
        isi.value = isi.value.copy(sambungan = Sambungan.TERPUTUS)
        val berikut = generasi
        val jeda = jedaUlang(percobaan++)
        ulang = Reel.lingkup.launch {
            delay(jeda)
            buka(berikut)
        }
    }

    private fun segarkanPenanda(jobs: List<Job>) {
        val menunggu = jobs.any { kelompok(it) == Kelompok.MENUNGGU }
        Handler(Looper.getMainLooper()).post { Reel.kemudi.remoterMenunggu = menunggu }
    }
}
