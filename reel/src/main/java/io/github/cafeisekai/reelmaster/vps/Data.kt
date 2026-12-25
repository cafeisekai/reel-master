package io.github.cafeisekai.reelmaster.vps

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

// Bentuk data /api/vps dan /api/ruang serta ambang peringatannya. Murni, diuji di JVM.

data class Titik(val waktu: Long, val persen: Double)

data class JobJalan(val id: Int, val tahap: String, val batch: String?)

data class Pantauan(
    val waktu: Long,
    val cpu: Double, val inti: List<Double>, val rata6jam: Double?, val cakupan: Long, val riwayat: List<Titik>,
    val ramPakai: Long, val ramTotal: Long, val swapPakai: Long, val swapTotal: Long,
    val diskPakai: Long, val diskTotal: Long, val diskSisa: Long, val kerja: Long, val jatah: Long,
    val unduh: Long, val unggah: Long,
    val mesin: String, val versi: String, val menyala: Long, val job: List<JobJalan>,
) {
    companion object {
        fun dari(o: JSONObject): Pantauan {
            val c = o.getJSONObject("cpu")
            val r = o.getJSONObject("ram")
            val d = o.getJSONObject("disk")
            val n = o.getJSONObject("jaringan")
            val l = o.getJSONObject("layanan")
            return Pantauan(
                o.optLong("waktu"),
                c.optDouble("persen", 0.0), c.optJSONArray("inti").daftar { a, i -> a.getDouble(i) },
                if (c.isNull("rata6jam")) null else c.getDouble("rata6jam"), c.optLong("cakupan"),
                c.optJSONArray("riwayat").daftar { a, i -> a.getJSONArray(i).let { Titik(it.getLong(0), it.getDouble(1)) } },
                r.optLong("pakai"), r.optLong("total"), r.optLong("swap_pakai"), r.optLong("swap_total"),
                d.optLong("pakai"), d.optLong("total"), d.optLong("sisa"), d.optLong("kerja"), d.optLong("jatah"),
                n.optLong("unduh"), n.optLong("unggah"),
                l.optString("mesin"), l.optString("commit"), l.optLong("menyala"),
                l.optJSONArray("job").daftar { a, i ->
                    a.getJSONObject(i).let { JobJalan(it.getInt("id"), it.optString("stage"), if (it.isNull("batch")) null else it.optString("batch").ifEmpty { null }) }
                },
            )
        }
    }
}

private fun <T> JSONArray?.daftar(ambil: (JSONArray, Int) -> T): List<T> = this?.let { a -> (0 until a.length()).map { ambil(a, it) } }.orEmpty()

enum class Tingkat { AMAN, WASPADA, BAHAYA }

/** Penyedia membatasi rata-rata CPU 85% selama 6 jam. */
fun tingkatCpu(rata6jam: Double?) = when {
    rata6jam == null -> Tingkat.AMAN
    rata6jam >= 85 -> Tingkat.BAHAYA
    rata6jam >= 75 -> Tingkat.WASPADA
    else -> Tingkat.AMAN
}

fun bagian(pakai: Long, total: Long): Float = if (total <= 0) 0f else (pakai.toDouble() / total).toFloat().coerceIn(0f, 1f)

/** RAM dan swap: merah mulai 90%. */
fun tingkatMemori(pakai: Long, total: Long) = if (total > 0 && pakai * 10 >= total * 9) Tingkat.BAHAYA else Tingkat.AMAN

/** Disk: merah bila sisa di bawah 20%. */
fun tingkatDisk(sisa: Long, total: Long) = if (total > 0 && sisa * 5 < total) Tingkat.BAHAYA else Tingkat.AMAN

/** Status layanan antrean dari systemd; kosong = tidak terbaca. */
fun tingkatMesin(mesin: String) = when (mesin) {
    "active" -> Tingkat.AMAN
    "" -> Tingkat.WASPADA
    else -> Tingkat.BAHAYA
}

private val TAHAP = mapOf(
    "periksa" to "Periksa", "unduh" to "Unduh", "ekstrak" to "Ekstrak", "formulir" to "Formulir", "olah" to "Olah",
    "upload" to "Upload", "verifikasi" to "Verifikasi", "catat" to "Catat", "bersihkan" to "Bersihkan", "selesai" to "Selesai",
)

private val STATUS = mapOf(
    "gagal" to "Gagal", "batal" to "Dibatalkan", "selesai" to "Selesai", "tanpa_job" to "Tanpa job", "jalan" to "Berjalan",
    "antre" to "Antre", "jeda" to "Dijeda", "menunggu" to "Menunggu kamu", "unggah" to "Kiriman belum selesai",
)

fun namaTahap(tahap: String) = TAHAP[tahap] ?: tahap

/** Disk dan jatah dihitung desimal seperti di penyedia VPS, supaya jatahnya terbaca 25 GB. */
fun ukuranDisk(byte: Long): String = when {
    byte < 1_000_000 -> "${(byte + 999) / 1000} KB"
    byte < 1_000_000_000 -> "${Math.round(byte / 1e6)} MB"
    else -> String.format(Locale.forLanguageTag("id"), "%.1f GB", byte / 1e9)
}

const val KIRIMAN_HP = "Kiriman dari HP"

data class Folder(
    val nama: String, val job: Int?, val ukuran: Long, val asal: String, val status: String, val tahap: String,
    val bisaHapus: Boolean, val alasan: String,
) {
    val judul get() = asal.ifEmpty { "Folder $nama" }
    val keterangan get() = listOfNotNull(job?.let { "Job #$it" }, STATUS[status] ?: status, ukuranDisk(ukuran)).joinToString(" · ")
}

data class Ruang(val jatah: Long, val terpakai: Long, val sisaDisk: Long, val folder: List<Folder>) {
    companion object {
        fun dari(o: JSONObject) = Ruang(
            o.optLong("jatah"), o.optLong("terpakai"), o.optLong("sisa_disk"),
            o.optJSONArray("folder").daftar { a, i ->
                a.getJSONObject(i).let {
                    Folder(
                        it.getString("nama"), if (it.isNull("job")) null else it.getInt("job"), it.optLong("ukuran"), it.optString("asal"),
                        it.optString("status"), it.optString("stage"), it.optBoolean("bisa_hapus"), it.optString("alasan"),
                    )
                }
            },
        )
    }
}

fun teksKonfirmasi(pilih: List<Folder>): String {
    val gagal = pilih.count { it.status == "gagal" }
    val hp = pilih.count { it.asal == KIRIMAN_HP }
    return listOfNotNull(
        "${pilih.size} folder, total ${ukuranDisk(pilih.sumOf { it.ukuran })}, dihapus dari VPS dan tidak bisa dikembalikan.",
        if (gagal > 0) "$gagal job gagal harus mengunduh ulang dari awal bila diulang." else null,
        if (hp > 0) "Berkas $KIRIMAN_HP ikut hilang dan harus dikirim ulang dari HP." else null,
    ).joinToString("\n\n")
}

/** Ringkasan jawaban bersihkan, termasuk yang ditolak beserta alasannya. */
fun teksHasil(o: JSONObject): String {
    val bersih = o.optJSONArray("dibersihkan")?.length() ?: 0
    val ditolak = o.optJSONArray("ditolak").daftar { a, i -> a.getJSONObject(i).let { "${it.optString("nama")}: ${it.optString("alasan")}" } }
    return listOfNotNull(
        if (bersih > 0) "Dibersihkan $bersih folder (${ukuranDisk(o.optLong("byte"))})." else "Tidak ada yang dibersihkan.",
        if (ditolak.isNotEmpty()) "Ditolak: ${ditolak.joinToString("; ")}" else null,
    ).joinToString(" ")
}
