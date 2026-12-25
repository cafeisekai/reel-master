package io.github.cafeisekai.reelmaster.remoter

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.Memuat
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

data class BerkasForm(val path: String, val video: Boolean, val subs: List<String>)
data class Pratinjau(val dasar: String, val berkas: List<Pair<String, String>>, val bentrok: List<String>)
data class Contoh(val sibuk: Boolean = false, val gambar: ImageBitmap? = null, val fontHilang: List<String> = emptyList(), val galat: String? = null)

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
    /** Mesin VPS lama belum mengenal isian ini. */
    var mesinPlaylist by mutableStateOf(false)
    val bisaPlaylist get() = (berkas?.size ?: 0) > 1 && dasar.isNotBlank()

    var pratinjau by mutableStateOf<Pratinjau?>(null)
    var galatNama by mutableStateOf<String?>(null)
    var contoh by mutableStateOf(emptyMap<String, Contoh>())
    var sibuk by mutableStateOf(false)
    var galat by mutableStateOf<String?>(null)
    var coba by mutableIntStateOf(0)
    var pilihFolder by mutableStateOf(false)

    private fun jelaskan(e: IOException) =
        if (e is GalatServer && e.kode == 409) "Job ini tidak lagi menunggu formulir, mungkin sudah diisi dari tempat lain atau dibatalkan. Kembali ke antrean."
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
                kecepatan = simpan.optInt("kecepatan").takeIf { it > 0 }
                subs = simpan.optJSONObject("subs")?.let { o -> o.keys().asSequence().associateWith { o.getInt(it) } }.orEmpty()
            }
            mesinPlaylist = r.optBoolean("playlist")
            infoKecepatan = Kecepatan.baca(r.optJSONObject("kecepatan"))
            berkas = r.optJSONArray("files").objek().map {
                BerkasForm(it.getString("path"), it.optString("kind") == "video", it.optJSONArray("subs").teks())
            }
        } catch (e: IOException) {
            galatMuat = jelaskan(e)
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

    suspend fun muatNama() {
        val untuk = dasar
        galatNama = null
        if (pratinjau?.dasar == untuk) return
        delay(if (pratinjau == null) 0 else 700)
        try {
            val r = Reel.jaringan.vps("/api/jobs/$id/names", JSONObject().put("base", untuk))
            pratinjau = Pratinjau(untuk, r.optJSONArray("files").objek().map { it.getString("path") to it.getString("name") }, r.optJSONArray("clash").teks())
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
                .put("kecepatan", kecepatan ?: 0),
        )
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
                Contoh(gambar = gambar, fontHilang = r.optJSONArray("missing_fonts").teks(), galat = if (gambar == null) "Gambar contoh rusak" else null)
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
            b.isEmpty() -> "Isi ID batch"
            cekBatch?.first != b -> "Menunggu pemeriksaan ID batch"
            cekBatch?.second != null -> cekBatch?.second
            dim.isEmpty() -> "Pilih jenis 2D, 3D, atau Real"
            pratinjau?.dasar != dasar -> "Menunggu pratinjau nama"
            pratinjau!!.bentrok.isNotEmpty() -> "Ganti nama dasar, ada nama yang sudah digunakan"
            else -> null
        }
    }

    fun badan(): JSONObject = JSONObject()
        .put("batch", batch.trim()).put("folder_id", folder).put("dim", dim).put("base", dasar)
        .put("labels", JSONArray(labelDari(label).map { JSONObject().put("type", it.first).put("name", it.second) }))
        .put("subs", JSONObject(subs))
        .apply { if (mesinPlaylist && bisaPlaylist) put("playlist", playlist) }
        .apply { kecepatan?.takeIf { it in infoKecepatan?.pilihan.orEmpty() }?.let { put("kecepatan", it) } }

    fun kirim() {
        if (sibuk || kurang() != null) return
        sibuk = true
        galat = null
        Reel.lingkup.launch {
            try {
                Reel.jaringan.vps("/api/jobs/$id/form", badan())
                SimpananIsian.hapus(id)
                if (KeadaanRemoter.tampil == Tampil.Formulir(id)) KeadaanRemoter.tampil = Tampil.Daftar
                KeadaanRemoter.formulir = null
                KeadaanRemoter.beriTahu("Formulir job #$id terkirim.")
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

/** Saran dari label yang sudah ada, mengikuti ketikan terakhir. */
fun saranLabel(semua: List<String>, isi: String): List<String> {
    val bagian = isi.split(',').map { it.trim() }
    val dipakai = bagian.dropLast(1).map { it.lowercase() }.toSet()
    return semua.filter { it.lowercase() !in dipakai && it.contains(bagian.last(), true) && !it.equals(bagian.last(), true) }.take(12)
}

@Composable
internal fun LayarFormulir(f: KeadaanFormulir) {
    LayarPenuh()
    val kembali = { KeadaanRemoter.tampil = Tampil.Daftar }
    BackHandler(onBack = kembali)
    LaunchedEffect(f, f.coba) { f.muat() }
    LaunchedEffect(f, f.coba) { f.muatFolder() }
    if (f.berkas != null) LaunchedEffect(f, f.dasar, f.coba) { f.muatNama() }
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
        val video = berkas.filter { it.video }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp + sela.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
            f.infoKecepatan?.let { info ->
                item("kecepatan") { PilihanKecepatan(f, info) }
            }
            item("dasar") {
                OutlinedTextField(
                    f.dasar, { v -> f.ubah { f.dasar = v } }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Nama dasar (kosong = nama asli)") },
                )
                val p = f.pratinjau
                f.galatNama?.let {
                    Keterangan(it, salah = true)
                    TextButton({ f.coba++ }) { Text("Coba lagi") }
                }
                if (f.galatNama == null && p?.dasar != f.dasar) Keterangan("Menyiapkan pratinjau nama…")
                if (p != null && p.bentrok.isNotEmpty()) Keterangan("Ada nama yang sudah digunakan.", salah = true)
            }
            if (f.bisaPlaylist) item("playlist") {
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
            if (p != null) items(p.berkas, key = { "nama-${it.first}" }) { (path, nama) ->
                Column(Modifier.padding(horizontal = 4.dp)) {
                    Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                    Text(
                        "→ $nama", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
                        color = if (nama in p.bentrok) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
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
                if (saran.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(saran, key = { it }) { s ->
                        SuggestionChip({ f.ubah { f.label = f.label + (jenis to sisipLabel(isi, s)) } }, { Text(s) })
                    }
                }
            }
            if (video.isNotEmpty()) item("judul-video") { JudulBagian("Video dan subtitle") }
            items(video, key = { "video-${it.path}" }) { v -> KartuVideo(f, v) }
            item("kirim") {
                val kurang = f.kurang()
                f.galat?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TombolKunci(f.galat)
                if (kurang != null) Keterangan(kurang)
                Button(f::kirim, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !f.sibuk && kurang == null) {
                    Text(if (f.sibuk) "Menyimpan…" else "Mulai olah")
                }
            }
        }
    }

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
    if (!c?.fontHilang.isNullOrEmpty()) Keterangan("Font tidak ada, diganti Noto: ${c.fontHilang.joinToString()}", salah = true)
    c?.galat?.let { Keterangan(it, salah = true) }
}
