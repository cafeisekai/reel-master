package io.github.cafeisekai.reelmaster.pembaruan

import io.github.cafeisekai.reelmaster.jaringan.tunggu
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

// Alur pembaruan tanpa Android: periksa latest.json, unduh, cocokkan, pasang, dan kapan APK dihapus.

sealed interface HasilPasang {
    data object Sukses : HasilPasang
    data object Dibatalkan : HasilPasang
    data class Gagal(val pesan: String) : HasilPasang
}

/** Bagian yang menyentuh Android, supaya alurnya bisa diuji dengan tiruan. */
interface Pemasang {
    fun terpasang(): InfoApk
    fun baca(apk: File): InfoApk?
    fun bolehMemasang(): Boolean
    fun mintaIzin()
    fun pasang(apk: File, hasil: (HasilPasang) -> Unit)
    fun pasangSistem(apk: File)
}

/** Satu teks JSON yang bertahan setelah proses mati. */
interface Simpanan {
    var isi: String?
}

enum class Tahap { KOSONG, TAWARAN, MENGUNDUH, SIAP, MEMASANG, GAGAL }

data class Tampilan(
    val tahap: Tahap = Tahap.KOSONG,
    val rilis: Rilis? = null,
    val diunduh: Long = 0,
    val galat: String? = null,
    val gagalPasang: Int = 0,
    val perluIzin: Boolean = false,
    val memeriksa: Boolean = false,
    val pesanCek: String? = null,
    val lembar: Boolean = false,
)

private const val JAM_12 = 12 * 3600_000L
private const val HARI_7 = 7 * 24 * 3600_000L

class AlurPembaruan(
    private val klien: OkHttpClient,
    private val alamatManifes: String,
    private val folder: File,
    private val pemasang: Pemasang,
    private val simpanan: Simpanan,
    private val sekarang: () -> Long = System::currentTimeMillis,
    private val alamatSah: (String) -> Boolean = { it.startsWith("https://") },
) {
    private val keadaan = MutableStateFlow(Tampilan())
    val tampilan: StateFlow<Tampilan> = keadaan.asStateFlow()

    private var terakhirCek = 0L
    private var versiTerakhir = 0L
    private var waktuSiap = 0L
    private var percobaan = 0

    init {
        muat()
    }

    private fun muat() {
        val o = try {
            JSONObject(simpanan.isi ?: return)
        } catch (_: Exception) {
            return
        }
        terakhirCek = o.optLong("cek")
        versiTerakhir = o.optLong("versi")
        waktuSiap = o.optLong("siap")
        val rilis = o.optJSONObject("rilis")?.let { runCatching { Rilis.dari(it) }.getOrNull() } ?: return
        val tahap = when (val t = runCatching { Tahap.valueOf(o.optString("tahap")) }.getOrDefault(Tahap.TAWARAN)) {
            // Proses mati di tengah jalan: unduhan bisa dilanjutkan, pemasangan bisa diulang.
            Tahap.MENGUNDUH, Tahap.KOSONG -> Tahap.TAWARAN
            Tahap.MEMASANG -> Tahap.SIAP
            else -> t
        }
        keadaan.value = Tampilan(
            tahap, rilis, diunduh = bagianDari(rilis).length(), gagalPasang = o.optInt("gagal"),
            galat = o.optString("galat").ifEmpty { null },
        )
    }

    @Synchronized
    private fun ubah(f: (Tampilan) -> Tampilan) {
        keadaan.value = f(keadaan.value)
        val t = keadaan.value
        val o = JSONObject().put("cek", terakhirCek).put("versi", versiTerakhir).put("siap", waktuSiap)
            .put("tahap", t.tahap.name).put("gagal", t.gagalPasang).put("galat", t.galat ?: "")
        t.rilis?.let { o.put("rilis", it.keJson()) }
        simpanan.isi = o.toString()
    }

    /** Kemajuan unduhan tidak perlu disimpan: panjang berkas sudah menyimpannya. */
    @Synchronized
    private fun kemajuan(diunduh: Long) {
        keadaan.value = keadaan.value.copy(diunduh = diunduh)
    }

    private fun apkDari(r: Rilis) = File(folder, "reel-master-${r.kode}.apk")
    private fun bagianDari(r: Rilis) = File(folder, "reel-master-${r.kode}.apk.bagian")
    private fun etagDari(r: Rilis) = File(folder, "reel-master-${r.kode}.apk.etag")

    private fun kosongkanFolder() {
        folder.listFiles()?.forEach { it.delete() }
    }

    /**
     * Dipanggil saat aplikasi dibuka dan setelah diganti versi baru: membuang APK yang sudah tidak perlu.
     * True bila versinya baru saja naik (sekali saja).
     */
    @Synchronized
    fun rapikan(): Boolean {
        val kini = pemasang.terpasang().kode
        var naik = versiTerakhir in 1 until kini
        versiTerakhir = kini
        ubah { t ->
            val r = t.rilis
            when {
                r == null -> t.also { kosongkanFolder() }
                r.kode <= kini -> {
                    naik = true
                    kosongkanFolder()
                    Tampilan()
                }
                t.tahap == Tahap.SIAP || t.tahap == Tahap.GAGAL -> {
                    val lewat = sekarang() - waktuSiap > HARI_7
                    if (lewat || !apkDari(r).isFile) {
                        apkDari(r).delete()
                        Tampilan(Tahap.TAWARAN, r)
                    } else t
                }
                else -> t
            }
        }
        return naik
    }

    fun nanti() = ubah { it.copy(lembar = false, pesanCek = null) }

    /** Dipanggil saat aplikasi dibuka: paling sering sekali per 12 jam. */
    suspend fun cekOtomatis() {
        if (sekarang() - terakhirCek in 0 until JAM_12) {
            // APK yang sudah siap ditawarkan lagi tanpa bertanya ke server.
            ubah { if (it.tahap == Tahap.SIAP || it.tahap == Tahap.GAGAL) it.copy(lembar = true) else it }
            return
        }
        cek(diminta = false)
    }

    suspend fun cekSekarang() = cek(diminta = true)

    private suspend fun cek(diminta: Boolean) {
        synchronized(this) {
            val t = keadaan.value
            if (t.memeriksa) return
            if (t.tahap == Tahap.MENGUNDUH || t.tahap == Tahap.MEMASANG) {
                if (diminta) ubah { it.copy(lembar = true) }
                return
            }
            ubah { it.copy(memeriksa = true, pesanCek = null) }
        }
        try {
            val baru = ambilManifes()
            val kini = pemasang.terpasang().kode
            terakhirCek = sekarang()
            ubah { t ->
                val lama = t.rilis
                when {
                    baru.kode <= kini -> t.copy(pesanCek = if (diminta) "Sudah versi terbaru" else null)
                    t.tahap == Tahap.MENGUNDUH || t.tahap == Tahap.MEMASANG -> t
                    lama != null && lama.kode == baru.kode && lama.sha256 == baru.sha256 -> t.copy(rilis = baru, lembar = true)
                    else -> {
                        // Ada versi yang lebih baru: berkas versi lama tidak dipakai lagi.
                        kosongkanFolder()
                        Tampilan(Tahap.TAWARAN, baru, memeriksa = true, lembar = true)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ubah {
                when {
                    !diminta -> it.copy(lembar = it.lembar || it.tahap == Tahap.SIAP || it.tahap == Tahap.GAGAL)
                    it.rilis != null -> it.copy(lembar = true)
                    else -> it.copy(pesanCek = "Gagal memeriksa. Periksa internet, lalu ketuk lagi.")
                }
            }
        } finally {
            ubah { it.copy(memeriksa = false) }
        }
    }

    private suspend fun ambilManifes(): Rilis = withContext(Dispatchers.IO) {
        val permintaan = Request.Builder().url(alamatManifes).header("Cache-Control", "no-cache").build()
        klien.newCall(permintaan).tunggu().use { res ->
            if (!res.isSuccessful) throw IOException("latest.json dijawab ${res.code}")
            Rilis.dari(JSONObject(res.body.string())).also { require(alamatSah(it.apk)) { "Alamat APK tidak sah" } }
        }
    }

    /** Mengunduh (atau melanjutkan) lalu mencocokkan. Dibatalkan = jeda; bagian yang sudah ada disimpan. */
    suspend fun unduh() {
        val r = synchronized(this) {
            val t = keadaan.value
            val r = t.rilis?.takeIf { t.tahap == Tahap.TAWARAN } ?: return
            ubah { it.copy(tahap = Tahap.MENGUNDUH, galat = null, lembar = true, diunduh = bagianDari(r).length()) }
            r
        }
        try {
            withContext(Dispatchers.IO) {
                folder.mkdirs()
                ambilBerkas(r)
                selesaikan(r)
            }
        } catch (e: CancellationException) {
            ubah { it.copy(tahap = Tahap.TAWARAN) }
            throw e
        } catch (e: Ditolak) {
            bagianDari(r).delete()
            etagDari(r).delete()
            ubah { it.copy(tahap = Tahap.TAWARAN, diunduh = 0, galat = e.message) }
        } catch (_: Exception) {
            val sisa = r.ukuran - bagianDari(r).length()
            val teks = if (folder.usableSpace in 1 until sisa) "Ruang penyimpanan HP kurang. Kosongkan dulu, lalu lanjutkan."
            else "Unduhan terputus. Lanjutkan kapan saja, yang sudah terunduh tidak diulang."
            ubah { it.copy(tahap = Tahap.TAWARAN, galat = teks) }
        }
    }

    /** Berkas yang diunduh tidak boleh dipasang. */
    private class Ditolak(pesan: String) : Exception(pesan)

    private suspend fun ambilBerkas(r: Rilis) {
        val bagian = bagianDari(r)
        val etag = etagDari(r)
        if (bagian.length() > r.ukuran) bagian.delete()
        val ada = bagian.length()
        if (ada == r.ukuran) return
        val b = Request.Builder().url(r.apk).header("Accept-Encoding", "identity")
        if (ada > 0) {
            b.header("Range", "bytes=$ada-")
            if (etag.isFile) b.header("If-Range", etag.readText())
        }
        klien.newCall(b.build()).tunggu().use { res ->
            val lanjut = ada > 0 && res.code == 206 && res.header("Content-Range")?.startsWith("bytes $ada-") == true
            if (!lanjut && res.code != 200) {
                if (res.code == 416 || res.code == 206) bagian.delete()
                throw IOException("Unduhan dijawab ${res.code}")
            }
            // ETag lemah tidak boleh dipakai di If-Range.
            val tanda = res.header("ETag")?.takeUnless { it.startsWith("W/") } ?: res.header("Last-Modified")
            if (tanda == null) etag.delete() else etag.writeText(tanda)
            var jumlah = if (lanjut) ada else 0L
            var dilaporkan = jumlah
            java.io.FileOutputStream(bagian, lanjut).use { keluar ->
                val masuk = res.body.byteStream()
                val penampung = ByteArray(1 shl 16)
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val n = masuk.read(penampung)
                    if (n < 0) break
                    jumlah += n
                    if (jumlah > r.ukuran) throw Ditolak("Berkas di server lebih besar dari yang dijanjikan.")
                    keluar.write(penampung, 0, n)
                    if (jumlah - dilaporkan >= r.ukuran / 100) {
                        dilaporkan = jumlah
                        kemajuan(jumlah)
                    }
                }
            }
        }
        if (bagian.length() < r.ukuran) throw IOException("Unduhan terputus")
    }

    private fun sha256(berkas: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        berkas.inputStream().use { masuk ->
            val penampung = ByteArray(1 shl 16)
            while (true) {
                val n = masuk.read(penampung)
                if (n < 0) break
                d.update(penampung, 0, n)
            }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    private fun selesaikan(r: Rilis) {
        val bagian = bagianDari(r)
        if (bagian.length() != r.ukuran || sha256(bagian) != r.sha256) throw Ditolak("Isi berkas tidak cocok (SHA-256). Unduh ulang.")
        cocokkan(pemasang.baca(bagian), pemasang.terpasang(), r)?.let { throw Ditolak(it) }
        val apk = apkDari(r)
        apk.delete()
        if (!bagian.renameTo(apk)) throw IOException("Berkas tidak bisa disimpan")
        etagDari(r).delete()
        waktuSiap = sekarang()
        ubah { it.copy(tahap = Tahap.SIAP, diunduh = r.ukuran, gagalPasang = 0, galat = null, lembar = true) }
    }

    private fun apkSiap(): File? {
        val t = keadaan.value
        val r = t.rilis ?: return null
        if (t.tahap != Tahap.SIAP && t.tahap != Tahap.GAGAL && t.tahap != Tahap.MEMASANG) return null
        val apk = apkDari(r)
        if (apk.isFile && apk.length() == r.ukuran) return apk
        ubah { Tampilan(Tahap.TAWARAN, r, galat = "Berkas pembaruan sudah tidak ada, unduh lagi.", lembar = true) }
        return null
    }

    /** Memasang APK yang tersimpan. Tidak pernah mengunduh. */
    @Synchronized
    fun pasang() {
        val apk = apkSiap() ?: return
        if (!pemasang.bolehMemasang()) {
            ubah { it.copy(perluIzin = true, lembar = true) }
            return
        }
        val ini = ++percobaan
        ubah { it.copy(tahap = Tahap.MEMASANG, galat = null, perluIzin = false, lembar = true) }
        pemasang.pasang(apk) { hasil -> selesaiPasang(ini, hasil) }
    }

    @Synchronized
    private fun selesaiPasang(nomor: Int, hasil: HasilPasang) {
        if (nomor != percobaan || keadaan.value.tahap != Tahap.MEMASANG) return
        val alasan = when (hasil) {
            // Biasanya proses sudah mati sebelum sampai sini; [rapikan] yang membereskan.
            HasilPasang.Sukses -> return ubah { it.copy(lembar = false) }
            HasilPasang.Dibatalkan -> "Pemasangan dibatalkan atau dihentikan Play Protect."
            is HasilPasang.Gagal -> hasil.pesan
        }
        ubah { it.copy(tahap = Tahap.GAGAL, gagalPasang = it.gagalPasang + 1, galat = alasan, lembar = true) }
    }

    /** Layar setelan "pasang aplikasi tak dikenal". */
    fun mintaIzin() = pemasang.mintaIzin()

    /** Kembali dari setelan: lanjutkan bila izinnya sudah diberikan. */
    fun lanjutkanSetelahIzin() {
        if (keadaan.value.perluIzin && pemasang.bolehMemasang()) pasang()
    }

    /** Cadangan setelah dua kali gagal. APK tetap disimpan. */
    fun pasangSistem() {
        val apk = apkSiap() ?: return
        if (!pemasang.bolehMemasang()) {
            ubah { it.copy(perluIzin = true) }
            return
        }
        try {
            pemasang.pasangSistem(apk)
        } catch (e: Exception) {
            ubah { it.copy(galat = "Pemasang sistem tidak bisa dibuka.") }
        }
    }
}
