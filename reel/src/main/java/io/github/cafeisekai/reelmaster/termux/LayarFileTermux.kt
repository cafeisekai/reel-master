package io.github.cafeisekai.reelmaster.termux

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksTanggal
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Aksi { BUKA, BAGIKAN, SIMPAN }

private fun punyaIzin(konteks: Context, pohon: String) =
    pohon.isNotEmpty() && konteks.contentResolver.persistedUriPermissions.any { it.isReadPermission && it.uri.toString() == pohon }

/** File Termux di tab File, lewat izin folder resmi (com.termux.documents). */
@Composable
fun LayarFileTermux(saatPilihLokasi: () -> Unit) {
    val konteks = LocalContext.current
    val k = KeadaanBerkas.satu
    val pohon = k.pohon.aliran.collectAsStateNilai()
    var boleh by remember(pohon) { mutableStateOf(punyaIzin(konteks, pohon)) }
    var salahFolder by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(pohon) {
        boleh = punyaIzin(konteks, pohon)
        onPauseOrDispose {}
    }
    val pilih = rememberLauncherForActivityResult(PilihPohonTermux()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        salahFolder = uri.authority != OTORITAS_TERMUX
        if (!salahFolder) {
            konteks.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            k.izin(uri)
            boleh = true
        }
    }
    if (!boleh) {
        LayarReel("File Termux", saatJudul = saatPilihLokasi) {
            val terpasang = termuxTerpasang(konteks)
            when {
                !terpasang -> Kosong(
                    R.drawable.lucide_folder_lock, "Termux belum terpasang", "Pasang Termux dari GitHub atau F-Droid untuk melihat filenya.",
                    tombol = "Unduh Termux",
                ) { bukaUnduhan(konteks) }
                else -> Kosong(
                    R.drawable.lucide_folder_lock,
                    if (salahFolder) "Itu bukan folder Termux" else "Belum ada izin",
                    "Pilih folder Termux sekali lalu ketuk \"Gunakan folder ini\", supaya file di dalamnya bisa dikelola.",
                    tombol = "Pilih folder Termux",
                ) { runCatching { pilih.launch(Unit) }.onFailure { k.pesan = "Pemilih folder tidak tersedia." } }
            }
        }
    } else {
        Penjelajah(k, remember(pohon) { BerkasTermux(konteks.contentResolver, Uri.parse(pohon)) }, saatPilihLokasi)
    }
}

/** ACTION_OPEN_DOCUMENT_TREE yang langsung membuka folder rumah Termux. */
private class PilihPohonTermux : androidx.activity.result.contract.ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit) = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(
        DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(OTORITAS_TERMUX, RUMAH_TERMUX),
    )

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.data.takeIf { resultCode == android.app.Activity.RESULT_OK }
}

private data class Isi(val folder: String, val daftar: List<Berkas>?, val galat: String? = null)

@Composable
private fun Penjelajah(k: KeadaanBerkas, akses: BerkasTermux, saatPilihLokasi: () -> Unit) {
    val konteks = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val folder = k.folder.ifEmpty { akses.akar }
    val tampilSembunyi = k.tampilSembunyi.aliran.collectAsStateNilai()
    var isi by remember { mutableStateOf(Isi("", null)) }
    var muatUlang by remember { mutableStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var pilihan by remember { mutableStateOf<Berkas?>(null) }
    var folderBaru by rememberSaveable { mutableStateOf(false) }
    var gantiNama by remember { mutableStateOf<Berkas?>(null) }
    var hapus by remember { mutableStateOf<Berkas?>(null) }
    var rahasia by remember { mutableStateOf<Pair<Berkas, Aksi>?>(null) }
    var disimpan by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(folder, k.versi, muatUlang) {
        if (isi.folder != folder) isi = Isi(folder, null)
        isi = try {
            Isi(folder, withContext(Dispatchers.IO) { akses.daftar(folder) })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Isi(folder, null, "Folder Termux tidak bisa dibaca. Buka Termux sebentar, lalu coba lagi.")
        }
    }
    LifecycleResumeEffect(Unit) {
        muatUlang++
        onPauseOrDispose {}
    }
    BackHandler(folder != akses.akar) { k.folder = folder.substringBeforeLast('/').takeIf { it.length > akses.akar.length }.orEmpty() }

    val simpan = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { tujuan ->
        val id = disimpan
        disimpan = null
        if (tujuan != null && id != null) k.kerjakan("Menyimpan ke HP") {
            withContext(Dispatchers.IO) { akses.simpanKe(id, tujuan) }
            "Tersimpan di HP."
        }
    }
    val ambil = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { daftar ->
        if (daftar.isNotEmpty()) k.kerjakan("Menyalin ke Termux") {
            withContext(Dispatchers.IO) { daftar.forEach { akses.masukkan(it, folder) } }
            "${daftar.size} file disalin ke Termux."
        }
    }

    fun lakukan(b: Berkas, aksi: Aksi) {
        if (aksi == Aksi.SIMPAN) {
            disimpan = b.id
            runCatching { simpan.launch(b.nama) }.onFailure { k.pesan = "Pemilih file tidak tersedia." }
            return
        }
        val uri = akses.uri(b.id)
        val jenis = if (b.jenis == "application/octet-stream" || b.jenis.isEmpty()) "*/*" else b.jenis
        val niat = if (aksi == Aksi.BUKA) Intent(Intent.ACTION_VIEW).setDataAndType(uri, jenis)
        else Intent(Intent.ACTION_SEND).setType(jenis).putExtra(Intent.EXTRA_STREAM, uri)
        niat.clipData = ClipData.newRawUri(b.nama, uri)
        niat.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { konteks.startActivity(Intent.createChooser(niat, b.nama).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { k.pesan = "Tidak ada aplikasi yang bisa membukanya." }
    }

    /** Berkas yang mungkin kunci tidak keluar dari Termux tanpa konfirmasi. */
    fun minta(b: Berkas, aksi: Aksi) {
        lingkup.launch {
            val curiga = tampakRahasia(b.id) || tampakRahasia(b.id, withContext(Dispatchers.IO) { akses.awalIsi(b.id) })
            if (curiga) rahasia = b to aksi else lakukan(b, aksi)
        }
    }

    val daftar = isi.daftar?.filter { tampilSembunyi || !it.tersembunyi }
    LayarReel(
        "File Termux",
        saatJudul = saatPilihLokasi,
        aksi = {
            TombolIkon(
                if (tampilSembunyi) R.drawable.lucide_eye else R.drawable.lucide_eye_off,
                if (tampilSembunyi) "Sembunyikan file tersembunyi" else "Tampilkan file tersembunyi",
            ) { k.tampilSembunyi.atur(!tampilSembunyi) }
            Box {
                TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu lainnya") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Masukkan file dari HP") }, {
                        menu = false
                        runCatching { ambil.launch(arrayOf("*/*")) }.onFailure { k.pesan = "Pemilih file tidak tersedia." }
                    })
                    DropdownMenuItem({ Text("Segarkan") }, {
                        menu = false
                        muatUlang++
                    })
                }
            }
        },
        bawahJudul = {
            Column {
                JalurFolder(akses.akar, folder) { k.folder = if (it == akses.akar) "" else it }
                if (k.sibuk != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("${k.sibuk}…", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        tombolApung = {
            FloatingActionButton({ folderBaru = true }) { Ikon(R.drawable.lucide_folder_plus, "Folder baru") }
        },
        pesan = {
            k.pesan?.let { teks ->
                Snackbar(Modifier.padding(12.dp), action = { TextButton({ k.pesan = null }) { Text("Tutup") } }) { Text(teks) }
            }
        },
    ) { sela ->
        when {
            isi.galat != null -> Kosong(R.drawable.lucide_circle_alert, "Tidak terbaca", isi.galat!!, tombol = "Coba lagi") { muatUlang++ }
            daftar == null -> Memuat()
            daftar.isEmpty() -> Kosong(R.drawable.lucide_folder_open, "Folder kosong", "Buat folder dengan tombol +, atau masukkan file dari menu titik tiga.")
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(sela),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(daftar, key = { _, b -> b.id }) { i, b ->
                    BarisKartu(
                        b.nama, i, daftar.size,
                        keterangan = listOfNotNull(
                            if (b.folder) "Folder" else teksUkuran(b.ukuran),
                            if (b.diubah > 0) teksTanggal(b.diubah / 1000) else null,
                        ).joinToString(" · "),
                        ikon = if (b.folder) R.drawable.lucide_folder else R.drawable.lucide_file,
                        belakang = { TombolIkon(R.drawable.lucide_ellipsis_vertical, "Aksi untuk ${b.nama}") { pilihan = b } },
                        saatTahan = { pilihan = b },
                    ) { if (b.folder) k.folder = b.id else pilihan = b }
                }
            }
        }
    }

    pilihan?.let { b ->
        Lembar(b.nama, saatTutup = { pilihan = null }) {
            val butir = buildList<Triple<Int, String, () -> Unit>> {
                if (!b.folder) {
                    add(Triple(R.drawable.lucide_external_link, "Buka dengan aplikasi lain") { minta(b, Aksi.BUKA) })
                    add(Triple(R.drawable.lucide_share_2, "Bagikan") { minta(b, Aksi.BAGIKAN) })
                    add(Triple(R.drawable.lucide_download, "Simpan ke HP") { minta(b, Aksi.SIMPAN) })
                }
                add(Triple(R.drawable.lucide_pencil, "Ganti nama") { gantiNama = b })
                add(Triple(R.drawable.lucide_trash_2, "Hapus") { hapus = b })
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                butir.forEachIndexed { i, (ikon, teks, kerja) ->
                    BarisKartu(teks, i, butir.size, depan = { Ikon(ikon, null) }) {
                        pilihan = null
                        kerja()
                    }
                }
            }
        }
    }
    if (folderBaru) DialogTeks(
        "Folder baru", tombol = "Buat",
        periksa = { periksaNama(it, isi.daftar.orEmpty().map(Berkas::nama)) },
        saatTutup = { folderBaru = false },
    ) { nama ->
        folderBaru = false
        k.kerjakan("Membuat folder") {
            withContext(Dispatchers.IO) { akses.folderBaru(folder, nama) }
            null
        }
    }
    gantiNama?.let { b ->
        DialogTeks(
            "Ganti nama", awal = b.nama,
            periksa = { baru -> periksaNama(baru, isi.daftar.orEmpty().map(Berkas::nama) - b.nama) },
            saatTutup = { gantiNama = null },
        ) { nama ->
            gantiNama = null
            if (nama != b.nama) k.kerjakan("Mengganti nama") {
                k.gantiNama(akses, b, nama)
                null
            }
        }
    }
    hapus?.let { b ->
        DialogYakin(
            "Hapus ${b.nama}?",
            if (b.folder) "Folder beserta seluruh isinya dihapus permanen dari Termux. Tidak ada tempat sampah."
            else "File dihapus permanen dari Termux. Tidak ada tempat sampah.",
            "Hapus", bahaya = true, saatTutup = { hapus = null },
        ) {
            hapus = null
            k.kerjakan("Menghapus") {
                k.hapus(akses, b)
                "${b.nama} dihapus."
            }
        }
    }
    rahasia?.let { (b, aksi) ->
        DialogYakin(
            "Ini tampak seperti berkas kunci",
            "${b.nama} bisa berisi kunci rahasia. Aplikasi lain yang menerimanya bisa membaca seluruh isinya.",
            when (aksi) {
                Aksi.BUKA -> "Tetap buka"
                Aksi.BAGIKAN -> "Tetap bagikan"
                Aksi.SIMPAN -> "Tetap simpan"
            },
            bahaya = true, saatTutup = { rahasia = null },
        ) {
            rahasia = null
            lakukan(b, aksi)
        }
    }
}

/** Jalur dari folder rumah, tiap bagian bisa diketuk. */
@Composable
private fun JalurFolder(akar: String, folder: String, saatPilih: (String) -> Unit) {
    val bagian = folder.removePrefix(akar).split('/').filter { it.isNotEmpty() }
    val jalur = listOf("home" to akar) + bagian.indices.map { bagian[it] to akar + "/" + bagian.take(it + 1).joinToString("/") }
    val gulir = rememberLazyListState()
    LaunchedEffect(folder) { gulir.scrollToItem(jalur.lastIndex) }
    LazyRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), state = gulir) {
        itemsIndexed(jalur, key = { _, j -> j.second }) { i, (nama, id) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) Ikon(R.drawable.lucide_chevron_right, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton({ saatPilih(id) }, Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)) {
                    Text(
                        nama, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (i == jalur.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
