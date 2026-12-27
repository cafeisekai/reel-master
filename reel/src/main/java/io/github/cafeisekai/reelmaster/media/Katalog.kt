package io.github.cafeisekai.reelmaster.media

import java.io.File
import java.text.Normalizer
import org.json.JSONArray
import org.json.JSONObject

// Katalog Media ReelOFF: daftar dari Worker, disimpan di HP, dan cara menyusunnya. Murni (tanpa Android).

data class Media(
    val id: String,
    val folder: String = "",
    val nama: String,
    val jenis: String = "video",
    val dim: String = "2D",
    val item: String = "",
    val file: String = "",
    val bergerak: Boolean = false,
    val lebar: Int = 0,
    val tinggi: Int = 0,
    val durasiMs: Long = 0,
    val ukuran: Long = 0,
    val dibuat: Long = 0,
    val label: List<Int> = emptyList(),
    val seri: String? = null,
    val part: Int? = null,
) {
    val video get() = jenis == "video"
    /** Gambar yang tidak bergerak; playlist yang semua isinya ini tampil sebagai album di ReelOFF. */
    val gambarDiam get() = !video && !bergerak
    val dalamPlaylist get() = seri != null && part != null
}

data class Folder(val id: String, val induk: String = "", val nama: String)

data class FotoOrang(val id: String, val lebar: Int, val tinggi: Int, val ukuran: Long = 0)

/** Data tambahan pemeran. Foto pertama = foto utama. */
data class Orang(val bio: String = "", val alias: List<String> = emptyList(), val foto: List<FotoOrang> = emptyList())

data class Label(val id: Int, val jenis: String, val nama: String, val avatar: String? = null, val orang: Orang = Orang())

data class Db(
    val rev: Long = 0,
    val idAkhir: String = "",
    val base: String = "",
    val media: Map<String, Media> = emptyMap(),
    val folder: Map<String, Folder> = emptyMap(),
    val label: Map<Int, Label> = emptyMap(),
) {
    val kosong get() = media.isEmpty() && folder.isEmpty() && label.isEmpty()

    /** Label milik media; id yang sudah dihapus diabaikan. */
    fun labelDari(m: Media): List<Label> = m.label.mapNotNull { label[it] }
}

private fun JSONObject.teks(k: String, bawaan: String = "") = if (isNull(k)) bawaan else optString(k, bawaan)

private fun bacaMedia(o: JSONObject) = Media(
    id = o.getString("id"), folder = o.teks("folder_id"), nama = o.teks("name"), jenis = o.teks("kind", "video"),
    dim = o.teks("dim", "2D"), item = o.teks("item"), file = o.teks("file"), bergerak = o.optInt("animated") != 0,
    lebar = o.optInt("width"), tinggi = o.optInt("height"), durasiMs = o.optLong("duration_ms"), ukuran = o.optLong("size"),
    dibuat = o.optLong("created_at"),
    label = o.optJSONArray("labels")?.let { a -> (0 until a.length()).filter { !a.isNull(it) }.map { a.getInt(it) } }.orEmpty(),
    seri = o.teks("series_id").ifEmpty { null }, part = if (o.isNull("part_no")) null else o.optInt("part_no"),
)

private fun bacaFolder(o: JSONObject) = Folder(o.getString("id"), o.teks("parent_id"), o.teks("name"))

private fun bacaLabel(o: JSONObject) = Label(o.getInt("id"), o.teks("type"), o.teks("name"), o.teks("avatar").ifEmpty { null }, o.optJSONObject("person")?.let(::bacaOrang) ?: Orang())

private fun bacaOrang(o: JSONObject) = Orang(
    o.teks("bio"), o.optJSONArray("alias")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
    o.optJSONArray("photos")?.petakan { FotoOrang(it.getString("id"), it.optInt("w"), it.optInt("h"), it.optLong("size")) }.orEmpty(),
)

private fun Orang.keJson() = JSONObject().put("bio", bio).put("alias", JSONArray(alias))
    .put("photos", JSONArray(foto.map { JSONObject().put("id", it.id).put("w", it.lebar).put("h", it.tinggi).put("size", it.ukuran) }))

/**
 * Mengambil semua perubahan sejak kursor terakhir lewat /v1/sync. [db] tidak diubah.
 * [saatHalaman] menerima hasil sementara tiap halaman.
 */
suspend fun sinkronDb(db: Db, ambil: suspend (rev: Long, id: String) -> JSONObject, saatHalaman: (Db) -> Unit = {}): Db {
    var media = HashMap(db.media)
    var folder = HashMap(db.folder)
    var label = HashMap(db.label)
    var rev = db.rev
    var id = db.idAkhir
    var base = db.base
    var ulang = false
    while (true) {
        val h = ambil(rev, id)
        // Database di server dibuat ulang: nomor revisinya mundur, jadi mulai dari nol.
        if (h.getLong("head") < rev) {
            check(!ulang) { "Jawaban sinkron dari server tidak masuk akal" }
            ulang = true
            media = HashMap(); folder = HashMap(); label = HashMap()
            rev = 0; id = ""; base = ""
            continue
        }
        base = h.teks("base").ifEmpty { base }
        val isi = h.getJSONArray("items")
        for (i in 0 until isi.length()) {
            val o = isi.getJSONObject(i)
            when (o.optString("t")) {
                "media" -> bacaMedia(o).let { media[it.id] = it }
                "folder" -> bacaFolder(o).let { folder[it.id] = it }
                "label" -> bacaLabel(o).let { label[it.id] = it }
                "deleted" -> when (o.optString("kind")) {
                    "media" -> media.remove(o.getString("id"))
                    "folder" -> folder.remove(o.getString("id"))
                    "label" -> o.getString("id").toIntOrNull()?.let { label.remove(it) }
                }
            }
        }
        val lanjut = h.getJSONObject("next")
        val revBaru = lanjut.getLong("rev")
        val idBaru = lanjut.teks("id")
        val more = h.optBoolean("more")
        check(!more || revBaru != rev || idBaru != id) { "Jawaban sinkron dari server tidak masuk akal" }
        rev = revBaru
        id = idBaru
        if (!more) return Db(rev, id, base, media, folder, label)
        saatHalaman(Db(rev, id, base, HashMap(media), HashMap(folder), HashMap(label)))
    }
}

/** Naikkan bila isian baru disimpan: daftar lama tetap tampil, tetapi diunduh ulang dari awal supaya lengkap. */
private const val VERSI_SIMPANAN = 3

fun Db.keJson(): JSONObject = JSONObject().put("versi", VERSI_SIMPANAN)
    .put("rev", rev).put("id", idAkhir).put("base", base)
    .put("media", JSONArray(media.values.map { m ->
        JSONObject().put("id", m.id).put("folder_id", m.folder).put("name", m.nama).put("kind", m.jenis).put("dim", m.dim)
            .put("item", m.item).put("file", m.file).put("animated", if (m.bergerak) 1 else 0).put("width", m.lebar)
            .put("height", m.tinggi).put("duration_ms", m.durasiMs).put("size", m.ukuran).put("created_at", m.dibuat)
            .put("labels", JSONArray(m.label)).put("series_id", m.seri).put("part_no", m.part)
    }))
    .put("folders", JSONArray(folder.values.map { JSONObject().put("id", it.id).put("parent_id", it.induk).put("name", it.nama) }))
    .put("labels", JSONArray(label.values.map { JSONObject().put("id", it.id).put("type", it.jenis).put("name", it.nama).put("avatar", it.avatar).put("person", if (it.orang == Orang()) null else it.orang.keJson()) }))

private fun <T> JSONArray.petakan(f: (JSONObject) -> T) = (0 until length()).map { f(getJSONObject(it)) }

fun dbDariJson(o: JSONObject) = Db(
    o.getLong("rev"), o.teks("id"), o.teks("base"),
    o.getJSONArray("media").petakan(::bacaMedia).associateBy { it.id },
    o.getJSONArray("folders").petakan(::bacaFolder).associateBy { it.id },
    o.getJSONArray("labels").petakan(::bacaLabel).associateBy { it.id },
)

/** Berkas rusak atau belum ada: mulai dari nol (diunduh ulang). */
fun muatDb(berkas: File): Db = try {
    if (berkas.exists()) JSONObject(berkas.readText()).let { o ->
        dbDariJson(o).let { if (o.optInt("versi") < VERSI_SIMPANAN) it.copy(rev = 0, idAkhir = "") else it }
    } else Db()
} catch (_: Exception) {
    Db()
}

/** Ditulis ke berkas sementara lalu diganti nama, supaya tidak pernah setengah jadi. */
fun simpanDb(berkas: File, db: Db) {
    val sementara = File(berkas.path + ".baru")
    sementara.outputStream().use {
        it.write(db.keJson().toString().toByteArray())
        it.fd.sync()
    }
    check(sementara.renameTo(berkas)) { "Daftar media tidak bisa disimpan" }
}

/** Sama dengan encodeURIComponent. */
private fun sandi(s: String): String = buildString {
    for (b in s.toByteArray()) {
        val c = (b.toInt() and 0xff).toChar()
        if (c.code < 128 && (c.isLetterOrDigit() || c in "-_.!~*'()")) append(c) else append('%').append("%02X".format(c.code))
    }
}

fun Db.alamatFile(m: Media, file: String = m.file) = "$base/${sandi(m.item)}/${sandi(file)}"

private fun batang(file: String) = file.replace(Regex("\\.[^.]+$"), "")

fun Db.alamatKecil(m: Media) = alamatFile(m, "${batang(m.file)}_t.webp")

fun Db.alamatPoster(m: Media) = alamatFile(m, "${batang(m.file)}_p.webp")

// ---- Urutan nama ----

/** Kunci nama, sama dengan server: NFKC, huruf kecil, trim. */
fun kunciNama(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().trim { it.isWhitespace() || it == '\uFEFF' }

// Urutan tanda baca ASCII menurut ICU: tanda baca dan simbol sebelum angka, angka sebelum huruf.
private const val TANDA = "\t\n\r _-,;:!?.'\"()[]{}@*/\\&#%`^+<=>|~$"

private fun bobot(c: Char): Int {
    if (c < '\u0080') {
        val i = TANDA.indexOf(c)
        if (i >= 0) return i
        if (c.isLetter()) return 0x20000 + c.lowercaseChar().code
        return TANDA.length
    }
    if (!c.isLetter()) return if (c.isSurrogate()) 0x40000 + c.code else 200 + c.code
    // Base sensitivity: aksen diabaikan.
    val dasar = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]
    return 0x20000 + dasar.lowercaseChar().code
}

private fun tandaGabung(c: Char) = Character.getType(c) == Character.NON_SPACING_MARK.toInt()

/** Setara Intl.Collator('en', { numeric: true, sensitivity: 'base' }). */
fun bandingAlami(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (true) {
        while (i < a.length && tandaGabung(a[i])) i++
        while (j < b.length && tandaGabung(b[j])) j++
        if (i >= a.length || j >= b.length) return (if (i < a.length) 1 else 0) - (if (j < b.length) 1 else 0)
        val x = a[i]
        val y = b[j]
        if (x.isDigit() && y.isDigit()) {
            var p = i
            while (p < a.length && a[p].isDigit()) p++
            var q = j
            while (q < b.length && b[q].isDigit()) q++
            while (i < p - 1 && a[i].digitToInt() == 0) i++
            while (j < q - 1 && b[j].digitToInt() == 0) j++
            if (p - i != q - j) return (p - i).compareTo(q - j)
            while (i < p) {
                val d = a[i].digitToInt().compareTo(b[j].digitToInt())
                if (d != 0) return d
                i++
                j++
            }
        } else {
            // Angka berada di antara tanda baca dan huruf.
            val wx = if (x.isDigit()) 0x10000 else bobot(x)
            val wy = if (y.isDigit()) 0x10000 else bobot(y)
            if (wx != wy) return wx.compareTo(wy)
            i++
            j++
        }
    }
}

val urutNamaMedia = Comparator<Media> { a, b -> bandingAlami(a.nama, b.nama) }
val urutNamaFolder = Comparator<Folder> { a, b -> bandingAlami(a.nama, b.nama) }

// ---- Isi layar ----

enum class Urut(val judul: String, val naikBawaan: Boolean) {
    NAMA("Nama", true), TANGGAL("Tanggal", false), UKURAN("Ukuran", false), DURASI("Durasi", false)
}

/** Kosong = semua. Label: media harus punya semuanya. */
data class Saring(val jenis: Set<String> = emptySet(), val dim: Set<String> = emptySet(), val label: Set<Int> = emptySet()) {
    val aktif get() = jenis.isNotEmpty() || dim.isNotEmpty() || label.isNotEmpty()
    fun cocok(m: Media) = (jenis.isEmpty() || m.jenis in jenis) && (dim.isEmpty() || m.dim in dim) && m.label.containsAll(label)
}

data class Isi(val folder: List<Folder>, val media: List<Media>)

fun pembandingMedia(urut: Urut, naik: Boolean): Comparator<Media> {
    val utama: Comparator<Media> = when (urut) {
        Urut.NAMA -> urutNamaMedia
        Urut.TANGGAL -> compareBy { it.dibuat }
        Urut.UKURAN -> compareBy { it.ukuran }
        Urut.DURASI -> compareBy { it.durasiMs }
    }
    val berarah = if (naik) utama else utama.reversed()
    return berarah.then(urutNamaMedia)
}

/**
 * Isi satu folder: subfolder (selalu urut nama) lalu media. Bila ada kata cari, yang dicari seluruh media
 * (nama, folder, label) dan semua folder. Saringan label juga berlaku ke semua folder.
 */
fun isiFolder(db: Db, folderId: String, cari: String = "", urut: Urut = Urut.NAMA, naik: Boolean = urut.naikBawaan, saring: Saring = Saring()): Isi {
    val kata = kunciNama(cari).split(Regex("\\s+")).filter { it.isNotEmpty() }
    fun punya(teks: String) = kunciNama(teks).let { t -> kata.all { it in t } }
    val folder = when {
        saring.label.isNotEmpty() -> emptyList()
        kata.isNotEmpty() -> db.folder.values.filter { punya(it.nama) }
        else -> db.folder.values.filter { it.induk == folderId }
    }.sortedWith(urutNamaFolder)
    val media = db.media.values.filter { m ->
        saring.cocok(m) && when {
            kata.isNotEmpty() -> punya((listOf(m.nama, db.folder[m.folder]?.nama.orEmpty()) + db.labelDari(m).map { it.nama }).joinToString(" "))
            saring.label.isNotEmpty() -> true
            else -> m.folder == folderId
        }
    }.sortedWith(pembandingMedia(urut, naik))
    return Isi(folder, media)
}

/** Jalur dari akar ke folder, untuk jejak yang bisa diketuk. */
fun jalurFolder(db: Db, id: String): List<Folder> {
    val jalur = ArrayDeque<Folder>()
    var f = db.folder[id]
    while (f != null && f !in jalur) {
        jalur.addFirst(f)
        f = db.folder[f.induk]
    }
    return jalur.toList()
}

data class TujuanFolder(val id: String, val nama: String, val dalam: Int)

/** Semua tujuan pindah, berurutan seperti pohon. [kecuali] dibuang beserta isinya. */
fun pohonFolder(db: Db, kecuali: Set<String> = emptySet()): List<TujuanFolder> {
    val anak = db.folder.values.sortedWith(urutNamaFolder).groupBy { it.induk }
    val hasil = mutableListOf(TujuanFolder("", "Media ReelOFF (paling atas)", 0))
    fun jalan(induk: String, dalam: Int) {
        for (f in anak[induk].orEmpty()) {
            if (f.id in kecuali) continue
            hasil += TujuanFolder(f.id, f.nama, dalam)
            jalan(f.id, dalam + 1)
        }
    }
    jalan("", 1)
    return hasil
}

fun mediaDalam(db: Db, folderId: String): List<String> = db.media.values.filter { it.folder == folderId }.map { it.id }
