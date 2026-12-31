package io.github.cafeisekai.reelmaster.remoter

import org.json.JSONArray
import org.json.JSONObject

// Aturan murni tampilan job (dari vps.js Admin lama). Tidak memakai Android supaya bisa diuji di JVM.

data class BerkasJob(val nama: String, val keadaan: String)

data class Job(
    val id: Int,
    val stage: String,
    val status: String,
    val note: String = "",
    val batch: String? = null,
    val src: List<String> = emptyList(),
    val timer: Boolean = false,
    val files: List<BerkasJob> = emptyList(),
    val alat: String = "otomatis",
    val preset: String? = null,
    val hardsub: Boolean? = null,
    /** Formulir lebih awal: false = boleh diisi, true = sudah diisi; null = di luar tahapnya atau mesin lama. */
    val formulirAwal: Boolean? = null,
    /** Yang perlu diketahui tentang isi job, misalnya file yang tidak ikut. */
    val catatan: String? = null,
    /** "akun:folder" untuk Cloud Transfer; null untuk job ReelOFF. */
    val tujuan: String? = null,
    val ekstrak: Boolean = false,
)

fun JSONArray?.objek(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray?.teks(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }

/** Teks JSON yang boleh null. */
fun JSONObject.teksAtauNull(kunci: String): String? = if (isNull(kunci)) null else optString(kunci).ifEmpty { null }

/** Null dari mesin yang belum mengenal Cloud Transfer. */
fun bacaTransfer(data: JSONObject): List<Job>? = if (data.has("transfer")) bacaJobs(data, "transfer") else null

fun bacaJobs(data: JSONObject, kunci: String = "jobs"): List<Job> = data.optJSONArray(kunci).objek().map { j ->
    val opsi = j.optJSONObject("opsi") ?: JSONObject()
    Job(
        id = j.getInt("id"),
        stage = j.optString("stage"),
        status = j.optString("status"),
        note = j.teksAtauNull("note").orEmpty(),
        batch = j.teksAtauNull("batch"),
        src = j.optJSONArray("src").teks(),
        timer = j.optBoolean("timer"),
        files = j.optJSONArray("files").objek().map { BerkasJob(it.optString("name"), it.optString("state")) },
        alat = opsi.optString("alat", "otomatis"),
        preset = opsi.teksAtauNull("preset"),
        hardsub = if (opsi.isNull("hardsub")) null else opsi.optBoolean("hardsub"),
        formulirAwal = if (j.has("formulir_awal")) j.optBoolean("formulir_awal") else null,
        catatan = j.teksAtauNull("catatan"),
        tujuan = j.teksAtauNull("tujuan"),
        ekstrak = j.optBoolean("ekstrak"),
    )
}

private val TAHAP = mapOf(
    "periksa" to "Periksa", "unduh" to "Unduh", "ekstrak" to "Ekstrak", "formulir" to "Formulir", "olah" to "Olah",
    "upload" to "Upload", "verifikasi" to "Verifikasi", "catat" to "Catat", "bersihkan" to "Bersihkan", "awan" to "Kirim ke cloud", "selesai" to "Selesai",
)
private val STATUS = mapOf("antre" to "antre", "jalan" to "berjalan", "menunggu" to "menunggu", "jeda" to "dijeda", "gagal" to "gagal")

enum class Aksi { FORMULIR, SANDI }

data class Uraian(val judul: String, val keadaan: String, val catatan: String, val aksi: Aksi?)

private fun aksiDari(job: Job): Aksi? = when {
    job.status != "menunggu" -> null
    job.stage == "formulir" -> if (job.timer) null else Aksi.FORMULIR // berwaktu = dicoba lagi sendiri
    job.stage == "ekstrak" && job.note.startsWith("Sandi arsip") -> Aksi.SANDI
    else -> null
}

/** Nama arsip yang menunggu sandi; null dari mesin lama, yang tidak menyebutnya. */
fun arsipBersandi(note: String): String? = Regex("^Sandi arsip .*?untuk (.+?)(?: \\(isi - [^)]*\\))?: reelctl").find(note)?.groupValues?.get(1)

fun namaJob(job: Job): String {
    job.batch?.let { return it }
    val awal = job.src.firstOrNull() ?: return "Job"
    if (awal.startsWith("unggah:")) return "Kiriman dari HP"
    return awal.substringBefore('?').split('/').lastOrNull { it.isNotEmpty() } ?: "Job"
}

/** Awal catatan bila formulir yang diisi lebih dulu tidak cocok dengan isi job. */
private const val FORMULIR_PERLU = "Formulir perlu diperiksa"

/** Teks yang tampil untuk satu job. */
fun uraikan(job: Job): Uraian {
    val tahap = TAHAP[job.stage] ?: job.stage
    val keadaan = if (job.stage == "selesai") "Selesai" else "$tahap · ${STATUS[job.status] ?: job.status}"
    val aksi = aksiDari(job)
    val catatan = when (aksi) {
        Aksi.FORMULIR -> if (job.note.startsWith(FORMULIR_PERLU)) job.note.substringBeforeLast(": reelctl") + ". Ketuk untuk memperbaikinya" else "Ketuk untuk mengisi formulir"
        Aksi.SANDI -> "Arsip bersandi${arsipBersandi(job.note)?.let { ": $it" }.orEmpty()}. Ketuk untuk mengisi sandi"
        null -> job.note
    }
    return Uraian("#${job.id} ${namaJob(job)}", keadaan, catatan, aksi)
}

data class Tombol(val aksi: String, val label: String)

/** Tombol yang berlaku untuk job ini (aturan sama dengan di VPS). */
fun tombolJob(job: Job): List<Tombol> {
    if (job.stage == "selesai") return listOf(Tombol("batal", "Sembunyikan"))
    val hasil = mutableListOf<Tombol>()
    val menungguWaktu = job.status == "menunggu" && job.timer
    if (job.status == "antre" || job.status == "jalan" || menungguWaktu) hasil += Tombol("jeda", "Jeda")
    if (job.status == "jeda") hasil += Tombol("lanjut", "Lanjut")
    if (job.status == "gagal" || (job.status == "menunggu" && aksiDari(job) == null)) hasil += Tombol("ulang", "Ulangi")
    hasil += Tombol("batal", "Batal")
    return hasil
}

private val PERSEN = Regex("(\\d+)%")
private val PERSEN_OLAH = Regex("file \\d+/\\d+\\s+(\\d+)%")

private val PERSEN_UPLOAD = Regex("upload ([\\d+]+)/\\d+: .*?(\\d+)%|\\(terkirim (\\d+)%\\)")

/** Angka 0..1 untuk bar; null kalau tahap ini tidak punya angka. */
fun kemajuan(job: Job): Float? {
    if (job.stage == "unduh" || job.stage == "awan" || (job.stage == "ekstrak" && job.note.startsWith("ekstrak "))) return PERSEN.find(job.note)?.let { it.groupValues[1].toInt() / 100f }
    val total = job.files.size
    if (total == 0) return null
    if (job.stage == "olah") {
        val selesai = job.files.count { it.keadaan != "menunggu" }
        val bagian = PERSEN_OLAH.find(job.note)?.let { it.groupValues[1].toInt() / 100f } ?: 0f
        return minOf(1f, (selesai + bagian) / total)
    }
    val terkirim = job.files.count { it.keadaan != "siap" }
    // Mesin lama tidak menulis persen file yang sedang dikirim: bar hanya menghitung file yang selesai.
    // "upload 3+4/12" = dua file dikirim bersamaan, persennya milik keduanya.
    val bagian = if (job.stage != "upload") null else PERSEN_UPLOAD.find(job.note)?.let { m ->
        val (nomor, kirim, tunggu) = m.destructured
        if (kirim.isEmpty()) tunggu.toInt() / 100f else (nomor.count { it == '+' } + 1) * kirim.toInt() / 100f
    }
    return minOf(1f, (terkirim + (bagian ?: 0f)) / total)
}

private val LAJU_TEKS = Regex("(\\d+(?:[.,]\\d+)?)\\s*(fps|[KMG]i?B/s)")

/** Kecepatan yang tertulis di catatan, misalnya "30,0 fps". */
fun lajuCatatan(job: Job): String? = LAJU_TEKS.find(job.note)?.let { "${it.groupValues[1].replace('.', ',')} ${it.groupValues[2]}" }

private val UKURAN_UNDUH = Regex("^unduh .*?(\\d+(?:\\.\\d+)?) GB")

/**
 * Catatan unduhan hanya memuat jumlah yang sudah terunduh, jadi kecepatannya dihitung dari selisihnya
 * dalam [jendela] milidetik terakhir.
 */
class PenghitungLaju(private val jendela: Long = 20_000) {
    private val contoh = HashMap<Int, ArrayDeque<Pair<Long, Long>>>()

    /** Byte per detik per job; job yang belum cukup datanya tidak ikut. */
    fun hitung(jobs: List<Job>, kini: Long): Map<Int, Long> {
        val hasil = HashMap<Int, Long>()
        val dipakai = HashSet<Int>()
        for (j in jobs) {
            if (j.stage != "unduh" || j.status != "jalan") continue
            val byte = UKURAN_UNDUH.find(j.note)?.let { (it.groupValues[1].toDouble() * 1e9).toLong() } ?: continue
            dipakai += j.id
            val d = contoh.getOrPut(j.id) { ArrayDeque() }
            if (d.isNotEmpty() && byte < d.last().second) d.clear()
            if (d.isEmpty() || d.last().second != byte) d.addLast(kini to byte)
            while (d.size > 2 && kini - d.first().first > jendela) d.removeFirst()
            val (t0, b0) = d.first()
            val (t1, b1) = d.last()
            if (t1 - t0 >= 1000 && b1 > b0 && kini - t1 <= jendela) hasil[j.id] = (b1 - b0) * 1000 / (t1 - t0)
        }
        contoh.keys.retainAll(dipakai)
        return hasil
    }
}

/** ENCODE dan UPLOAD adalah dua jalur yang bekerja bersamaan di VPS. */
enum class Kelompok(val judul: String) { MENUNGGU("Menunggu kamu"), ENCODE("Encode"), UPLOAD("Upload ke IA"), GAGAL("Gagal"), SELESAI("Selesai") }

private val TAHAP_UPLOAD = setOf("upload", "verifikasi", "catat", "bersihkan")

fun kelompok(job: Job): Kelompok = when {
    job.stage == "selesai" -> Kelompok.SELESAI
    job.status == "gagal" -> Kelompok.GAGAL
    job.status == "menunggu" && (aksiDari(job) != null || !job.timer) -> Kelompok.MENUNGGU
    job.stage in TAHAP_UPLOAD -> Kelompok.UPLOAD
    else -> Kelompok.ENCODE
}

/** Isi tiap bagian Remoter: yang sedang berjalan di atas, lalu menurut giliran (job lama dulu). */
fun kelompokkan(jobs: List<Job>): Map<Kelompok, List<Job>> = jobs.groupBy(::kelompok).mapValues { (k, isi) ->
    if (k == Kelompok.ENCODE || k == Kelompok.UPLOAD) isi.sortedWith(compareBy({ it.status != "jalan" }, { it.status == "jeda" }, { it.id })) else isi
}

/** Masih akan berubah sendiri tanpa tindakan pemakai. */
fun aktif(job: Job) = job.stage != "selesai" && (job.status == "antre" || job.status == "jalan" || (job.status == "menunggu" && job.timer))

/** Satu link per baris; baris kosong dan link kembar dibuang. */
fun uraikanLink(teks: String): List<String> = teks.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

val JENIS_LABEL = listOf("country" to "Negara", "character" to "Pemeran", "actor" to "Kreator", "tag" to "Tag")

/** Isian "a, b" per jenis menjadi daftar (jenis, nama). */
fun labelDari(isian: Map<String, String>): List<Pair<String, String>> = JENIS_LABEL.flatMap { (jenis, _) ->
    isian[jenis].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { jenis to it }
}
