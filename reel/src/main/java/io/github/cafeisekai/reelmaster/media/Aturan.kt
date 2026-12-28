package io.github.cafeisekai.reelmaster.media

// Aturan ganti nama, label, kreator, dan potong foto. Murni, port dari arsip/beta.

/** Batas satu permintaan server (idList). */
const val MAKS_ID = 1000
/** Batas label per permintaan /v1/label, dan kreator per penghapusan. */
const val MAKS_LABEL = 100

/** Sama dengan cleanName di server: null = sah. */
fun periksaNama(nama: String): String? {
    val t = nama.trim()
    return when {
        kunciNama(t).isEmpty() -> "Nama wajib diisi"
        t.length > 200 -> "Nama paling panjang 200 huruf"
        t.any { it < ' ' } -> "Nama tidak boleh berisi baris baru"
        else -> null
    }
}

private val EKSTENSI = Regex("\\.[A-Za-z0-9]{1,5}$")
private val EKSTENSI_MEDIA = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "ts", "flv", "jpg", "jpeg", "png", "gif", "webp", "avif", "bmp", "heic")

/** Ekstensi di akhir nama media (".mp4"), atau kosong. Angka seperti ".001" bukan ekstensi. */
fun ekstensiNama(m: Media): String {
    val e = EKSTENSI.find(m.nama)?.value ?: return ""
    val polos = e.drop(1).lowercase()
    val asli = m.file.substringAfterLast('.', "").lowercase()
    return if (m.nama.length > e.length && (polos in EKSTENSI_MEDIA || (polos == asli && polos.any { it.isLetter() }))) e else ""
}

/** Pesan bila [namaBaru] tidak bisa dipakai untuk media [id]. */
fun bentrokNama(db: Db, id: String, namaBaru: String): String? {
    periksaNama(namaBaru)?.let { return it }
    val kunci = kunciNama(namaBaru)
    return if (db.media.values.any { it.id != id && kunciNama(it.nama) == kunci }) "Nama sudah digunakan" else null
}

enum class GayaNama(val kunci: String, val contoh: String) { PART("part", ".Part-01"), ANGKA("number", ".001") }

data class BarisNama(val id: String, val dari: String, val ke: String, val terpakai: Boolean)

/** Pratinjau ganti nama massal, sama dengan previewRename dan server. */
fun pratinjauNama(db: Db, ids: Collection<String>, judul: String, gaya: GayaNama): List<BarisNama> {
    val baris = ids.mapNotNull { db.media[it] }.sortedWith(urutNamaMedia)
    val part = gaya == GayaNama.PART
    val lebar = maxOf(if (part) 2 else 3, baris.size.toString().length)
    val dipilih = ids.toHashSet()
    val terpakai = db.media.values.filter { it.id !in dipilih }.mapTo(HashSet()) { kunciNama(it.nama) }
    return baris.mapIndexed { i, m ->
        val ext = EKSTENSI.find(m.file)?.value.orEmpty()
        val no = (i + 1).toString().padStart(lebar, '0')
        val ke = "${judul.trim()}.${if (part) "Part-" else ""}$no$ext"
        BarisNama(m.id, m.nama, ke, kunciNama(ke) in terpakai)
    }
}

// ---- Playlist ----

private val NAMA_PART = Regex("^(.+)\\.(Part-)?\\d+(?:\\.[A-Za-z0-9]{1,5})?$", RegexOption.IGNORE_CASE)

/** [media] urut nomor part. */
data class Playlist(val id: String, val judul: String, val media: List<Media>) {
    val album get() = tampilAlbum(media)
}

/** Aturan ReelOFF: lebih dari satu isi dan semuanya gambar diam. */
fun tampilAlbum(media: Collection<Media>) = media.size > 1 && media.all { it.gambarDiam }

fun teksTampil(media: Collection<Media>) = "Akan tampil sebagai " + if (tampilAlbum(media)) "album" else "Daftar Putar"

/** Judul yang paling banyak dipakai part-nya, sama dengan server; tanpa pola nama, nama part pertama. */
private fun judulPlaylist(media: List<Media>): String {
    val kelompok = LinkedHashMap<String, Pair<String, Int>>()
    for (m in media) NAMA_PART.find(m.nama)?.let {
        val judul = it.groupValues[1]
        kelompok.merge("${it.groupValues[2].isNotEmpty()}:${kunciNama(judul)}", judul to 1) { a, _ -> a.first to a.second + 1 }
    }
    return kelompok.values.maxByOrNull { it.second }?.first ?: media.first().nama.replace(EKSTENSI, "")
}

/** Semua playlist menurut id-nya. */
fun daftarPlaylist(db: Db): Map<String, Playlist> =
    db.media.values.filter { it.dalamPlaylist }.groupBy { it.seri!! }.mapValues { (id, isi) ->
        val urut = isi.sortedBy { it.part }
        Playlist(id, judulPlaylist(urut), urut)
    }

const val SUDAH_DI_SINI = "Sudah ada di sini"

/** Alasan [p] tidak bisa ditempel di folder [ke] ("" = paling atas), atau null bila bisa. */
fun periksaTempel(db: Db, p: Guntingan, ke: String): String? {
    val dalam = jalurFolder(db, ke).mapTo(HashSet()) { it.id }
    p.folder.firstOrNull { it in dalam }?.let { return "Folder \"${db.folder[it]?.nama}\" tidak bisa ditempel di dalam dirinya sendiri" }
    val pindah = p.folder.mapNotNull { db.folder[it] }.filter { it.induk != ke }
    if (pindah.isEmpty() && p.media.all { db.media[it]?.folder == ke }) return SUDAH_DI_SINI
    val nama = db.folder.values.filter { it.induk == ke }.mapTo(HashSet()) { kunciNama(it.nama) }
    return pindah.firstOrNull { !nama.add(kunciNama(it.nama)) }?.let { "Di sini sudah ada folder \"${it.nama}\"" }
}

fun teksPart(m: Media, playlist: Map<String, Playlist>): String? =
    if (m.dalamPlaylist) playlist[m.seri]?.let { "${it.judul} · part ${m.part}" } else null

// ---- Label ----

/** Urutan tampil. character = Pemeran, actor = Kreator. */
val JENIS_LABEL = listOf("country" to "Negara", "character" to "Pemeran", "actor" to "Kreator", "tag" to "Tag")

enum class Keadaan { SEMUA, SEBAGIAN, TIDAK }

fun kunciLabel(jenis: String, nama: String) = "$jenis:${kunciNama(nama)}"

/** Pilihan label menyempit mengikuti ketikan: "Alp" menyisakan Alpha, "Alpaca" tidak menyisakan apa pun. */
fun cocokLabel(nama: String, ketikan: String) = kunciNama(ketikan) in kunciNama(nama)

data class BarisLabel(val jenis: String, val nama: String, val awal: Keadaan) {
    val kunci get() = kunciLabel(jenis, nama)
}

/** "kreator", "tag", ...: untuk disebut di tengah kalimat. */
fun sebutan(jenis: String?) = JENIS_LABEL.firstOrNull { it.first == jenis }?.second?.lowercase() ?: "label"

/** Semua label beserta keadaannya pada media terpilih. */
fun barisLabel(db: Db, ids: Collection<String>): List<BarisLabel> {
    val jumlah = HashMap<Int, Int>()
    for (id in ids) for (l in db.media[id]?.label.orEmpty().toSet()) jumlah.merge(l, 1, Int::plus)
    return db.label.values.map {
        val n = jumlah[it.id] ?: 0
        BarisLabel(it.jenis, it.nama, if (n == 0) Keadaan.TIDAK else if (n == ids.size) Keadaan.SEMUA else Keadaan.SEBAGIAN)
    }.sortedWith { a, b -> bandingAlami(a.nama, b.nama) }
}

/** Ketukan: sebagian -> semua -> kosong -> kembali ke sebagian (bila awalnya sebagian). */
fun keadaanBerikut(kini: Keadaan, awal: Keadaan) = when (kini) {
    Keadaan.SEBAGIAN -> Keadaan.SEMUA
    Keadaan.SEMUA -> Keadaan.TIDAK
    Keadaan.TIDAK -> if (awal == Keadaan.SEBAGIAN) Keadaan.SEBAGIAN else Keadaan.SEMUA
}

data class Perubahan(val tambah: List<BarisLabel>, val buang: List<BarisLabel>) {
    val jumlah get() = tambah.size + buang.size
}

/** Hanya yang diubah yang dikirim; "sebagian" yang dibiarkan tidak tersentuh. */
fun perubahanLabel(baris: List<BarisLabel>, dipilih: Map<String, Keadaan>): Perubahan {
    val berubah = baris.map { it to (dipilih[it.kunci] ?: it.awal) }.filter { (b, k) -> k != b.awal }
    return Perubahan(berubah.filter { it.second == Keadaan.SEMUA }.map { it.first }, berubah.filter { it.second == Keadaan.TIDAK }.map { it.first })
}

// ---- Kreator ----

data class Kreator(val id: Int, val nama: String, val avatar: String?, val jumlah: Int)

/** Label sejenis beserta jumlah medianya. [jenis] seperti di [JENIS_LABEL]. */
fun daftarKreator(db: Db, cari: String = "", menurutJumlah: Boolean = false, jenis: String = "actor"): List<Kreator> {
    val jumlah = HashMap<Int, Int>()
    for (m in db.media.values) for (l in m.label) jumlah.merge(l, 1, Int::plus)
    val dicari = kunciNama(cari)
    val urutNama = Comparator<Kreator> { a, b -> bandingAlami(a.nama, b.nama) }
    return db.label.values.filter { it.jenis == jenis && (dicari in kunciNama(it.nama) || it.orang.alias.any { a -> dicari in kunciNama(a) }) }
        .map { Kreator(it.id, it.nama, it.avatar, jumlah[it.id] ?: 0) }
        .sortedWith(if (menurutJumlah) compareByDescending<Kreator> { it.jumlah }.then(urutNama) else urutNama)
}

/** Berapa media berbeda yang memakai salah satu kreator ini. */
fun mediaTerdampak(db: Db, ids: Set<Int>) = db.media.values.count { m -> m.label.any { it in ids } }

// ---- Pemeran ----

const val MAKS_BIO = 500
const val MAKS_FOTO_ORANG = 3
const val MAKS_ALIAS = 20

/** "Lala, Lili" menjadi daftar tanpa kembaran dan tanpa [utama], sama dengan server. */
fun bacaAlias(teks: String, utama: String): List<String> {
    val ada = hashSetOf(kunciNama(utama))
    return teks.split(',', '\n').map { it.trim() }.filter { kunciNama(it).isNotEmpty() && ada.add(kunciNama(it)) }
}

/** Persegi bawaan untuk foto bulat: di tengah, dan pada foto tegak dekat atas karena wajah biasanya di sana. */
fun kotakBulat(lebar: Int, tinggi: Int): Kotak {
    val sisi = minOf(lebar, tinggi)
    return Kotak((lebar - sisi) / 2, minOf((tinggi - sisi) / 2, tinggi / 20), sisi)
}

// ---- Foto ----

const val SISI_FOTO = 256
/** Server menerima sampai 61.440 byte; lebih kecil supaya ekspor D1 tetap bisa dipulihkan. */
const val MAKS_FOTO = 48_000

/** Mutu diturunkan sampai muat. [sandikan] menghasilkan JPEG dengan mutu 1-100. */
fun kecilkan(sandikan: (Int) -> ByteArray): ByteArray {
    for (mutu in 90 downTo 10 step 10) {
        val b = sandikan(mutu)
        if (b.size < MAKS_FOTO) return b
    }
    error("Gambar terlalu besar. Pilih gambar lain.")
}

data class Kotak(val kiri: Int, val atas: Int, val sisi: Int)

/**
 * Posisi gambar di bingkai potong persegi bersisi [bingkai] px. [zoom] 1 = sisi terpendek pas dengan bingkai,
 * ([geserX], [geserY]) = pergeseran pusat gambar dari pusat bingkai.
 */
data class Potongan(val zoom: Float = 1f, val geserX: Float = 0f, val geserY: Float = 0f) {
    private fun skala(lebar: Int, tinggi: Int, bingkai: Float) = bingkai / minOf(lebar, tinggi) * zoom

    /** Cubit dan geser, ditahan supaya bingkai selalu terisi. */
    fun ubah(cubit: Float, dx: Float, dy: Float, lebar: Int, tinggi: Int, bingkai: Float): Potongan {
        val z = (zoom * cubit).coerceIn(1f, 6f)
        val s = copy(zoom = z).skala(lebar, tinggi, bingkai)
        val maksX = maxOf(0f, (lebar * s - bingkai) / 2)
        val maksY = maxOf(0f, (tinggi * s - bingkai) / 2)
        return Potongan(z, (geserX * z / zoom + dx).coerceIn(-maksX, maksX), (geserY * z / zoom + dy).coerceIn(-maksY, maksY))
    }

    /** Persegi yang terlihat, dalam piksel gambar asli. */
    fun kotak(lebar: Int, tinggi: Int, bingkai: Float): Kotak {
        val s = skala(lebar, tinggi, bingkai)
        val sisi = Math.round(bingkai / s).coerceIn(1, minOf(lebar, tinggi))
        val kiri = Math.round((lebar * s / 2 - bingkai / 2 - geserX) / s).coerceIn(0, lebar - sisi)
        val atas = Math.round((tinggi * s / 2 - bingkai / 2 - geserY) / s).coerceIn(0, tinggi - sisi)
        return Kotak(kiri, atas, sisi)
    }
}
