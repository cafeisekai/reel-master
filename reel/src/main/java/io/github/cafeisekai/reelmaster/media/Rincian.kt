package io.github.cafeisekai.reelmaster.media

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.pengaturan.Muatan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import org.json.JSONObject

// Rincian Storage. Jumlah media dari katalog di HP; poster, thumbnail, dan pembagian akun dihitung VPS dari isi Archive.

data class Porsi(val n: Int = 0, val byte: Long = 0) {
    operator fun plus(p: Porsi) = Porsi(n + p.n, byte + p.byte)
}

/** [urutan] = nomor di Config akun Archive; null = kuncinya tidak tersimpan di VPS. */
data class AkunIa(val urutan: Int?, val empatAkhir: String?, val item: Int, val per: Map<String, Porsi>) {
    val video get() = porsi("video")
    val gambar get() = porsi("gambar")
    val poster get() = porsi("poster")
    val thumbnail get() = porsi("thumbnail")
    val media get() = video + gambar
    val tampilan get() = poster + thumbnail
    val nama get() = if (urutan == null) "Akun lain" else "Akun $urutan · ••••$empatAkhir"
    fun porsi(jenis: String) = per[jenis] ?: Porsi()
}

data class Lepas(val item: String, val file: String, val byte: Long)

data class RincianIa(
    val berjalan: Boolean, val selesai: Int, val total: Int, val galat: String?, val waktu: Long?,
    val akun: List<AkunIa>, val gagal: Int, val lepas: List<Lepas>,
) {
    fun jumlah(jenis: String) = akun.fold(Porsi()) { a, b -> a + b.porsi(jenis) }

    companion object {
        private val JENIS = listOf("video", "gambar", "poster", "thumbnail", "lepas", "sementara", "sistem")

        fun dari(o: JSONObject) = RincianIa(
            o.optBoolean("berjalan"), o.optInt("selesai"), o.optInt("total"), if (o.isNull("galat")) null else o.optString("galat"),
            if (o.isNull("waktu")) null else o.getLong("waktu"),
            o.optJSONArray("akun")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { x ->
                    AkunIa(
                        if (x.isNull("urutan")) null else x.getInt("urutan"), if (x.isNull("last4")) null else x.getString("last4"), x.optInt("item"),
                        JENIS.mapNotNull { j -> x.optJSONObject(j)?.let { j to Porsi(it.optInt("n"), it.optLong("byte")) } }.toMap(),
                    )
                }
            }.orEmpty(),
            o.optJSONArray("gagal")?.length() ?: 0,
            o.optJSONArray("lepas")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Lepas(it.getString("item"), it.getString("file"), it.optLong("byte")) } }.orEmpty(),
        )
    }
}

fun Collection<Media>.porsi() = Porsi(size, sumOf { it.ukuran })

/** Cara membagi media di Rincian Storage. */
enum class Bagi(val teks: String) { JENIS("Jenis"), FOLDER("Folder"), KREATOR("Kreator"), BULAN("Bulan") }

data class BarisBagi(val nama: String, val porsi: Porsi)

/** Terbesar dulu; bulan dari yang terbaru. Media dengan dua kreator dihitung di keduanya. */
fun bagi(db: Db, cara: Bagi): List<BarisBagi> {
    val semua = db.media.values
    fun susun(k: Map<String, List<Media>>) = k.map { (n, m) -> BarisBagi(n, m.porsi()) }.sortedWith(compareByDescending<BarisBagi> { it.porsi.byte }.thenBy { it.nama })
    return when (cara) {
        Bagi.JENIS -> susun(semua.groupBy { "${it.dim} · ${if (it.video) "video" else "gambar"}" })
        Bagi.FOLDER -> semua.groupBy { it.folder }.map { (id, m) -> BarisBagi(namaFolder(db, id), m.porsi()) }.sortedByDescending { it.porsi.byte }
        Bagi.KREATOR -> susun(
            semua.flatMap { m -> db.labelDari(m).filter { it.jenis == "actor" }.map { it.nama }.ifEmpty { listOf("Tanpa kreator") }.map { it to m } }
                .groupBy({ it.first }, { it.second })
        )
        Bagi.BULAN -> {
            val bulan = SimpleDateFormat("MMMM yyyy", Locale.forLanguageTag("id"))
            val urut = SimpleDateFormat("yyyyMM", Locale.ROOT)
            semua.groupBy { urut.format(Date(it.dibuat * 1000)) }.toSortedMap(reverseOrder())
                .map { (_, m) -> BarisBagi(bulan.format(Date(m[0].dibuat * 1000)), m.porsi()) }
        }
    }
}

private fun namaFolder(db: Db, id: String): String {
    val jalur = ArrayDeque<String>()
    var kini = db.folder[id]
    while (kini != null && jalur.size < 8) {
        jalur.addFirst(kini.nama)
        kini = db.folder[kini.induk]
    }
    return if (jalur.isEmpty()) "Di luar folder" else jalur.joinToString(" / ")
}

class KeadaanRincian(lingkup: CoroutineScope) {
    val ia = Muatan<RincianIa>(lingkup)
    var bagi by mutableStateOf(Bagi.JENIS)

    /** Hasil terakhir langsung tampil; selama VPS menghitung, kemajuannya diikuti sampai selesai. */
    fun muat(hitungUlang: Boolean = false) {
        ia.jalankan {
            var r = RincianIa.dari(if (hitungUlang) Reel.jaringan.vps("/api/rincian", JSONObject()) else Reel.jaringan.vps("/api/rincian"))
            while (r.berjalan) {
                ia.data = r
                delay(1500)
                r = RincianIa.dari(Reel.jaringan.vps("/api/rincian"))
            }
            r
        }
    }
}
