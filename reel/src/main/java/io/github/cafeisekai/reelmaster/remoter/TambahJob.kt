package io.github.cafeisekai.reelmaster.remoter

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class PresetRingkas(val id: String, val nama: String)
data class IsiRemote(val nama: String, val folder: Boolean, val ukuran: Long)

internal val ALAT = listOf("otomatis", "aria2", "yt-dlp", "rclone")

/** Pilihan preset dan hardsub, dipakai tambah job dan kirim file. */
internal class KeadaanOpsi {
    var presets by mutableStateOf<List<PresetRingkas>?>(null)
    var preset by mutableStateOf<String?>(null)
    var hardsub by mutableStateOf<Boolean?>(null)

    /** Mesin VPS belum mengenal preset dan pilihan alat. */
    var mesinLama by mutableStateOf(false)
    var galat by mutableStateOf<String?>(null)
    var coba by mutableIntStateOf(0)

    suspend fun muat() {
        galat = null
        try {
            presets = Reel.jaringan.vps("/api/presets").optJSONArray("presets").objek().map { PresetRingkas(it.getString("id"), it.getString("nama")) }
            mesinLama = false
            if (presets!!.none { it.id == preset }) preset = null
        } catch (e: GalatServer) {
            if (e.mesinLama) {
                mesinLama = true
                preset = null
                hardsub = null
            } else galat = e.pesanPemakai()
        } catch (e: IOException) {
            galat = e.pesanPemakai()
        }
    }
}

/** Isi layar Tambah job dan penelusur rclone. */
internal class KeadaanTambah {
    var teks by mutableStateOf("")
    var perLink by mutableStateOf(false)
    var batch by mutableStateOf("")
    var cekBatch by mutableStateOf<Pair<String, String?>?>(null) // (id, salah)
    var alat by mutableStateOf("otomatis")
    val opsi = KeadaanOpsi()
    var sibuk by mutableStateOf(false)
    var galat by mutableStateOf<String?>(null)

    var remotes by mutableStateOf<List<Pair<String, String>>?>(null) // (nama, jenis)
    var rcloneAda by mutableStateOf(true)
    var remote by mutableStateOf<String?>(null)
    var jalur by mutableStateOf("")
    var isi by mutableStateOf<List<IsiRemote>?>(null)
    var dipilih by mutableStateOf(emptySet<String>())
    var galatRclone by mutableStateOf<String?>(null)
    var cobaRclone by mutableIntStateOf(0)
    /** Folder yang dinamai pemakai tetapi baru dibuat saat file pertama dikirim. */
    private var belumAda = emptySet<String>()

    /** Link dari menu Bagikan, ditambahkan di bawah yang sudah ada. */
    fun terima(link: List<String>) {
        galat = if (link.isEmpty()) "Tidak ada link di teks itu" else null
        tambahkan(link)
    }

    fun tambahkan(link: List<String>) {
        teks = uraikanLink(teks + "\n" + link.joinToString("\n")).joinToString("\n")
    }

    fun bersihkan() {
        teks = ""
        batch = ""
        cekBatch = null
        galat = null
        dipilih = emptySet()
    }

    fun badan(link: List<String>, batch: String?): JSONObject {
        val b = JSONObject().put("links", JSONArray(link)).put("batch", batch ?: JSONObject.NULL)
        if (!opsi.mesinLama) {
            b.put("alat", alat).put("preset", opsi.preset ?: JSONObject.NULL).put("hardsub", opsi.hardsub ?: JSONObject.NULL)
        }
        return b
    }

    /** Membuat job. Yang gagal tetap tinggal di isian, yang sudah jadi dibuang supaya tidak dobel. */
    fun kirim() {
        val link = uraikanLink(teks)
        if (link.isEmpty() || sibuk) return
        sibuk = true
        galat = null
        val terpisah = perLink && link.size > 1
        val id = batch.trim().takeIf { it.isNotEmpty() && !terpisah }
        val kelompok = if (terpisah) link.map { listOf(it) } else listOf(link)
        Reel.lingkup.launch {
            val jadi = mutableListOf<Int>()
            var sisa = link
            try {
                for (k in kelompok) {
                    jadi += Reel.jaringan.vps("/api/jobs", badan(k, id)).getInt("id")
                    sisa = sisa - k.toSet()
                    teks = sisa.joinToString("\n")
                }
                bersihkan()
                if (KeadaanRemoter.tampil == Tampil.Tambah) KeadaanRemoter.tampil = Tampil.Daftar
                KeadaanRemoter.beriTahu(if (jadi.size == 1) "Job #${jadi[0]} masuk antrean." else "${jadi.size} job masuk antrean.")
            } catch (e: IOException) {
                galat = if (jadi.isEmpty()) e.pesanPemakai()
                else "${jadi.size} job sudah dibuat, ${sisa.size} link belum: ${e.pesanPemakai()}"
            } finally {
                sibuk = false
            }
        }
    }

    suspend fun muatRemote() {
        galatRclone = null
        try {
            val r = Reel.jaringan.vps("/api/rclone")
            rcloneAda = r.optBoolean("ada", true)
            remotes = r.optJSONArray("remotes").objek().map { it.getString("nama") to it.optString("jenis") }
        } catch (e: IOException) {
            galatRclone = e.pesanPemakai()
        }
    }

    suspend fun telusuri() {
        val nama = remote ?: return
        val di = jalur
        isi = null
        galatRclone = null
        if (belumAda.any { "$nama:$di" == it || "$nama:$di".startsWith("$it/") }) {
            isi = emptyList()
            return
        }
        try {
            val r = Reel.jaringan.vps("/api/rclone/telusuri", JSONObject().put("nama", nama).put("jalur", di))
            isi = r.optJSONArray("isi").objek().map { IsiRemote(it.getString("nama"), it.optBoolean("folder"), it.optLong("ukuran")) }
        } catch (e: IOException) {
            galatRclone = e.pesanPemakai()
        }
    }

    fun linkRclone(nama: String?): String = "$remote:" + listOfNotNull(jalur.ifEmpty { null }, nama).joinToString("/")

    fun masuk(nama: String) {
        isi = null
        jalur = ""
        remote = nama
    }

    fun masukFolder(nama: String) {
        isi = null
        jalur = listOf(jalur, nama).filter { it.isNotEmpty() }.joinToString("/")
    }

    fun folderBaru(nama: String) {
        if (isi.orEmpty().none { it.folder && it.nama == nama }) belumAda = belumAda + linkRclone(nama)
        masukFolder(nama)
    }

    /** Naik satu tingkat; false bila sudah di daftar remote. */
    fun naik(): Boolean {
        if (remote == null) return false
        if (jalur.isEmpty()) remote = null else jalur = jalur.substringBeforeLast('/', "")
        isi = null
        galatRclone = null
        return true
    }
}

@Composable
internal fun Chip(teks: String, terpilih: Boolean, saatKlik: () -> Unit) =
    FilterChip(terpilih, saatKlik, { Text(teks) })

@Composable
internal fun Keterangan(teks: String, salah: Boolean = false, modifier: Modifier = Modifier) = Text(
    teks, modifier, style = MaterialTheme.typography.bodySmall,
    color = if (salah) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
internal fun PilihanPreset(o: KeadaanOpsi) {
    LaunchedEffect(o.coba) { o.muat() }
    if (o.mesinLama) return
    JudulBagian("Preset")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Chip("Bawaan", o.preset == null) { o.preset = null }
        for (p in o.presets.orEmpty()) Chip(p.nama, o.preset == p.id) { o.preset = p.id }
    }
    Keterangan("Bawaan memilih preset 2D, 3D, atau Real menurut jenis di formulir.")
    o.galat?.let {
        Keterangan("Daftar preset gagal dimuat: $it", salah = true)
        TextButton({ o.coba++ }) { Text("Muat lagi") }
    }
    JudulBagian("Hardsub")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Chip("Ikut preset", o.hardsub == null) { o.hardsub = null }
        Chip("Nyala", o.hardsub == true) { o.hardsub = true }
        Chip("Mati", o.hardsub == false) { o.hardsub = false }
    }
}

/** Bilah bawah disembunyikan selama layar penuh tampil. */
@Composable
internal fun LayarPenuh() = DisposableEffect(Unit) {
    Reel.kemudi.sembunyikanBilah = true
    onDispose { Reel.kemudi.sembunyikanBilah = false }
}

/**
 * Memeriksa ID batch ke server setelah berhenti mengetik. Dipasang di tingkat layar, bukan di dalam daftar,
 * supaya tidak batal saat isiannya digulir keluar layar.
 */
@Composable
internal fun PeriksaBatch(nilai: String, cek: Pair<String, String?>?, saatCek: (Pair<String, String?>) -> Unit) {
    val id = nilai.trim()
    LaunchedEffect(id) {
        if (id.isEmpty() || cek?.first == id) return@LaunchedEffect
        delay(700)
        val salah = try {
            val r = Reel.jaringan.vps("/api/batch/${Uri.encode(id)}")
            if (r.optBoolean("ok")) null else r.optString("error", "ID tidak bisa dipakai")
        } catch (e: IOException) {
            e.pesanPemakai()
        }
        saatCek(id to salah)
    }
}

/** Jalan keluar bila server menolak kunci. */
@Composable
internal fun TombolKunci(pesan: String?) {
    if (pesan?.startsWith("Kunci Admin salah") != true) return
    TextButton({ Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) }) { Text("Periksa kunci Admin") }
}

@Composable
internal fun IsianBatch(nilai: String, cek: Pair<String, String?>?, label: String, saatUbah: (String) -> Unit) {
    val id = nilai.trim()
    val hasil = cek?.takeIf { it.first == id }
    OutlinedTextField(
        nilai, saatUbah, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        isError = hasil?.second != null,
        supportingText = if (id.isEmpty()) null else {
            { Text(if (hasil == null) "Mengecek…" else hasil.second ?: "ID bisa dipakai") }
        },
    )
}

@Composable
internal fun LayarTambah(k: KeadaanTambah) {
    LayarPenuh()
    val izin = mintaIzinNotifikasi()
    val kembali = { KeadaanRemoter.tampil = Tampil.Daftar }
    BackHandler(onBack = kembali)
    val link = uraikanLink(k.teks)
    val terpisah = k.perLink && link.size > 1
    if (!terpisah) PeriksaBatch(k.batch, k.cekBatch) { k.cekBatch = it }

    LayarReel("Tambah job", saatKembali = kembali, pesan = { SnackbarHost(KeadaanRemoter.pesan) }) { sela ->
        if (Reel.jaringan.kunci() == null) {
            Kosong(
                R.drawable.lucide_key_round, "Kunci Admin belum diisi",
                if (link.isEmpty()) "Isi kunci Admin dulu sebelum menambah job." else "${link.size} link tetap tersimpan di sini sampai kunci diisi.",
                Modifier.padding(sela), "Isi kunci Admin",
            ) { Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) }
            return@LayarReel
        }
        KolomGulir(sela) {
            OutlinedTextField(
                k.teks, { k.teks = it; k.galat = null }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 10,
                label = { Text("Link, satu per baris") },
                supportingText = { Text(if (link.isEmpty()) "Belum ada link" else "${link.size} link") },
            )
            if (link.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Chip("Satu job bersama", !k.perLink) { k.perLink = false }
                Chip("Satu job per link", k.perLink) { k.perLink = true }
            }
            if (terpisah) Keterangan("ID batch diisi per job nanti di formulir.")
            else IsianBatch(k.batch, k.cekBatch, "ID batch (boleh kosong)") { k.batch = it }

            if (!k.opsi.mesinLama) {
                JudulBagian("Alat unduh")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (a in ALAT) Chip(if (a == "otomatis") "Otomatis" else a, k.alat == a) { k.alat = a }
                }
                if (k.alat == "rclone") OutlinedButton({ KeadaanRemoter.tampil = Tampil.Rclone }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Pilih dari remote rclone")
                }
            } else {
                Keterangan("Mesin VPS perlu diperbarui untuk memilih alat, preset, dan rclone. Menambah job tetap bisa.")
            }
            PilihanPreset(k.opsi)
            k.galat?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TombolKunci(k.galat)
            val batchSalah = !terpisah && k.batch.isNotBlank() && k.cekBatch?.takeIf { it.first == k.batch.trim() }?.second != null
            Button(
                { izin(); k.kirim() }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = !k.sibuk && link.isNotEmpty() && !batchSalah,
            ) { Text(if (k.sibuk) "Mengirim…" else if (terpisah) "Tambah ${link.size} job" else "Tambah ke antrean") }
        }
    }
}

@Composable
internal fun LayarRclone(k: KeadaanTambah, asal: Tampil = Tampil.Tambah) {
    LayarPenuh()
    val keTambah = { KeadaanRemoter.tampil = asal }
    val kembali = { if (!k.naik()) keTambah() }
    BackHandler(onBack = kembali)
    LaunchedEffect(k.cobaRclone) { if (k.remotes == null || k.cobaRclone > 0) k.muatRemote() }
    LaunchedEffect(k.remote, k.jalur, k.cobaRclone) { k.telusuri() }

    LayarReel(
        k.remote ?: "Remote rclone", saatKembali = kembali,
        keterangan = if (k.remote == null) null else "/" + k.jalur,
    ) { sela ->
        val galat = k.galatRclone
        val dasar = Modifier.padding(sela)
        Column(Modifier.fillMaxSize().then(dasar)) {
            TombolKunci(galat)
            // Isi daftar lazy disusun belakangan: pegang nilainya supaya tidak membaca keadaan yang sudah berganti.
            val remote = k.remote
            val remotes = k.remotes
            val isi = k.isi
            val isiTampil: List<Any>? = if (remote == null) remotes else isi
            when {
                galat != null -> Kosong(R.drawable.lucide_triangle_alert, "Gagal memuat", galat, Modifier.weight(1f), "Coba lagi") { k.cobaRclone++ }
                isiTampil == null -> Memuat(Modifier.weight(1f))
                remote == null && (!k.rcloneAda || remotes!!.isEmpty()) -> Kosong(
                    R.drawable.lucide_server_off, if (k.rcloneAda) "Belum ada remote" else "rclone belum terpasang di VPS",
                    "Atur rclone di Konfigurasi Remoter, lalu kembali ke sini.", Modifier.weight(1f), "Buka konfigurasi",
                ) { Reel.kemudi.bukaPengaturan(Halaman.REMOTER) }
                isiTampil.isEmpty() -> Kosong(R.drawable.lucide_folder_open, "Folder kosong", "Tidak ada apa-apa di sini.", Modifier.weight(1f))
                else -> LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    if (remote == null) {
                        val r = remotes!!
                        items(r.size, key = { r[it].first }) { i ->
                            BarisKartu(r[i].first, i, r.size, keterangan = r[i].second, ikon = R.drawable.lucide_server) {
                                k.masuk(r[i].first)
                            }
                        }
                    } else {
                        items(isi!!.size, key = { isi[it].nama + isi[it].folder }) { i ->
                            val x = isi[i]
                            val link = k.linkRclone(x.nama)
                            val pilih = { k.dipilih = if (link in k.dipilih) k.dipilih - link else k.dipilih + link }
                            BarisKartu(
                                x.nama, i, isi.size,
                                keterangan = if (x.folder) "Folder" else teksUkuran(x.ukuran),
                                ikon = if (x.folder) R.drawable.lucide_folder else R.drawable.lucide_file,
                                terpilih = link in k.dipilih,
                                belakang = { Checkbox(link in k.dipilih, { pilih() }) },
                            ) {
                                if (x.folder) k.masukFolder(x.nama) else pilih()
                            }
                        }
                    }
                }
            }
            if (k.remote != null || k.dipilih.isNotEmpty()) FlowRow(
                Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (k.remote != null) OutlinedButton({
                    k.tambahkan(listOf(k.linkRclone(null)))
                    k.dipilih = emptySet()
                    keTambah()
                }, Modifier.heightIn(min = 48.dp)) { Text("Pakai folder ini") }
                if (k.dipilih.isNotEmpty()) Button({
                    k.tambahkan(k.dipilih.toList())
                    k.dipilih = emptySet()
                    keTambah()
                }, Modifier.heightIn(min = 48.dp)) { Text("Tambahkan ${k.dipilih.size} link") }
            }
        }
    }
}
