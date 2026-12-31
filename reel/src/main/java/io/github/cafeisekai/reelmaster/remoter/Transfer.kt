package io.github.cafeisekai.reelmaster.remoter

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.browser.AKUN
import io.github.cafeisekai.reelmaster.browser.KeadaanBrowser
import io.github.cafeisekai.reelmaster.browser.SambunganAkun
import io.github.cafeisekai.reelmaster.browser.Tangkapan
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// Cloud Transfer: link diunduh VPS lalu dikirim ke akun rclone, tanpa formulir dan encode. Arsip hanya dibuka bila diminta.

enum class KelompokTransfer(val judul: String) { JALAN("Berjalan"), GAGAL("Gagal"), SELESAI("Selesai") }

fun kelompokkanTransfer(isi: List<Job>): Map<KelompokTransfer, List<Job>> = isi.groupBy {
    when {
        it.stage == "selesai" -> KelompokTransfer.SELESAI
        it.status == "gagal" -> KelompokTransfer.GAGAL
        else -> KelompokTransfer.JALAN
    }
}.mapValues { (k, v) -> if (k == KelompokTransfer.JALAN) v.sortedWith(compareBy({ it.status != "jalan" }, { it.status == "jeda" }, { it.id })) else v }

/** "Film.mkv dan 2 lainnya". */
fun namaTransfer(job: Job): String = namaJob(job) + if (job.src.size > 1) " dan ${job.src.size - 1} lainnya" else ""

/** "gdrive:Film/2026" menjadi "gdrive / Film / 2026". */
fun teksTujuan(tujuan: String): String = (listOf(tujuan.substringBefore(':')) + tujuan.substringAfter(':', "").split('/')).filter { it.isNotEmpty() }.joinToString(" / ")

/** Isi formulir Cloud Transfer. Bertahan saat pindah layar. */
internal class KeadaanTransfer {
    /** Link, dan penelusur untuk mengambil file dari cloud lain. */
    val sumber = KeadaanTambah()
    /** Penelusur folder tujuan. */
    val telusur = KeadaanTambah()
    var tujuan by mutableStateOf(sp().getString("tujuan", null))
    var dariBrowser by mutableStateOf<List<Tangkapan>>(emptyList())
        private set
    private var sertakanKuki = false
    var ekstrak by mutableStateOf(false)
    var sandi by mutableStateOf("")
    var sibuk by mutableStateOf(false)
    var galat by mutableStateOf<String?>(null)

    private fun sp() = Reel.app.getSharedPreferences("reel_transfer", Context.MODE_PRIVATE)

    fun pilihTujuan(t: String) {
        tujuan = t
        galat = null
        sp().edit { putString("tujuan", t) }
    }

    /** Link dari browser, lengkap dengan cookie-nya. Isian lama yang belum dikirim tidak dicampur. */
    fun terima(isi: List<Tangkapan>, kuki: Boolean) {
        sumber.bersihkan()
        sumber.tambahkan(isi.map { it.link })
        dariBrowser = isi
        sertakanKuki = kuki
        galat = null
    }

    /** Badan POST /api/transfer. Cookie hanya untuk link yang masih ada di isian. */
    fun badan(link: List<String>, tujuan: String): JSONObject {
        val akses = JSONObject()
        dariBrowser.filter { it.link in link }.forEach { t -> t.akses(sertakanKuki)?.let { akses.put(t.link, it) } }
        return JSONObject().put("links", JSONArray(link)).put("tujuan", tujuan).apply {
            if (akses.length() > 0) put("akses", akses)
            if (ekstrak) put("ekstrak", true)
            if (ekstrak && sandi.isNotEmpty()) put("sandi", sandi)
        }
    }

    fun tutup() {
        KeadaanRemoter.tampil = if (dariBrowser.isEmpty()) Tampil.Transfer else Tampil.Browser
        if (dariBrowser.isNotEmpty()) sumber.bersihkan()
        dariBrowser = emptyList()
    }

    fun kirim() {
        val link = uraikanLink(sumber.teks)
        val ke = tujuan
        if (link.isEmpty() || ke == null || sibuk) return
        sibuk = true
        galat = null
        val asal = dariBrowser
        val badan = badan(link, ke)
        Reel.lingkup.launch {
            // Cookie akunnya harus sudah di VPS sebelum mulai mengunduh.
            for (t in asal) AKUN.firstOrNull { it.nama == t.layanan }?.let { a -> try { withContext(Dispatchers.Main) { SambunganAkun.sambungkan(a, t.link) } } catch (_: IOException) { } }
            val hasil = try {
                Result.success(Reel.jaringan.vps("/api/transfer", badan).getInt("id"))
            } catch (e: IOException) {
                Result.failure(e)
            }
            withContext(Dispatchers.Main) {
                sibuk = false
                hasil.onFailure { e -> galat = if (e is GalatServer && e.mesinLama) MESIN_LAMA else (e as IOException).pesanPemakai() }
                hasil.onSuccess { id ->
                    val teks = "Transfer #$id masuk antrean"
                    KeadaanBrowser.terkumpul.removeAll { t -> asal.any { it.link == t.link } }
                    sumber.bersihkan()
                    ekstrak = false // pilihan untuk satu transfer, supaya yang berikutnya tidak terekstrak tanpa sengaja
                    sandi = ""
                    if (KeadaanRemoter.tampil == Tampil.TambahTransfer) tutup() else dariBrowser = emptyList()
                    if (asal.isEmpty()) KeadaanRemoter.beriTahu(teks) else KeadaanBrowser.beriTahu(teks)
                }
            }
        }
    }

    companion object {
        const val MESIN_LAMA = "Mesin VPS perlu diperbarui dulu untuk Cloud Transfer. Jalankan reelctl update di VPS."
    }
}
