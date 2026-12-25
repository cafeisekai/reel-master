package io.github.cafeisekai.reelmaster.remoter

import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.BelumAdaKunci
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.badanJson
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject

// Mesin kirim file per potongan. Tanpa Android: berkas dibaca lewat SumberBerkas.

/** Berkas di HP. [diubah] 0 = waktu ubah tidak diketahui. */
data class BerkasKirim(val uri: String, val nama: String, val ukuran: Long, val diubah: Long = 0)

/** Keadaan satu kiriman, disimpan di HP supaya bisa dilanjutkan setelah proses mati. */
data class Kiriman(
    val kode: String,
    val berkas: List<BerkasKirim>,
    val batch: String? = null,
    val preset: String? = null,
    val hardsub: Boolean? = null,
    /** Nomor kiriman di server; null = belum didaftarkan. */
    val id: String? = null,
    val potongan: Long = 0,
    /** Per berkas: nomor potongan pertama dan jumlahnya. */
    val peta: List<Pair<Int, Int>> = emptyList(),
    /** Terisi = berhenti dan menunggu pemakai. */
    val galat: String? = null,
    /** Tidak bisa diulang (berkas berubah atau hilang). */
    val tamat: Boolean = false,
) {
    val total: Long get() = berkas.sumOf { it.ukuran }

    fun keJson(): JSONObject = JSONObject()
        .put("kode", kode).put("batch", batch ?: JSONObject.NULL).put("preset", preset ?: JSONObject.NULL)
        .put("hardsub", hardsub ?: JSONObject.NULL).put("id", id ?: JSONObject.NULL).put("potongan", potongan)
        .put("galat", galat ?: JSONObject.NULL).put("tamat", tamat)
        .put("peta", JSONArray(peta.map { JSONArray(listOf(it.first, it.second)) }))
        .put("berkas", JSONArray(berkas.map { JSONObject().put("uri", it.uri).put("nama", it.nama).put("ukuran", it.ukuran).put("diubah", it.diubah) }))

    companion object {
        fun dari(j: JSONObject) = Kiriman(
            kode = j.getString("kode"),
            berkas = j.getJSONArray("berkas").objek().map { BerkasKirim(it.getString("uri"), it.getString("nama"), it.getLong("ukuran"), it.optLong("diubah")) },
            batch = j.teksAtauNull("batch"),
            preset = j.teksAtauNull("preset"),
            hardsub = if (j.isNull("hardsub")) null else j.optBoolean("hardsub"),
            id = j.teksAtauNull("id"),
            potongan = j.optLong("potongan"),
            peta = j.optJSONArray("peta")?.let { a -> (0 until a.length()).map { a.getJSONArray(it).getInt(0) to a.getJSONArray(it).getInt(1) } }.orEmpty(),
            galat = j.teksAtauNull("galat"),
            tamat = j.optBoolean("tamat"),
        )
    }
}

interface SumberBerkas {
    /** Null bila berkas masih sama seperti saat dipilih; selain itu penjelasan untuk pemakai. */
    fun periksa(b: BerkasKirim): String?

    /** Aliran mulai dari [posisi]. */
    fun buka(b: BerkasKirim, posisi: Long): InputStream
}

/** Kiriman berhenti dengan [message]. [tamat] = tidak bisa dilanjutkan sama sekali. */
class GalatKirim(pesan: String, val tamat: Boolean = false) : Exception(pesan)

/** Kiriman dihapus pemakai selagi berjalan. */
class KirimanDibatalkan : Exception()

private class BerkasBerubah(pesan: String) : IOException(pesan)

private val BINER = "application/octet-stream".toMediaType()

/** Satu potongan dialirkan langsung dari berkas, dengan satu penyangga kecil. */
private class BadanPotongan(
    private val sumber: SumberBerkas, private val berkas: BerkasKirim,
    private val posisi: Long, private val panjang: Long, private val tertulis: (Long) -> Unit,
) : RequestBody() {
    override fun contentType() = BINER
    override fun contentLength() = panjang

    override fun writeTo(sink: BufferedSink) {
        val masuk = try {
            sumber.buka(berkas, posisi)
        } catch (e: Exception) { // termasuk izin dicabut; jangan sampai lolos ke thread OkHttp
            throw BerkasBerubah("${berkas.nama} tidak bisa dibuka")
        }
        masuk.use {
            val penyangga = ByteArray(64 * 1024)
            var sisa = panjang
            while (sisa > 0) {
                val n = try {
                    it.read(penyangga, 0, minOf(sisa, penyangga.size.toLong()).toInt())
                } catch (e: Exception) {
                    throw BerkasBerubah("${berkas.nama} tidak bisa dibaca")
                }
                if (n < 0) throw BerkasBerubah("${berkas.nama} lebih pendek dari saat dipilih")
                sink.write(penyangga, 0, n)
                sisa -= n
                tertulis(panjang - sisa)
            }
        }
    }
}

class Pengirim(
    private val sumber: SumberBerkas,
    /** Simpan keadaan; false bila kiriman sudah dihapus pemakai. */
    private val simpan: (Kiriman) -> Boolean,
    private val kemajuan: (terkirim: Long, total: Long) -> Unit = { _, _ -> },
    /** Dilempar dari sini bila tidak boleh mengirim sekarang (menunggu Wi-Fi). */
    private val bolehKirim: () -> Unit = {},
    private val jeda: List<Long> = listOf(2_000, 4_000, 8_000, 15_000, 30_000, 60_000),
) {
    /**
     * Mengirim sampai jadi job; mengembalikan nomor job. [GalatKirim] = butuh pemakai, IOException =
     * jaringan belum pulih (coba lagi nanti).
     */
    suspend fun kirim(awal: Kiriman): Int = try {
        jalankan(awal)
    } catch (e: GalatKirim) {
        throw e
    } catch (e: BelumAdaKunci) {
        throw GalatKirim(e.pesanPemakai())
    } catch (e: GalatServer) {
        if (e.kode >= 500 && e.kode != 507) throw e
        throw GalatKirim(pesanServer(e))
    }

    private fun pesanServer(e: GalatServer): String = when {
        e.mesinLama -> "Mesin VPS perlu diperbarui sebelum bisa menerima file dari HP."
        e.kode == 507 && e.data.has("butuh") ->
            "Ruang VPS kurang. Butuh ${teksUkuran(e.data.optLong("butuh"))}, tersedia ${teksUkuran(e.data.optLong("tersedia"))}. Bersihkan di tab VPS, lalu coba lagi."
        else -> e.pesanPemakai()
    }

    private suspend fun jalankan(awal: Kiriman): Int {
        var k = awal
        var didaftarUlang = false
        var putaran = 0
        while (true) {
            periksaSemua(k)
            bolehKirim()
            var ada = emptySet<Int>()
            var id = k.id
            if (id != null) {
                try {
                    val s = coba { Reel.jaringan.vps("/api/unggah/$id") }
                    ada = s.getJSONArray("ada").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }
                } catch (e: GalatServer) {
                    if (e.kode != 404 || e.mesinLama) throw e
                    // Sudah jadi job (folder kirimannya hilang), atau kedaluwarsa setelah 24 jam.
                    try {
                        return selesai(k)
                    } catch (x: GalatServer) {
                        if (x.kode != 404) throw x
                    }
                    if (didaftarUlang) throw GalatKirim("Server membuang kiriman ini. Kirim lagi nanti.")
                    didaftarUlang = true
                    k = k.copy(id = null)
                    id = null
                }
            }
            if (id == null) {
                k = daftarkan(k)
                id = k.id!!
            }

            try {
                unggahPotongan(k, ada)
                return selesai(k)
            } catch (e: GalatServer) {
                val kurang = e.kode == 409 && e.data.has("kurang")
                val hilang = e.kode == 404 && !e.mesinLama
                if ((!kurang && !hilang) || ++putaran > 2) throw e
            }
        }
    }

    private suspend fun daftarkan(k: Kiriman): Kiriman {
        val badan = JSONObject().put("berkas", JSONArray(k.berkas.map { JSONObject().put("nama", it.nama).put("ukuran", it.ukuran) }))
        val r = coba { Reel.jaringan.vps("/api/unggah", badan) }
        val peta = r.getJSONArray("berkas").objek().map { it.getInt("awal") to it.getInt("jumlah") }
        val baru = k.copy(id = r.getString("id"), potongan = r.getLong("potongan"), peta = peta)
        if (!simpan(baru)) {
            batalkanDiServer(baru.id!!)
            throw KirimanDibatalkan()
        }
        return baru
    }

    private suspend fun unggahPotongan(k: Kiriman, ada: Set<Int>) {
        fun panjang(i: Int, ke: Int) = minOf(k.potongan, k.berkas[i].ukuran - ke * k.potongan)
        var terkirim = 0L
        for ((i, p) in k.peta.withIndex()) for (ke in 0 until p.second) if (p.first + ke in ada) terkirim += panjang(i, ke)
        kemajuan(terkirim, k.total)
        for ((i, p) in k.peta.withIndex()) {
            val berkas = k.berkas[i]
            for (ke in 0 until p.second) {
                val n = p.first + ke
                if (n in ada) continue
                val besar = panjang(i, ke)
                coba {
                    bolehKirim()
                    sumber.periksa(berkas)?.let { throw GalatKirim(it, tamat = true) }
                    val badan = BadanPotongan(sumber, berkas, ke * k.potongan, besar) { kemajuan(terkirim + it, k.total) }
                    try {
                        Reel.jaringan.vpsMentah("PUT", "/api/unggah/${k.id}/$n", badan)
                    } catch (e: IOException) {
                        sumber.periksa(berkas)?.let { throw GalatKirim(it, tamat = true) }
                        if (e is BerkasBerubah) throw GalatKirim(e.message!!, tamat = true)
                        kemajuan(terkirim, k.total)
                        throw e
                    }
                }
                terkirim += besar
                kemajuan(terkirim, k.total)
            }
        }
    }

    private suspend fun selesai(k: Kiriman): Int {
        val badan = JSONObject().put("batch", k.batch ?: JSONObject.NULL).put("preset", k.preset ?: JSONObject.NULL)
            .put("hardsub", k.hardsub ?: JSONObject.NULL)
        return coba { Reel.jaringan.vpsMentah("POST", "/api/unggah/${k.id}/selesai", badan.badanJson()) }.getInt("id")
    }

    private fun periksaSemua(k: Kiriman) {
        for (b in k.berkas) sumber.periksa(b)?.let { throw GalatKirim(it, tamat = true) }
    }

    /** Ulangi bertahap saat jaringan putus atau server sedang bermasalah. */
    private suspend fun <T> coba(kerja: suspend () -> T): T {
        var ke = 0
        while (true) {
            try {
                return kerja()
            } catch (e: IOException) {
                val sementara = when (e) {
                    is BelumAdaKunci -> false
                    is GalatServer -> e.kode >= 500 && e.kode != 507
                    else -> true
                }
                if (!sementara || ke >= jeda.size) throw e
                delay(jeda[ke++])
            }
        }
    }

    companion object {
        /** Buang kiriman di server. Gagal pun tidak apa: server menghapusnya sendiri setelah 24 jam. */
        suspend fun batalkanDiServer(id: String) {
            try {
                Reel.jaringan.vps("/api/unggah/$id/batal", JSONObject())
            } catch (_: IOException) {
            }
        }
    }
}
