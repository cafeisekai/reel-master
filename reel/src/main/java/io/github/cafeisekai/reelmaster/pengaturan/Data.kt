package io.github.cafeisekai.reelmaster.pengaturan

import org.json.JSONArray
import org.json.JSONObject

// Bentuk data server dan aturan isiannya. Murni, diuji di JVM.

internal fun <T> JSONArray?.petakan(ubah: (JSONObject) -> T): List<T> =
    this?.let { a -> (0 until a.length()).map { ubah(a.getJSONObject(it)) } }.orEmpty()

internal fun JSONArray?.teks(): List<String> = this?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()

private fun JSONObject.teksAtauNull(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }

// ---------- akun IA ----------

data class Akun(val id: String, val nama: String, val empatAkhir: String)

data class DaftarAkun(val terblokir: String?, val akun: List<Akun>, val pesan: String?) {
    companion object {
        fun dari(o: JSONObject) = DaftarAkun(
            o.teksAtauNull("blocked"),
            o.optJSONArray("accounts").petakan { Akun(it.getString("id"), it.optString("name"), it.optString("last4")) },
            o.teksAtauNull("message"),
        )
    }
}

private val KUNCI_IA = Regex("[\\x21-\\x7e]{8,100}")

fun kunciIaSah(teks: String) = KUNCI_IA.matches(teks.trim())

// ---------- rclone ----------

data class IsianRclone(val id: String, val nama: String, val rahasia: Boolean, val wajib: Boolean, val pilihan: List<String>)

data class JenisRclone(val id: String, val nama: String, val cli: String?, val isian: List<IsianRclone>)

data class Remote(val nama: String, val jenis: String, val isian: Map<String, String>, val tersimpan: List<String>)

data class DaftarRclone(val ada: Boolean, val versi: String, val remote: List<Remote>, val jenis: List<JenisRclone>) {
    fun namaJenis(id: String) = jenis.firstOrNull { it.id == id }?.nama ?: id

    companion object {
        fun dari(o: JSONObject) = DaftarRclone(
            o.optBoolean("ada"), o.optString("versi"),
            o.optJSONArray("remotes").petakan { r ->
                val isi = r.optJSONObject("isian") ?: JSONObject()
                Remote(r.getString("nama"), r.optString("jenis"), isi.keys().asSequence().associateWith { isi.optString(it) }, r.optJSONArray("tersimpan").teks())
            },
            o.optJSONArray("jenis").petakan { j ->
                JenisRclone(
                    j.getString("id"), j.getString("nama"), j.teksAtauNull("cli"),
                    j.optJSONArray("isian").petakan {
                        IsianRclone(it.getString("id"), it.getString("nama"), it.optBoolean("rahasia"), it.optBoolean("wajib"), it.optJSONArray("pilihan").teks())
                    },
                )
            },
        )
    }
}

private val NAMA_REMOTE = Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,39}")

/** Pesan salah, atau null bila nama boleh dipakai. */
fun periksaNamaRemote(nama: String, sudahAda: List<String>): String? = when {
    !NAMA_REMOTE.matches(nama) -> "Huruf, angka, titik, _ atau - (maks 40), tidak diawali - atau titik"
    nama.lowercase() in setOf("yt", "unggah", "http", "https") -> "Nama ini dipakai antrean, pilih yang lain"
    nama in sudahAda -> "Nama sudah dipakai"
    else -> null
}

/** Hasil tempel dari terminal sering membawa garis penanda dan baris terpotong: ambil JSON-nya saja. */
fun rapikanToken(teks: String): String {
    val a = teks.indexOf('{')
    val b = teks.lastIndexOf('}')
    return if (a < 0 || b < a) teks.trim() else teks.substring(a, b + 1).replace("\r", "").replace("\n", "")
}

fun isianKurang(jenis: JenisRclone, isi: Map<String, String>): List<String> =
    jenis.isian.filter { it.wajib && isi[it.id].isNullOrBlank() }.map { it.nama }

fun badanRemote(nama: String, jenis: JenisRclone, isi: Map<String, String>): JSONObject {
    val o = JSONObject()
    jenis.isian.forEach { f ->
        val v = isi[f.id].orEmpty().let { if (f.id == "token") rapikanToken(it) else it.trim() }
        if (v.isNotEmpty()) o.put(f.id, v)
    }
    return JSONObject().put("nama", nama).put("jenis", jenis.id).put("isian", o)
}

// ---------- yt-dlp ----------

data class Ytdlp(val versi: String, val tinggiMaks: Int?, val format: String, val potongan: Int, val kuki: List<String>) {
    companion object {
        val TINGGI = listOf(null, 480, 720, 1080, 1440, 2160)
        val FORMAT = listOf("terbaik", "mp4", "mkv")

        fun dari(o: JSONObject) = Ytdlp(
            o.optString("versi"), if (o.isNull("tinggi_maks")) null else o.getInt("tinggi_maks"),
            o.optString("format", "terbaik"), o.optInt("potongan", 1), o.optJSONArray("kuki").teks(),
        )
    }
}

private val DOMAIN = Regex("([a-z0-9-]+\\.)+[a-z0-9-]{2,}")

/** Domain dari teks apa pun ("https://Contoh.com/x" jadi "contoh.com"), atau null. */
fun rapikanDomain(teks: String): String? =
    teks.trim().lowercase().substringAfter("//").substringBefore('/').substringBefore(':').takeIf { DOMAIN.matches(it) && it.length <= 200 }

// ---------- sumber per situs ----------

data class Sumber(val id: String, val nama: String, val domain: String, val alat: String, val koneksi: Int, val header: List<String>, val kuki: Boolean) {
    companion object {
        val ALAT = listOf("otomatis", "aria2", "yt-dlp")

        fun daftar(o: JSONObject) = o.optJSONArray("sources").petakan {
            Sumber(
                it.getString("id"), it.getString("name"), it.getString("domain"), it.optString("tool", "otomatis"),
                it.optInt("connections", 8), it.optJSONArray("headers").teks(), it.optBoolean("cookie"),
            )
        }
    }
}

// ---------- profil lama (/api/profiles) ----------

data class Profil(val dim: String, val crf: String, val mbr: String) {
    val sah get() = dalam(crf, BATAS_CRF) && dalam(mbr, BATAS_MBR)

    companion object {
        fun daftar(o: JSONObject) = o.optJSONArray("profiles").petakan { Profil(it.getString("dim"), it.getInt("crf").toString(), it.getInt("mbr").toString()) }

        fun badan(daftar: List<Profil>) = JSONObject().put(
            "profiles",
            JSONArray(daftar.map { JSONObject().put("dim", it.dim).put("crf", it.crf.toInt()).put("mbr", it.mbr.toInt()) }),
        )
    }
}

data class Jalur(val upload: Int, val maks: Int, val titip: String) {
    companion object {
        fun baca(o: JSONObject) = Jalur(o.getInt("upload"), o.optInt("maks", 4), o.optString("titip"))
    }
}

// ---------- preset FFmpeg ----------

val BATAS_CRF = 20..50
val BATAS_MBR = 1000..12000
val BATAS_KECEPATAN = 6..12
val BATAS_KEYFRAME = 2..10
val BATAS_AUDIO = 96..256
val PILIHAN_TINGGI = listOf(480, 720, 1080)
val PILIHAN_UKURAN_FONT = listOf(0, 16, 20, 24, 28, 32)
val PILIHAN_GARIS = listOf(-1, 0, 1, 2, 3, 4)

private fun dalam(teks: String, batas: IntRange) = teks.toIntOrNull()?.let { it in batas } == true

fun peringatanKecepatan(kecepatan: Int): String? = if (kecepatan < 8) "Jauh lebih lama dan membebani CPU" else null

/** Satu preset. Isian angka yang diketik disimpan sebagai teks supaya bisa diperiksa. */
data class Preset(
    val id: String?,
    val nama: String,
    val bawaan: Boolean = false,
    val diubah: Boolean = false,
    val crf: String = "36",
    val mbr: String = "4000",
    val kecepatan: Int = 8,
    val tinggi: Int = 1080,
    val keyframe: String = "5",
    val audio: String = "160",
    val hardsub: Boolean = true,
    val font: String = "Noto Sans",
    val ukuranFont: Int = 0,
    val garisTepi: Int = -1,
) {
    /** Isian lengkap untuk server; hanya dipanggil setelah [periksaPreset] kosong. */
    fun badan(): JSONObject {
        val o = JSONObject()
        if (id != null) o.put("id", id)
        return o.put("nama", nama.trim()).put("crf", crf.toInt()).put("mbr", mbr.toInt()).put("kecepatan", kecepatan)
            .put("tinggi", tinggi).put("keyframe", keyframe.toInt()).put("audio", audio.toInt()).put("hardsub", hardsub)
            .put("font", font).put("ukuran_font", ukuranFont).put("garis_tepi", garisTepi)
    }

    /** Preset baru yang isinya sama, dengan nama yang belum dipakai. */
    fun salinan(dipakai: List<String>): Preset {
        val lain = dipakai.map { it.lowercase() }
        val dasar = "Salinan $nama".take(36)
        val baru = generateSequence(1) { it + 1 }.map { if (it == 1) dasar else "$dasar $it" }.first { it.lowercase() !in lain }
        return copy(id = null, nama = baru, bawaan = false, diubah = false)
    }

    companion object {
        fun dari(o: JSONObject) = Preset(
            o.getString("id"), o.getString("nama"), o.optBoolean("bawaan"), o.optBoolean("diubah"),
            o.getInt("crf").toString(), o.getInt("mbr").toString(), o.getInt("kecepatan"), o.getInt("tinggi"),
            o.getInt("keyframe").toString(), o.getInt("audio").toString(), o.getBoolean("hardsub"), o.getString("font"),
            o.optInt("ukuran_font", 0), o.optInt("garis_tepi", -1),
        )
    }
}

data class DaftarPreset(val sibuk: Boolean, val preset: List<Preset>) {
    companion object {
        fun dari(o: JSONObject) = DaftarPreset(o.optBoolean("sibuk"), o.optJSONArray("presets").petakan(Preset::dari))
    }
}

private val NAMA_PRESET = Regex("[A-Za-z0-9][A-Za-z0-9 ._-]{0,39}")

/** Kunci isian -> pesan salah. Kosong = boleh dikirim. [lain] = nama preset selain yang sedang diubah. */
fun periksaPreset(p: Preset, lain: List<String>): Map<String, String> = buildMap {
    if (!p.bawaan) {
        val nama = p.nama.trim()
        if (!NAMA_PRESET.matches(nama)) put("nama", "Huruf, angka, spasi, titik, _ atau -, paling banyak 40")
        else if (lain.any { it.equals(nama, ignoreCase = true) }) put("nama", "Nama preset sudah dipakai")
    }
    fun angka(kunci: String, teks: String, batas: IntRange) {
        if (!dalam(teks, batas)) put(kunci, "Isi ${batas.first} sampai ${batas.last}")
    }
    angka("crf", p.crf, BATAS_CRF)
    angka("mbr", p.mbr, BATAS_MBR)
    angka("keyframe", p.keyframe, BATAS_KEYFRAME)
    angka("audio", p.audio, BATAS_AUDIO)
}

sealed interface HasilUji {
    data class Jalan(val persen: Int) : HasilUji
    data class Gagal(val pesan: String) : HasilUji
    data class Selesai(val ukuran: Long, val detik: Double, val lama: Double, val fps: Double, val kbps: Int) : HasilUji {
        /** 1.0 = secepat putarnya. */
        val kali get() = if (lama > 0) detik / lama else 0.0
    }

    companion object {
        fun dari(o: JSONObject): HasilUji = when (o.optString("status")) {
            "jalan" -> Jalan(o.optInt("persen"))
            "selesai" -> Selesai(o.optLong("ukuran"), o.optDouble("detik", 0.0), o.optDouble("lama", 0.0), o.optDouble("fps", 0.0), o.optInt("kbps"))
            else -> Gagal(o.optString("pesan").ifEmpty { "Uji gagal" })
        }
    }
}

// ---------- font ----------

data class Font(val nama: String, val berkas: String?) {
    companion object {
        const val MAKS = 20_000_000L

        fun daftar(o: JSONObject) = o.optJSONArray("fonts").petakan { Font(it.getString("nama"), it.teksAtauNull("berkas")) }

        /** Pesan salah, atau null bila berkasnya boleh diunggah. [ukuran] -1 = tidak diketahui. */
        fun periksaBerkas(nama: String, ukuran: Long): String? = when {
            !nama.lowercase().let { it.endsWith(".ttf") || it.endsWith(".otf") } -> "Hanya berkas .ttf atau .otf"
            ukuran > MAKS -> "Font paling besar 20 MB"
            ukuran == 0L -> "Berkasnya kosong"
            else -> null
        }
    }
}
