package io.github.cafeisekai.reelmaster.remoter

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.media.kunciNama
import io.github.cafeisekai.reelmaster.media.cocokLabel
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.teksDurasi
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Isian formulir yang belum terkirim. Sandi arsip tidak pernah ikut disimpan. */
object SimpananIsian {
    private fun sp() = Reel.app.getSharedPreferences("reel_isian", Context.MODE_PRIVATE)
    fun ambil(job: Int): JSONObject? = sp().getString(job.toString(), null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    fun simpan(job: Int, isian: JSONObject) = sp().edit { putString(job.toString(), isian.toString()) }
    fun hapus(job: Int) = sp().edit { remove(job.toString()) }

    /** Membuang isian milik job yang sudah tidak ada. */
    fun sisakan(job: Set<Int>) {
        val buang = sp().all.keys.filter { it.toIntOrNull() !in job }
        if (buang.isNotEmpty()) sp().edit { buang.forEach(::remove) }
    }
}

data class Folder(val id: String, val induk: String, val nama: String)

/** Folder dan nama label dari katalog; hanya yang dibutuhkan formulir. */
data class Katalog(val folder: Map<String, Folder>, val label: Map<String, List<String>>) {
    /** Tujuan simpan berurutan seperti pohon: (folder, kedalaman). */
    fun pohon(): List<Pair<Folder, Int>> {
        val anak = folder.values.sortedWith { a, b -> bandingAlami(a.nama, b.nama) }.groupBy { it.induk }
        val hasil = mutableListOf(Folder("", "", "File (paling atas)") to 0)
        val sudah = HashSet<String>()
        fun jalan(induk: String, dalam: Int) {
            for (f in anak[induk].orEmpty()) if (sudah.add(f.id)) {
                hasil += f to dalam
                jalan(f.id, dalam + 1)
            }
        }
        jalan("", 1)
        return hasil
    }
}

/** Urutan yang menganggap angka sebagai angka: "2" sebelum "10". */
fun bandingAlami(a: String, b: String): Int {
    val pola = Regex("\\d+|\\D+")
    val x = pola.findAll(a.lowercase()).map { it.value }.toList()
    val y = pola.findAll(b.lowercase()).map { it.value }.toList()
    for (i in 0 until minOf(x.size, y.size)) {
        val c = if (x[i][0].isDigit() && y[i][0].isDigit()) x[i].toBigInteger().compareTo(y[i].toBigInteger()) else x[i].compareTo(y[i])
        if (c != 0) return c
    }
    return x.size - y.size
}

suspend fun muatKatalog(): Katalog {
    val folder = HashMap<String, Folder>()
    val label = HashMap<String, Pair<String, String>>()
    var rev = 0L
    var id = ""
    var halaman = 0
    do {
        val p = Reel.jaringan.worker("/v1/sync?rev=$rev&id=${android.net.Uri.encode(id)}")
        for (x in p.optJSONArray("items").objek()) {
            val kunci = x.optString("id")
            when (x.optString("t")) {
                "folder" -> folder[kunci] = Folder(kunci, x.teksAtauNull("parent_id").orEmpty(), x.optString("name"))
                "label" -> label[kunci] = x.optString("type") to x.optString("name")
                "deleted" -> when (x.optString("kind")) {
                    "folder" -> folder.remove(kunci)
                    "label" -> label.remove(kunci)
                }
            }
        }
        val lanjut = p.optJSONObject("next") ?: break
        rev = lanjut.optLong("rev")
        id = lanjut.optString("id")
    } while (p.optBoolean("more") && ++halaman < 1000)
    return Katalog(folder, label.values.groupBy({ it.first }, { it.second }).mapValues { e -> e.value.sortedWith(::bandingAlami) })
}

/** [kelompok] "foto" = gambar diam, "video" = video, GIF, dan WebP bergerak; kosong dari mesin lama. */
data class BerkasForm(
    val path: String, val video: Boolean, val subs: List<String>, val kelompok: String = "",
    val ukuran: Long = 0, val durasi: Double = 0.0,
    /** Nomor kelompok file yang isinya sama; 0 = tidak ada kembarannya. */
    val kembar: Int = 0,
) {
    /** "1,20 GB · 3:05 · Kembar 1" */
    val ringkas get() = listOfNotNull(
        teksUkuran(ukuran).takeIf { ukuran > 0 }, teksDurasi((durasi * 1000).toLong()).takeIf { durasi > 0 }, "Kembar $kembar".takeIf { kembar > 0 },
    ).joinToString(" · ")
}

/** Isi job yang dilihat sebelum diunduh. [lengkap] = semua nama diketahui, jadi nama dan urutannya bisa diatur. */
data class Intip(val status: String, val berkas: List<BerkasForm>, val byte: Long, val lengkap: Boolean, val catatan: List<String>) {
    companion object {
        fun baca(o: JSONObject): Intip {
            val f = o.optJSONArray("files").objek()
            return Intip(
                o.optString("status"), f.map { BerkasForm(it.getString("path"), it.optString("kind") == "video", emptyList(), it.optString("kelompok")) },
                f.sumOf { it.optLong("ukuran") }, o.optBoolean("lengkap"), o.optJSONArray("catatan").teks(),
            )
        }
    }

    /** "12 foto, 3 video · 1,2 GB" */
    val ringkas get() = listOfNotNull(
        berkas.count { it.kelompok == "foto" }.takeIf { it > 0 }?.let { "$it foto" }, berkas.count { it.kelompok != "foto" }.takeIf { it > 0 }?.let { "$it video" },
    ).joinToString(", ") + if (byte > 0) " · ${teksUkuran(byte)}" else ""
}

data class NamaBaru(val path: String, val nama: String, val kelompok: String)

/** [untuk] = permintaan yang dijawab, untuk mengenali pratinjau basi. */
data class Pratinjau(val untuk: String, val berkas: List<NamaBaru>, val bentrok: List<String>)

/** Pilihan untuk kiriman yang berisi foto dan video sekaligus. */
enum class Kelompokkan(val teks: String) { PISAH("Pisah per jenis"), CAMPUR("Satu playlist campuran"), JANGAN("Jangan dikelompokkan") }
data class Contoh(val sibuk: Boolean = false, val gambar: ImageBitmap? = null, val fontHilang: List<String> = emptyList(), val fontTerbuka: List<String> = emptyList(), val galat: String? = null)

/** "Arial (memakai Arimo)", atau namanya saja bila sama. Mesin lama tidak mengirimnya. */
private fun fontTerbuka(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map {
    val nama = it.optString("nama")
    val font = it.optString("font")
    if (nama.equals(font, ignoreCase = true)) nama else "$nama (memakai $font)"
}

private val DIMENSI = listOf("2D", "3D", "Real")

/** Kecepatan encode yang bisa dipilih, dan perkiraan lamanya (detik) menurut jenis. Mesin lama tidak mengirimnya. */
data class Kecepatan(
    val pilihan: List<Int>, val preset: Map<String, Int>, val detik: Map<String, Map<Int, Long>>, val terukur: Map<String, Boolean>, val batas: Long,
) {
    companion object {
        fun baca(o: JSONObject?): Kecepatan? {
            val pilihan = o?.optJSONArray("pilihan")?.let { a -> (0 until a.length()).map(a::getInt) } ?: return null
            fun <T> per(kunci: String, isi: (JSONObject, String) -> T) = o.optJSONObject(kunci)?.let { d -> d.keys().asSequence().associateWith { isi(d, it) } }.orEmpty()
            return Kecepatan(
                pilihan, per("preset") { d, k -> d.getInt(k) },
                per("detik") { d, k -> d.getJSONObject(k).let { x -> x.keys().asSequence().associate { it.toInt() to x.getLong(it) } } },
                per("terukur") { d, k -> d.getBoolean(k) }, o.optLong("saran_di_atas", Long.MAX_VALUE),
            )
        }
    }

    /** Perkiraan untuk sebagian isi job. */
    fun bagian(porsi: Double) = if (porsi >= 1) this else copy(detik = detik.mapValues { d -> d.value.mapValues { (it.value * porsi).toLong().coerceAtLeast(if (it.value > 0) 1 else 0) } })

    /** Saran memakai kecepatan lebih tinggi, atau null. Tidak pernah dipilihkan otomatis. */
    fun saran(dim: String, dipilih: Int?): String? {
        val lama = detik[dim].orEmpty()
        val kini = dipilih ?: preset[dim] ?: return null
        val cepat = pilihan.max()
        val a = lama[kini] ?: return null
        val b = lama[cepat] ?: return null
        return if (kini < cepat && a > batas) "Lebih dari ${teksLama(batas)}. Kecepatan $cepat memangkasnya jadi sekitar ${teksLama(b)}, mutunya nyaris sama tetapi filenya bisa lebih besar." else null
    }
}

/** "2 jam 5 menit", "40 menit", "kurang dari 1 menit". */
fun teksLama(detik: Long): String {
    val menit = (detik + 30) / 60
    return when {
        menit < 1 -> "kurang dari 1 menit"
        menit < 60 -> "$menit menit"
        menit % 60 == 0L -> "${menit / 60} jam"
        else -> "${menit / 60} jam ${menit % 60} menit"
    }
}

internal class KeadaanFormulir(val id: Int) {
    var berkas by mutableStateOf<List<BerkasForm>?>(null)
    var galatMuat by mutableStateOf<String?>(null)
    var katalog by mutableStateOf<Katalog?>(null)
    var galatKatalog by mutableStateOf<String?>(null)

    var batch by mutableStateOf("")
    var cekBatch by mutableStateOf<Pair<String, String?>?>(null)
    var folder by mutableStateOf("")
    var dim by mutableStateOf("")
    var dasar by mutableStateOf("")
    var label by mutableStateOf(emptyMap<String, String>())
    var subs by mutableStateOf(emptyMap<String, Int>())
    /** Sakelar "Jadikan satu playlist"; hanya berlaku bila [bisaPlaylist]. */
    var playlist by mutableStateOf(true)
    /** null = ikut preset. */
    var kecepatan by mutableStateOf<Int?>(null)
    var infoKecepatan by mutableStateOf<Kecepatan?>(null)
    /** [infoKecepatan] untuk video yang tidak dibuang. */
    val kecepatanIkut get() = infoKecepatan?.let { i ->
        val semua = berkas.orEmpty().sumOf { it.durasi }
        if (buang.isEmpty() || semua <= 0) i else i.bagian(ikut.sumOf { it.durasi } / semua)
    }
    /** Mesin VPS lama belum mengenal isian ini. */
    var mesinPlaylist by mutableStateOf(false)
    val bisaPlaylist get() = ikut.size > 1 && dasar.isNotBlank()
    /** Mesin VPS lama belum bisa memisah foto dan video. */
    var mesinPisah by mutableStateOf(false)
    var kelompokkan by mutableStateOf(Kelompokkan.PISAH)
    /** null = mengikuti nama dasar video. */
    var dasarFoto by mutableStateOf<String?>(null)
    /** Isi job belum diunduh: isian disimpan di mesin dan dipakai sendiri nanti. */
    var awal by mutableStateOf(false)
    /** Hanya untuk [awal]; tidak pernah disimpan di HP. */
    var sandi by mutableStateOf("")
    /** null = mesin lama belum bisa mengintip. */
    var intip by mutableStateOf<Intip?>(null)
    var galatIntip by mutableStateOf<String?>(null)
    /** Isi [awal] sudah diketahui, jadi formulirnya selengkap formulir biasa. */
    val terintip get() = awal && intip?.lengkap == true
    private var urutanTersimpan: List<String>? = null
    val campuran get() = mesinPisah && ikut.map { it.kelompok }.toSet().size > 1
    val pisah get() = (awal && !terintip || campuran) && kelompokkan == Kelompokkan.PISAH
    val namaFoto get() = dasarFoto ?: if (dasar.isBlank()) "" else "${dasar.trim()} Foto"
    /** Mesin VPS lama belum bisa membuang file dari daftar. */
    var mesinBuang by mutableStateOf(false)
    /** Path yang tidak ikut diolah. */
    var buang by mutableStateOf(emptySet<String>())
    val ikut get() = berkas.orEmpty().filter { it.path !in buang }
    /** File yang ikut diolah tetapi isinya sama dengan file lain yang juga ikut. */
    val masihKembar get() = ikut.filter { it.kembar > 0 }.groupBy { it.kembar }.values.filter { it.size > 1 }
    var pilihBerkas by mutableStateOf(false)
    var mesinUrutan by mutableStateOf(false)
    /** Urutan buatan pemakai, semua path; null = urut nama file. */
    var urutan by mutableStateOf<List<String>?>(null)
    /** Urutan sementara selama satu baris diseret. */
    var seretan by mutableStateOf<List<String>?>(null)
    var nomorUntuk by mutableStateOf<String?>(null)
    val urutanKini get() = seretan ?: urutan ?: berkas.orEmpty().map { it.path }
    /** Catatan mesin, misalnya arsip di dalam arsip yang tidak bisa dibuka. */
    var catatan by mutableStateOf<String?>(null)

    var pratinjau by mutableStateOf<Pratinjau?>(null)
    var galatNama by mutableStateOf<String?>(null)
    var contoh by mutableStateOf(emptyMap<String, Contoh>())
    var sibuk by mutableStateOf(false)
    var galat by mutableStateOf<String?>(null)
    var coba by mutableIntStateOf(0)
    var pilihFolder by mutableStateOf(false)

    private fun jelaskan(e: IOException) =
        if (e is GalatServer && e.kode == 409 && awal) e.pesanPemakai()
        else if (e is GalatServer && e.kode == 409) "Job ini tidak lagi menunggu formulir, mungkin sudah diisi dari tempat lain atau dibatalkan. Kembali ke antrean."
        else e.pesanPemakai()

    suspend fun muat() {
        if (berkas != null) return
        galatMuat = null
        try {
            val r = Reel.jaringan.vps("/api/jobs/$id/form")
            val simpan = SimpananIsian.ambil(id)
            batch = simpan?.optString("batch") ?: r.optString("batch")
            if (simpan != null) {
                folder = simpan.optString("folder_id")
                dim = simpan.optString("dim")
                dasar = simpan.optString("base")
                label = simpan.optJSONObject("labels")?.let { o -> o.keys().asSequence().associateWith { o.getString(it) } }.orEmpty()
                playlist = simpan.optBoolean("playlist", true)
                kelompokkan = Kelompokkan.entries.firstOrNull { it.name == simpan.optString("kelompokkan") } ?: Kelompokkan.PISAH
                dasarFoto = if (simpan.isNull("base_foto")) null else simpan.optString("base_foto") // "" = sengaja dikosongkan
                kecepatan = simpan.optInt("kecepatan").takeIf { it > 0 }
                subs = simpan.optJSONObject("subs")?.let { o -> o.keys().asSequence().associateWith { o.getInt(it) } }.orEmpty()
            }
            else r.optJSONObject("isian")?.let(::pakai)
            awal = r.optBoolean("awal")
            mesinPlaylist = r.optBoolean("playlist")
            mesinPisah = r.optBoolean("pisah")
            mesinUrutan = r.optBoolean("urutan")
            mesinBuang = r.optBoolean("buang")
            catatan = r.teksAtauNull("catatan")
            infoKecepatan = Kecepatan.baca(r.optJSONObject("kecepatan"))
            berkas = r.optJSONArray("files").objek().map {
                BerkasForm(it.getString("path"), it.optString("kind") == "video", it.optJSONArray("subs").teks(), it.optString("kelompok"), it.optLong("ukuran"), it.optDouble("durasi", 0.0), it.optInt("kembar"))
            }
            val ada = berkas.orEmpty().map { it.path }.toSet()
            buang = simpan?.optJSONArray("buang")?.teks().orEmpty().toSet().takeIf { mesinBuang && it.size < ada.size && ada.containsAll(it) }.orEmpty() // isi job bisa berubah
            simpan?.let { urutanTersimpan = it.optJSONArray("urutan")?.teks() }
            r.optJSONObject("intip")?.let { terimaIntip(Intip.baca(it)) }
            if (intip?.status != "selesai") pulihkanUrutan()
        } catch (e: IOException) {
            galatMuat = jelaskan(e)
        }
    }

    /** Isian yang sudah tersimpan di mesin. */
    private fun pakai(o: JSONObject) {
        batch = o.optString("batch")
        folder = o.optString("folder_id")
        dim = o.optString("dim")
        dasar = o.optString("base")
        label = o.optJSONArray("labels").objek().groupBy({ it.optString("type") }, { it.optString("name") }).mapValues { it.value.joinToString(", ") }
        playlist = o.optBoolean("playlist")
        kelompokkan = if (o.optBoolean("pisah")) Kelompokkan.PISAH else if (playlist) Kelompokkan.CAMPUR else Kelompokkan.JANGAN
        dasarFoto = if (o.isNull("base_foto")) null else o.optString("base_foto").takeIf { it != namaFoto }
        kecepatan = o.optInt("kecepatan").takeIf { it > 0 }
        urutanTersimpan = o.optJSONArray("urutan")?.teks()
    }

    /** Isi job bisa berubah bila diintip atau diunduh ulang; urutan lama lalu tidak berlaku. */
    private fun pulihkanUrutan() {
        val ada = berkas.orEmpty().map { it.path }
        urutan = urutanTersimpan?.takeIf { u -> mesinUrutan && u.size == ada.size && u.toSet() == ada.toSet() }
        if (!awal || terintip) urutanTersimpan = null // sudah dipakai, atau memang tidak cocok
    }

    private fun terimaIntip(i: Intip) {
        intip = i
        if (i.status == "selesai") {
            if (urutan != null) urutanTersimpan = urutan
            berkas = if (i.lengkap) i.berkas else emptyList()
            pratinjau = null
            pulihkanUrutan()
        }
    }

    /** Minta mesin melihat isi job, lalu tunggu hasilnya. [ulang] = abaikan hasil sebelumnya. */
    suspend fun muatIntip(ulang: Boolean = false) {
        if (!awal || intip == null || !ulang && intip?.status == "selesai") return
        galatIntip = null
        try {
            val alamat = "/api/jobs/$id/intip"
            terimaIntip(Intip.baca(Reel.jaringan.vps(alamat, JSONObject().put("ulang", ulang).apply { if (ulang && sandi.isNotEmpty()) put("sandi", sandi) })))
            while (intip?.status == "jalan") {
                delay(1_500)
                terimaIntip(Intip.baca(Reel.jaringan.vps(alamat)))
            }
        } catch (e: IOException) {
            intip = intip?.copy(status = "belum")
            galatIntip = jelaskan(e)
        }
    }

    suspend fun muatFolder() {
        if (katalog != null) return
        galatKatalog = null
        try {
            katalog = muatKatalog()
            if (folder.isNotEmpty() && folder !in katalog!!.folder) ubah { folder = "" }
        } catch (e: IOException) {
            galatKatalog = e.pesanPemakai()
        }
    }

    private fun JSONObject.isiNama() = put("base", dasar).apply { if (pisah) put("pisah", true).put("base_foto", namaFoto) }
        .apply { urutan?.let { put("urutan", JSONArray(it)) } }
        .apply { if (buang.isNotEmpty()) put("buang", JSONArray(buang.sorted())) }
    val permintaanNama get() = JSONObject().isiNama().toString()

    suspend fun muatNama() {
        val untuk = permintaanNama
        galatNama = null
        if (pratinjau?.untuk == untuk || ikut.isEmpty() && berkas?.isNotEmpty() == true) return
        delay(if (pratinjau == null) 0 else 700)
        try {
            val r = Reel.jaringan.vps("/api/jobs/$id/names", JSONObject(untuk))
            pratinjau = Pratinjau(untuk, r.optJSONArray("files").objek().map { NamaBaru(it.getString("path"), it.getString("name"), it.optString("kelompok")) }, r.optJSONArray("clash").teks())
        } catch (e: IOException) {
            galatNama = jelaskan(e)
        }
    }

    /** Setiap perubahan langsung disimpan di HP. */
    fun ubah(perubahan: () -> Unit) {
        perubahan()
        galat = null
        SimpananIsian.simpan(
            id,
            JSONObject().put("batch", batch).put("folder_id", folder).put("dim", dim).put("base", dasar)
                .put("labels", JSONObject(label)).put("subs", JSONObject(subs)).put("playlist", playlist)
                .put("kecepatan", kecepatan ?: 0).put("kelompokkan", kelompokkan.name).put("base_foto", dasarFoto ?: JSONObject.NULL)
                .put("urutan", (urutan ?: urutanTersimpan)?.let(::JSONArray) ?: JSONObject.NULL).put("buang", JSONArray(buang.sorted())),
        )
    }

    /** Dari tiap kelompok kembar, sisakan yang paling atas di daftar. */
    fun sisakanSatu() {
        val posisi = urutanKini.withIndex().associate { it.value to it.index }
        val lebih = masihKembar.flatMap { k -> k.sortedBy { posisi[it.path] ?: Int.MAX_VALUE }.drop(1).map { it.path } }
        ubah { buang = buang + lebih }
    }

    /** Pratinjau per kelompok menurut [urutanKini]. Nama langsung ikut pindah, sebelum server menjawab. */
    fun barisNama(): Map<String, List<NamaBaru>> {
        val posisi = urutanKini.withIndex().associate { it.value to it.index }
        return pratinjau?.berkas.orEmpty().filter { it.path !in buang }.groupBy { it.kelompok }.toSortedMap().mapValues { (k, isi) ->
            val urut = isi.sortedBy { posisi[it.path] ?: Int.MAX_VALUE }
            if (!bisaUrut(k)) urut else urut.mapIndexed { i, b -> b.copy(nama = isi[i].nama.substringBeforeLast('.') + "." + b.nama.substringAfterLast('.')) }
        }
    }

    /** Urutan hanya berarti bila namanya bernomor. */
    fun bisaUrut(kelompok: String) = mesinUrutan && (if (kelompok == "foto") namaFoto else dasar).isNotBlank() &&
        pratinjau?.berkas.orEmpty().count { it.kelompok == kelompok } > 1

    /** Hanya di dalam kelompok yang sama. */
    fun sekelompok(a: String, b: String): Boolean {
        val k = pratinjau?.berkas.orEmpty().associate { it.path to it.kelompok }
        return a in k && k[a] == k[b]
    }

    fun simpanSeretan() {
        val baru = seretan ?: return
        ubah { urutan = baru.takeIf { it != berkas.orEmpty().map { b -> b.path } } }
        seretan = null
    }

    /** Pindahkan ke nomor (mulai 1) di dalam kelompoknya. */
    fun keNomor(path: String, nomor: Int) {
        val isi = barisNama().values.firstOrNull { k -> k.any { it.path == path } } ?: return
        seretan = pindahkan(urutanKini, path, isi[(nomor - 1).coerceIn(isi.indices)].path)
        simpanSeretan()
    }

    /** [track] null = otomatis. */
    fun pilihTrack(path: String, track: Int?) {
        ubah { subs = if (track == null) subs - path else subs + (path to track) }
        contoh = contoh - path
    }

    fun lihatContoh(path: String) {
        contoh = contoh + (path to Contoh(sibuk = true))
        val badan = JSONObject().put("path", path).put("dim", dim.ifEmpty { "2D" }).put("track", subs[path] ?: JSONObject.NULL)
        Reel.lingkup.launch {
            val hasil = try {
                val r = Reel.jaringan.vps("/api/jobs/$id/frame", badan)
                val data = Base64.decode(r.getString("image").substringAfter(','), Base64.DEFAULT)
                val gambar = BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap()
                Contoh(gambar = gambar, fontHilang = r.optJSONArray("missing_fonts").teks(), fontTerbuka = fontTerbuka(r.optJSONArray("open_fonts")), galat = if (gambar == null) "Gambar contoh rusak" else null)
            } catch (e: IOException) {
                Contoh(galat = jelaskan(e))
            } catch (_: Exception) {
                Contoh(galat = "Gambar contoh rusak")
            }
            contoh = contoh + (path to hasil)
        }
    }

    /** Alasan belum bisa dikirim, atau null. */
    fun kurang(): String? {
        val b = batch.trim()
        return when {
            ikut.isEmpty() && berkas?.isNotEmpty() == true -> "Sisakan minimal satu file untuk diolah"
            b.isEmpty() -> "Isi ID batch"
            cekBatch?.first != b -> "Menunggu pemeriksaan ID batch"
            cekBatch?.second != null -> cekBatch?.second
            dim.isEmpty() -> "Pilih jenis 2D, 3D, atau Real"
            awal && (!terintip || galatNama != null) -> null
            pratinjau?.untuk != permintaanNama -> "Menunggu pratinjau nama"
            pratinjau!!.bentrok.isNotEmpty() -> "Ganti nama dasar, ada nama yang sudah digunakan"
            else -> null
        }
    }

    fun badan(): JSONObject = JSONObject()
        .put("batch", batch.trim()).put("folder_id", folder).put("dim", dim).isiNama()
        .put("labels", JSONArray(labelDari(label).map { JSONObject().put("type", it.first).put("name", it.second) }))
        .put("subs", JSONObject(subs))
        .apply { if (!awal && mesinPlaylist && bisaPlaylist && !pisah) put("playlist", if (campuran) kelompokkan == Kelompokkan.CAMPUR else playlist) }
        .apply { kecepatan?.takeIf { it in infoKecepatan?.pilihan.orEmpty() }?.let { put("kecepatan", it) } }
        .apply {
            if (awal) {
                // Isi sebenarnya bisa ternyata campuran, jadi cara mengelompokkannya selalu dikirim.
                val satuJenis = terintip && !campuran
                put("awal", true).put("playlist", if (satuJenis) playlist else kelompokkan != Kelompokkan.JANGAN)
                if (satuJenis && playlist) put("pisah", true).put("base_foto", namaFoto)
            }
            if (awal && sandi.isNotEmpty()) put("sandi", sandi)
        }

    fun kirim() {
        if (sibuk || kurang() != null) return
        sibuk = true
        galat = null
        Reel.lingkup.launch {
            try {
                Reel.jaringan.vps("/api/jobs/$id/form", badan())
                SimpananIsian.hapus(id)
                val teks = if (awal) "Formulir job #$id tersimpan. Job lanjut sendiri setelah diunduh." else "Formulir job #$id terkirim."
                KeadaanRemoter.formulir = null
                if (KeadaanRemoter.tampil == Tampil.Formulir(id)) KeadaanRemoter.tutupFormulir(teks) else KeadaanRemoter.beriTahu(teks)
            } catch (e: IOException) {
                galat = jelaskan(e)
            } finally {
                sibuk = false
            }
        }
    }
}

/** Menambahkan [nama] ke isian "a, b", menggantikan ketikan terakhir yang belum lengkap. */
fun sisipLabel(isi: String, nama: String): String {
    val bagian = isi.split(',').map { it.trim() }
    val utuh = bagian.dropLast(1) + listOfNotNull(bagian.last().takeIf { !nama.contains(it, ignoreCase = true) })
    return (utuh.filter { it.isNotEmpty() && !it.equals(nama, true) } + nama).joinToString(", ") + ", "
}

/** Label yang sudah ada dan cocok dengan ketikan terakhir: "Alp" menyisakan Alpha, "Alpaca" tidak menyisakan apa pun. */
fun saranLabel(semua: List<String>, isi: String): List<String> {
    val bagian = isi.split(',')
    val dipakai = bagian.dropLast(1).mapTo(HashSet()) { kunciNama(it) }
    return semua.filter { kunciNama(it) !in dipakai && cocokLabel(it, bagian.last()) }
}

private const val MAKS_SARAN = 30

@Composable
internal fun LayarFormulir(f: KeadaanFormulir) {
    LayarPenuh()
    val kembali = { KeadaanRemoter.tutupFormulir() }
    BackHandler(onBack = kembali)
    LaunchedEffect(f, f.coba) { f.muat() }
    LaunchedEffect(f, f.coba) { f.muatFolder() }
    LaunchedEffect(f, f.awal, f.coba) { f.muatIntip() }
    if (f.berkas != null && (!f.awal || f.terintip)) LaunchedEffect(f, f.intip, f.permintaanNama, f.coba) { f.muatNama() }
    PeriksaBatch(f.batch, f.cekBatch) { f.cekBatch = it }

    LayarReel("Formulir job #${f.id}", saatKembali = kembali) { sela ->
        val berkas = f.berkas
        if (berkas == null) {
            val galat = f.galatMuat
            val salahKunci = galat?.startsWith("Kunci Admin salah") == true
            if (galat == null) Memuat() else Kosong(
                R.drawable.lucide_triangle_alert, "Formulir tidak bisa dibuka", galat, Modifier.padding(sela),
                if (salahKunci) "Periksa kunci Admin" else "Coba lagi",
            ) { if (salahKunci) Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) else f.coba++ }
            return@LayarReel
        }
        val video = f.ikut.filter { it.video }
        val gulir = rememberLazyListState()
        val penyeret = remember(f, gulir) {
            fun path(kunci: String) = kunci.removePrefix("nama-")
            Penyeret(gulir, { a, b -> b.startsWith("nama-") && f.sekelompok(path(a), path(b)) }, { a, b -> f.seretan = pindahkan(f.urutanKini, path(a), path(b)) }, f::simpanSeretan)
        }
        GulirSaatMenyeret(penyeret, with(LocalDensity.current) { 72.dp.toPx() })
        val baris = f.barisNama()
        LazyColumn(
            Modifier.fillMaxSize().imePadding(), state = gulir,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp + sela.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            f.catatan?.let { item("catatan") { Keterangan(it, salah = true) } }
            if (f.awal) item("awal") {
                Keterangan("Job ini belum diunduh. Formulir dipakai otomatis begitu unduhan selesai, jadi job tidak berhenti menunggu kamu. " + if (f.terintip) "Subtitle dipilih otomatis." else "Nama diberi nomor menurut urutan file, dan subtitle dipilih otomatis.")
                f.intip?.let { BagianIntip(f, it) }
            }
            if (f.mesinBuang && !f.awal && berkas.size > 1) item("berkas") { BagianBerkas(f) }
            item("batch") {
                IsianBatch(f.batch, f.cekBatch, "ID batch") { v -> f.ubah { f.batch = v } }
            }
            item("folder") {
                val nama = if (f.folder.isEmpty()) "File (paling atas)" else f.katalog?.folder?.get(f.folder)?.nama ?: "Memuat…"
                BarisKartu(nama, 0, 1, keterangan = "Folder tujuan", ikon = R.drawable.lucide_folder) { f.pilihFolder = true }
                f.galatKatalog?.let {
                    Keterangan("Daftar folder dan label gagal dimuat: $it", salah = true)
                    TextButton({ f.coba++ }) { Text("Muat lagi") }
                }
            }
            item("dim") {
                JudulBagian("Jenis")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (d in DIMENSI) Chip(d, f.dim == d) { f.ubah { f.dim = d }; f.contoh = emptyMap() }
                }
            }
            f.kecepatanIkut?.let { info ->
                item("kecepatan") { PilihanKecepatan(f, info) }
            }
            if (f.awal && !f.terintip || f.campuran) item("kelompokkan") { PilihanKelompok(f) }
            item("dasar") {
                OutlinedTextField(
                    f.dasar, { v -> f.ubah { f.dasar = v } }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (f.pisah && f.campuran) "Nama dasar video (kosong = nama asli)" else "Nama dasar (kosong = nama asli)") },
                )
                if (f.pisah) OutlinedTextField(
                    f.namaFoto, { v -> f.ubah { f.dasarFoto = v } }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                    label = { Text(if (!f.campuran) "Nama dasar foto, bila tercampur video" else "Nama dasar foto (kosong = nama asli)") },
                )
                val p = f.pratinjau
                f.galatNama?.let {
                    Keterangan(it, salah = true)
                    TextButton({ f.coba++ }) { Text("Coba lagi") }
                }
                if ((!f.awal || f.terintip) && f.galatNama == null && p?.untuk != f.permintaanNama) Keterangan("Menyiapkan pratinjau nama…")
                if (p != null && p.bentrok.isNotEmpty()) Keterangan("Ada nama yang sudah digunakan.", salah = true)
            }
            if (f.bisaPlaylist && !f.campuran) item("playlist") {
                BarisSaklar(
                    "Jadikan satu playlist", f.playlist && f.mesinPlaylist, 0, 1, aktif = f.mesinPlaylist,
                    keterangan = when {
                        !f.mesinPlaylist -> "Mesin VPS perlu diperbarui dulu. Tanpa itu, file tampil sendiri-sendiri di ReelOFF."
                        f.playlist -> "Nomor part mengikuti urutan nama di bawah"
                        else -> "File tampil sendiri-sendiri di ReelOFF"
                    },
                ) { nyala -> f.ubah { f.playlist = nyala } }
            }
            val p = f.pratinjau
            // Tanpa kelompok (satu jenis, atau tidak dipisah): satu daftar tanpa judul.
            if (baris.keys.any(f::bisaUrut)) item("cara-urut") {
                Keterangan("Seret pegangan di kanan untuk mengubah urutan, atau ketuk nama lalu isi nomornya.")
                if (f.urutan != null) TextButton({ f.ubah { f.urutan = null } }) { Text("Kembalikan urutan semula") }
            }
            for ((kelompok, isi) in baris) {
                val bisaUrut = f.bisaUrut(kelompok)
                if (kelompok.isNotEmpty()) item("kelompok-$kelompok") {
                    val bernama = p?.untuk?.let { JSONObject(it).optString(if (kelompok == "foto") "base_foto" else "base") }.orEmpty().isNotBlank()
                    JudulBagian(judulKelompok(kelompok, isi.size, bernama))
                }
                items(isi, key = { "nama-${it.path}" }) { (path, nama) ->
                    Row(if (bisaUrut) barisSeret(penyeret, "nama-$path") else Modifier, verticalAlignment = Alignment.CenterVertically) {
                      Column(Modifier.weight(1f).then(if (bisaUrut) Modifier.clickable { f.nomorUntuk = path } else Modifier).padding(horizontal = 4.dp)) {
                        Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                        Text(
                            "→ $nama", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
                            color = if (nama in p!!.bentrok) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                      }
                      if (bisaUrut) Pegangan(penyeret, "nama-$path", "Seret $path")
                    }
                }
            }
            item("judul-label") {
                JudulBagian("Label")
                Keterangan("Boleh kosong. Pisahkan dengan koma.")
            }
            items(JENIS_LABEL, key = { "label-${it.first}" }) { (jenis, judul) ->
                val isi = f.label[jenis].orEmpty()
                OutlinedTextField(isi, { v -> f.ubah { f.label = f.label + (jenis to v) } }, Modifier.fillMaxWidth(), label = { Text(judul) })
                val saran = saranLabel(f.katalog?.label?.get(jenis).orEmpty(), isi)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in saran.take(MAKS_SARAN)) SuggestionChip({ f.ubah { f.label = f.label + (jenis to sisipLabel(isi, s)) } }, { Text(s) })
                }
                if (saran.size > MAKS_SARAN) Keterangan("${saran.size - MAKS_SARAN} lagi. Ketik untuk mempersempit.")
            }
            if (video.isNotEmpty() && !f.awal) item("judul-video") { JudulBagian("Video dan subtitle") }
            if (!f.awal) items(video, key = { "video-${it.path}" }) { v -> KartuVideo(f, v) }
            if (f.awal) item("sandi") {
                JudulBagian("Sandi arsip")
                OutlinedTextField(
                    f.sandi, { f.sandi = it; f.galat = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Sandi (kosongkan bila tidak ada)") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
            item("kirim") {
                val kurang = f.kurang()
                f.galat?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TombolKunci(f.galat)
                if (kurang != null) Keterangan(kurang)
                Button(f::kirim, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !f.sibuk && kurang == null) {
                    Text(if (f.sibuk) "Menyimpan…" else if (f.awal) "Simpan formulir" else "Mulai olah")
                }
            }
        }
    }

    f.nomorUntuk?.let { path ->
        val isi = f.barisNama().values.firstOrNull { k -> k.any { it.path == path } }.orEmpty()
        DialogTeks(
            "Pindah ke nomor berapa?", awal = "${isi.indexOfFirst { it.path == path } + 1}", label = "Nomor 1 sampai ${isi.size}", tombol = "Pindahkan",
            periksa = { if (it.trim().toIntOrNull() in 1..isi.size) null else "Isi angka 1 sampai ${isi.size}" }, saatTutup = { f.nomorUntuk = null },
        ) {
            f.nomorUntuk = null
            f.keNomor(path, it.trim().toInt())
        }
    }
    if (f.pilihBerkas) Lembar("File yang diolah", { f.pilihBerkas = false }) { PilihBerkas(f) }
    if (f.pilihFolder) Lembar("Simpan ke folder", { f.pilihFolder = false }) {
        val pohon = (f.katalog ?: Katalog(emptyMap(), emptyMap())).pohon()
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(pohon, key = { it.first.id }) { (folder, dalam) ->
                TextButton(
                    { f.ubah { f.folder = folder.id }; f.pilihFolder = false },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        (if (folder.id == f.folder) "✓ " else "") + folder.nama,
                        Modifier.fillMaxWidth().padding(start = (minOf(dalam, 6) * 16).dp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun BagianBerkas(f: KeadaanFormulir) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val semua = f.berkas.orEmpty().size
    BarisKartu(
        if (f.buang.isEmpty()) "$semua file diolah" else "${f.ikut.size} dari $semua file diolah", 0, 1,
        keterangan = if (f.buang.isEmpty()) "Ketuk untuk membuang file yang tidak perlu" else "${f.buang.size} file dibuang · ketuk untuk mengubah", ikon = R.drawable.lucide_list_checks,
    ) { f.pilihBerkas = true }
    val kembar = f.masihKembar
    if (kembar.isNotEmpty()) {
        Keterangan("${kembar.sumOf { it.size }} file isinya sama" + if (kembar.size > 1) ", dalam ${kembar.size} kelompok." else ".")
        TextButton(f::sisakanSatu) { Text(if (kembar.size > 1) "Sisakan satu dari tiap kelompok" else "Sisakan satu saja") }
    }
}

@Composable
private fun PilihBerkas(f: KeadaanFormulir) {
    val semua = f.berkas.orEmpty()
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        item("cara") {
            Keterangan("Yang tidak dicentang tidak diolah, dan dihapus dari VPS begitu formulir dikirim. Sumber aslinya tidak tersentuh.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ f.ubah { f.buang = emptySet() } }) { Text("Centang semua") }
                TextButton({ f.ubah { f.buang = semua.map { it.path }.toSet() } }) { Text("Kosongkan") }
                if (f.masihKembar.isNotEmpty()) TextButton(f::sisakanSatu) { Text("Sisakan satu yang kembar") }
            }
        }
        items(semua, key = { it.path }) { b ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 56.dp).toggleable(b.path !in f.buang, role = Role.Checkbox) { ya -> f.ubah { f.buang = if (ya) f.buang - b.path else f.buang + b.path } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(b.path !in f.buang, null, Modifier.padding(end = 12.dp))
                        Column {
                            Text(b.path, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                            if (b.ringkas.isNotEmpty()) Text(b.ringkas, style = MaterialTheme.typography.bodySmall, color = if (b.kembar > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (b.video) IconButton({ f.lihatContoh(b.path) }, enabled = f.contoh[b.path]?.sibuk != true) { Ikon(R.drawable.lucide_eye, "Lihat contoh ${b.path}") }
                }
                val c = f.contoh[b.path]
                if (c?.sibuk == true) LinearProgressIndicator(Modifier.fillMaxWidth())
                c?.gambar?.let { Image(it, "Contoh frame ${b.path}", Modifier.fillMaxWidth().padding(bottom = 8.dp).aspectRatio(it.width.toFloat() / it.height)) }
                c?.galat?.let { Keterangan(it, salah = true) }
            }
        }
    }
}

@Composable
private fun BagianIntip(f: KeadaanFormulir, i: Intip) = Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val cakupan = rememberCoroutineScope()
    JudulBagian("Isi job")
    when {
        f.galatIntip != null -> Keterangan("Isi belum bisa dilihat: ${f.galatIntip}", salah = true)
        i.status != "selesai" -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Keterangan("Mengintip isi tanpa mengunduhnya. Formulir sudah bisa diisi sambil menunggu.")
            return@Column
        }
        i.lengkap -> Text(i.ringkas, style = MaterialTheme.typography.bodyLarge)
        else -> {
            if (i.berkas.isNotEmpty()) Text("Yang terlihat: ${i.ringkas}", style = MaterialTheme.typography.bodyLarge)
            i.berkas.take(5).forEach { Keterangan(it.path) }
            if (i.berkas.size > 5) Keterangan("dan ${i.berkas.size - 5} file lain")
        }
    }
    if (f.galatIntip == null) i.catatan.take(3).forEach { Keterangan(it, salah = !i.lengkap) }
    if (!i.lengkap || f.galatIntip != null) Keterangan("Formulir tetap bisa disimpan. Nama lalu mengikuti urutan file setelah diunduh.")
    TextButton({ cakupan.launch { f.muatIntip(ulang = true) } }) { Text("Intip lagi") }
}

/** "Foto: 1 album, 15 gambar". Kelompok berisi satu file atau tanpa nama dasar tidak dijadikan playlist. */
fun judulKelompok(kelompok: String, jumlah: Int, bernama: Boolean): String {
    val foto = kelompok == "foto"
    val jenis = if (foto) "Foto" else "Video"
    return when {
        jumlah == 1 -> "$jenis: 1 file, tampil sendiri"
        !bernama -> "$jenis: $jumlah file, tampil sendiri-sendiri"
        foto -> "$jenis: satu album, $jumlah gambar"
        else -> "$jenis: satu playlist, $jumlah file"
    }
}

@Composable
private fun PilihanKelompok(f: KeadaanFormulir) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    JudulBagian(if (!f.campuran) "Kelompokkan" else "Foto dan video tercampur")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Kelompokkan.entries.forEach { k -> Chip(k.teks, f.kelompokkan == k) { f.ubah { f.kelompokkan = k } } }
    }
    Keterangan(
        when (f.kelompokkan) {
            Kelompokkan.JANGAN -> "File tampil sendiri-sendiri di ReelOFF."
            Kelompokkan.CAMPUR -> if (f.dasar.isBlank()) "Isi nama dasar supaya jadi playlist." else "Semua file jadi satu Daftar Putar, urut nama di bawah."
            Kelompokkan.PISAH -> if (!f.campuran && f.dasar.isNotBlank()) "Bila tercampur, foto jadi satu album dan video jadi satu Daftar Putar. Bila satu jenis, semuanya jadi satu." else if (f.dasar.isBlank() && f.namaFoto.isBlank()) "Isi nama dasar supaya jadi album dan playlist." else "Foto jadi satu album, video jadi satu Daftar Putar."
        },
    )
    if (f.pisah && f.ikut.any { !it.video && it.kelompok == "video" }) Keterangan("GIF dan WebP bergerak ikut kelompok video, karena album hanya untuk gambar diam.")
}

@Composable
private fun PilihanKecepatan(f: KeadaanFormulir, info: Kecepatan) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    JudulBagian("Kecepatan encode")
    val preset = info.preset[f.dim]
    val dipakai = f.kecepatan ?: preset
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        info.pilihan.forEach { n -> Chip(if (n == info.pilihan.min()) "$n (bawaan)" else "$n (lebih cepat)", dipakai == n) { f.ubah { f.kecepatan = n } } }
        // Preset buatan sendiri boleh memakai angka lain.
        if (preset != null && preset !in info.pilihan) Chip("$preset (preset)", f.kecepatan == null) { f.ubah { f.kecepatan = null } }
    }
    val lama = info.detik[f.dim]?.get(dipakai)
    when {
        f.awal -> {}
        f.dim.isEmpty() -> Keterangan("Pilih jenis dulu untuk melihat perkiraan lamanya.")
        lama == 0L -> Keterangan("Video ini sudah AV1, jadi disalin tanpa encode.")
        lama != null -> Keterangan("Perkiraan encode ${teksLama(lama)}" + if (info.terukur[f.dim] == true) "." else ". Masih kasar, lebih tepat setelah satu video ${f.dim} selesai.")
    }
    info.saran(f.dim, f.kecepatan)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
}

@Composable
private fun KartuVideo(f: KeadaanFormulir, v: BerkasForm) = Kartu {
    Text(v.path, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
    if (v.subs.isEmpty()) Keterangan("Tanpa subtitle") else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Chip("Otomatis", v.path !in f.subs) { f.pilihTrack(v.path, null) }
        v.subs.forEachIndexed { n, t -> Chip("$n: $t", f.subs[v.path] == n) { f.pilihTrack(v.path, n) } }
    }
    val c = f.contoh[v.path]
    OutlinedButton({ f.lihatContoh(v.path) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = c?.sibuk != true) {
        Text(if (c?.sibuk == true) "Membuat contoh…" else "Lihat contoh frame")
    }
    c?.gambar?.let { Image(it, "Contoh frame ${v.path}", Modifier.fillMaxWidth().aspectRatio(it.width.toFloat() / it.height)) }
    if (!c?.fontTerbuka.isNullOrEmpty()) Keterangan("Font tidak ikut di MKV, diambil dari Google Fonts: ${c.fontTerbuka.joinToString()}")
    if (!c?.fontHilang.isNullOrEmpty()) Keterangan("Font tidak ada di MKV maupun Google Fonts, diganti Noto Sans: ${c.fontHilang.joinToString()}", salah = true)
    c?.galat?.let { Keterangan(it, salah = true) }
}
