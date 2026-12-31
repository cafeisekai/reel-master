package io.github.cafeisekai.reelmaster.remoter

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.browser.KeadaanBrowser
import io.github.cafeisekai.reelmaster.browser.LayarBrowser
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

internal sealed interface Tampil {
    data object Daftar : Tampil
    data object Tambah : Tampil
    data object Rclone : Tampil
    data class Formulir(val id: Int) : Tampil
    data object Kirim : Tampil
    data object Browser : Tampil
    data object Transfer : Tampil
    data object TambahTransfer : Tampil
    data object TujuanTransfer : Tampil
    /** Memilih file dari cloud lain sebagai sumber transfer. */
    data object SumberCloud : Tampil
}

/** Keadaan layar Remoter, bertahan saat pindah tab dan putar layar. */
internal object KeadaanRemoter {
    var tampil by mutableStateOf<Tampil>(Tampil.Daftar)
    var tambah = KeadaanTambah()
    var formulir: KeadaanFormulir? = null
    var kirim: KeadaanKirim? = null
    var transfer = KeadaanTransfer()

    /** Job yang daftar filenya terbuka. */
    var terbuka by mutableStateOf(emptySet<Int>())
    var sandiUntuk by mutableStateOf<Int?>(null)
    var batalJob by mutableStateOf<Job?>(null)
    var batalKirim by mutableStateOf<Kiriman?>(null)

    /** Job selesai yang akan disembunyikan sekaligus, dicatat saat dialog dibuka: yang selesai sesudahnya tidak ikut. */
    var sembunyi by mutableStateOf<List<Int>>(emptyList())

    /** Job yang perlu digulirkan ke layar. */
    var sorot by mutableStateOf<Int?>(null)
    var pesan = SnackbarHostState()

    fun beriTahu(teks: String) {
        Reel.lingkup.launch(Dispatchers.Main) {
            pesan.currentSnackbarData?.dismiss()
            pesan.showSnackbar(teks)
        }
    }

    /** Perintah ke VPS; tetap diselesaikan walau pemakai pindah tab. */
    fun perintah(jalur: String, badan: JSONObject = JSONObject()) {
        Reel.lingkup.launch {
            try {
                Reel.jaringan.vps(jalur, badan)
            } catch (e: IOException) {
                beriTahu(e.pesanPemakai())
            }
        }
    }

    /** Sembunyikan satu per satu, jadi mesin versi lama pun bisa. Satu yang gagal tidak menghentikan sisanya. */
    fun sembunyikan(ids: List<Int>, sebutan: String = "job") {
        Reel.lingkup.launch {
            var gagal = 0
            var sebab = ""
            for (id in ids) {
                try {
                    Reel.jaringan.vps("/api/jobs/$id/batal", JSONObject())
                } catch (e: GalatServer) {
                    if (e.kode != 404) { gagal++; sebab = e.pesanPemakai() } // 404 = sudah tidak ada di daftar
                } catch (e: IOException) {
                    gagal++
                    sebab = e.pesanPemakai()
                }
            }
            beriTahu(if (gagal == 0) "${ids.size} $sebutan selesai disembunyikan" else "$gagal dari ${ids.size} $sebutan belum disembunyikan. $sebab")
        }
    }

    /** Formulir yang dibuka dari browser kembali ke browser. */
    private var formulirDariBrowser = false

    fun tutupFormulir(teks: String? = null) {
        val browser = formulirDariBrowser
        tampil = if (browser) Tampil.Browser else Tampil.Daftar
        if (teks != null) if (browser) KeadaanBrowser.beriTahu(teks) else beriTahu(teks)
    }

    fun bukaFormulir(id: Int, dariBrowser: Boolean = false) {
        formulirDariBrowser = dariBrowser
        // Yang dibuka sebelum unduhan selesai dimuat ulang: isi job mungkin sudah diketahui.
        if (formulir?.id != id || formulir?.awal == true) formulir = KeadaanFormulir(id)
        tampil = Tampil.Formulir(id)
    }

    fun buka(job: Job) {
        Notifikasi.tutup(Reel.app, job.id)
        when (uraikan(job).aksi) {
            Aksi.FORMULIR -> bukaFormulir(job.id)
            Aksi.SANDI -> sandiUntuk = job.id
            null -> terbuka = if (job.id in terbuka) terbuka - job.id else terbuka + job.id
        }
    }

    fun kosongkan() {
        tampil = Tampil.Daftar
        tambah = KeadaanTambah()
        formulir = null
        kirim = null
        transfer = KeadaanTransfer()
        terbuka = emptySet()
        sandiUntuk = null
        batalJob = null
        batalKirim = null
        sembunyi = emptyList()
        sorot = null
        pesan = SnackbarHostState()
    }
}

/** Meminta izin notifikasi (Android 13+) saat pemakai memulai pekerjaan yang butuh kabar. */
@Composable
internal fun mintaIzinNotifikasi(): () -> Unit {
    val konteks = LocalContext.current
    val peminta = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(konteks, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) peminta.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
fun LayarRemoter() {
    LifecycleStartEffect(Unit) {
        PemantauJob.mulai()
        onStopOrDispose {}
    }
    val antrean by PemantauJob.antrean.collectAsStateWithLifecycle()

    // Permintaan dari bagian lain: dibaca, ditangani, lalu dikosongkan.
    val tambah = Reel.kemudi.mintaTambahJob
    LaunchedEffect(tambah) {
        if (tambah != null) {
            KeadaanRemoter.tambah.terima(tambah)
            KeadaanRemoter.tampil = Tampil.Tambah
            Reel.kemudi.mintaTambahJob = null
        }
    }
    val kirim = Reel.kemudi.mintaKirimFile
    LaunchedEffect(kirim) {
        if (kirim != null) {
            KeadaanRemoter.kirim = KeadaanKirim(kirim)
            KeadaanRemoter.tampil = Tampil.Kirim
            Reel.kemudi.mintaKirimFile = null
        }
    }
    val minta = Reel.kemudi.mintaBukaJob
    LaunchedEffect(minta, antrean) {
        val jobs = antrean.jobs
        // Daftar lama bisa belum memuat job itu: tunggu yang langsung dari server.
        if (minta != null && jobs != null) {
            val job = jobs.firstOrNull { it.id == minta }
            if (antrean.transfer.orEmpty().any { it.id == minta }) {
                Notifikasi.tutup(Reel.app, minta)
                KeadaanRemoter.tampil = Tampil.Transfer
                antrean.transfer?.firstOrNull { it.id == minta && uraikan(it).aksi != null }?.let(KeadaanRemoter::buka)
                Reel.kemudi.mintaBukaJob = null
            } else if (job != null) {
                KeadaanRemoter.tampil = Tampil.Daftar
                KeadaanRemoter.sorot = minta
                if (uraikan(job).aksi != null || job.id !in KeadaanRemoter.terbuka) KeadaanRemoter.buka(job)
                Reel.kemudi.mintaBukaJob = null
            } else if (antrean.sambungan == Sambungan.TERSAMBUNG) {
                KeadaanRemoter.tampil = Tampil.Daftar
                KeadaanRemoter.beriTahu("Job #$minta sudah tidak ada di antrean")
                Reel.kemudi.mintaBukaJob = null
            }
        }
    }

    when (val t = KeadaanRemoter.tampil) {
        Tampil.Daftar -> LayarDaftar(antrean)
        Tampil.Tambah -> LayarTambah(KeadaanRemoter.tambah)
        Tampil.Rclone -> LayarRclone(KeadaanRemoter.tambah)
        is Tampil.Formulir -> KeadaanRemoter.formulir?.let { LayarFormulir(it) }
        Tampil.Kirim -> KeadaanRemoter.kirim?.let { LayarKirim(it) }
        Tampil.Browser -> LayarBrowser { KeadaanRemoter.tampil = Tampil.Daftar }
        Tampil.Transfer -> LayarTransfer(antrean)
        Tampil.TambahTransfer -> LayarTambahTransfer(KeadaanRemoter.transfer)
        Tampil.TujuanTransfer -> LayarTujuan(KeadaanRemoter.transfer)
        Tampil.SumberCloud -> LayarRclone(KeadaanRemoter.transfer.sumber, Tampil.TambahTransfer)
    }
}

/** Isian sandi untuk job atau transfer yang dipilih di [KeadaanRemoter.sandiUntuk]. */
@Composable
internal fun DialogSandi(jobs: List<Job>?) {
    val id = KeadaanRemoter.sandiUntuk ?: return
    val note = jobs?.firstOrNull { it.id == id }?.note.orEmpty()
    DialogTeks(
        arsipBersandi(note)?.let { "Sandi $it" } ?: "Sandi arsip #$id", tombol = "Kirim sandi", rahasia = true,
        label = if ("(isi - " in note) "Sandi arsip, atau - untuk melewatinya" else "Sandi arsip",
        galat = if (note.startsWith("Sandi arsip belum cocok")) "Sandi yang sudah diisi belum cocok untuk arsip ini" else null, saatTutup = { KeadaanRemoter.sandiUntuk = null }) { sandi ->
        KeadaanRemoter.sandiUntuk = null
        KeadaanRemoter.perintah("/api/jobs/$id/sandi", JSONObject().put("password", sandi))
    }
}

@Composable
private fun LayarDaftar(antrean: Antrean) {
    val kiriman by remember { AntreanKirim.aliran() }.collectAsStateWithLifecycle()
    val berjalan by AntreanKirim.berjalan.collectAsStateWithLifecycle()
    val jobBaru by AntreanKirim.jobBaru.collectAsStateWithLifecycle()
    var menuTambah by remember { mutableStateOf(false) }
    var menuLain by remember { mutableStateOf(false) }
    val gulir = rememberLazyListState()

    val pilihFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uri: List<Uri> ->
        if (uri.isNotEmpty()) Reel.kemudi.kirimFile(uri)
    }
    val siap = antrean.sambungan != Sambungan.TANPA_KUNCI && antrean.sambungan != Sambungan.KUNCI_SALAH

    LaunchedEffect(jobBaru) {
        jobBaru?.let {
            KeadaanRemoter.sorot = it
            KeadaanRemoter.terbuka += it
            AntreanKirim.jobBaru.value = null
        }
    }

    val kelompokJob = kelompokkan(antrean.jobs.orEmpty())
    // Urutan baris harus sama dengan isi LazyColumn di bawah, untuk menggulir ke job tertentu.
    val kunciBaris = buildList {
        if (kiriman.isNotEmpty()) {
            add("judul-kirim")
            kiriman.forEach { add("kirim-${it.kode}") }
        }
        for (k in Kelompok.entries) {
            val isi = kelompokJob[k] ?: continue
            add("judul-${k.name}")
            for (j in isi) {
                add("job-${j.id}")
                if (j.id in KeadaanRemoter.terbuka) j.files.forEachIndexed { i, _ -> add("file-${j.id}-$i") }
            }
        }
    }
    val sorot = KeadaanRemoter.sorot
    LaunchedEffect(sorot, kunciBaris.size) {
        val i = kunciBaris.indexOf("job-$sorot")
        if (i >= 0) {
            gulir.scrollToItem(i)
            KeadaanRemoter.sorot = null
        }
    }

    // Kiriman baru muncul di atas posisi gulir: naik supaya kelihatan.
    var jumlahKirim by remember { mutableIntStateOf(kiriman.size) }
    LaunchedEffect(kiriman.size) {
        if (kiriman.size > jumlahKirim) gulir.scrollToItem(0)
        jumlahKirim = kiriman.size
    }

    var kini by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Catatan berhenti berubah saat unduhan macet: kecepatan lama harus hilang sendiri.
    LaunchedEffect(antrean.laju.isNotEmpty()) {
        while (true) {
            kini = System.currentTimeMillis()
            if (antrean.laju.isEmpty()) break
            delay(5_000)
        }
    }

    LayarReel(
        "Remoter",
        pesan = { SnackbarHost(KeadaanRemoter.pesan) },
        aksi = {
            // Titik: ada transfer yang berjalan.
            TombolIkon(R.drawable.lucide_cloud_upload, "Cloud Transfer", titik = antrean.transfer.orEmpty().any(::aktif)) { KeadaanRemoter.tampil = Tampil.Transfer }
            TombolIkon(R.drawable.lucide_globe, "Browser") { KeadaanRemoter.tampil = Tampil.Browser }
            Box {
                TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu Remoter") { menuLain = true }
                DropdownMenu(menuLain, { menuLain = false }) {
                    val selesai = kelompokJob[Kelompok.SELESAI].orEmpty().map { it.id }
                    DropdownMenuItem(
                        { Text("Sembunyikan semua yang selesai" + if (selesai.isEmpty()) "" else " (${selesai.size})") },
                        { menuLain = false; KeadaanRemoter.sembunyi = selesai }, enabled = siap && selesai.isNotEmpty(),
                    )
                    DropdownMenuItem({ Text("Akun Internet Archive") }, { menuLain = false; Reel.kemudi.bukaPengaturan(Halaman.AKUN_IA) })
                    DropdownMenuItem({ Text("Konfigurasi Remoter") }, { menuLain = false; Reel.kemudi.bukaPengaturan(Halaman.REMOTER) })
                }
            }
        },
        tombolApung = {
            if (siap) Box {
                FloatingActionButton({ menuTambah = true }) { Ikon(R.drawable.lucide_plus, "Tambah") }
                DropdownMenu(menuTambah, { menuTambah = false }) {
                    DropdownMenuItem(
                        { Text("Tambah link") }, { menuTambah = false; KeadaanRemoter.tampil = Tampil.Tambah },
                        leadingIcon = { Ikon(R.drawable.lucide_link, null) },
                    )
                    DropdownMenuItem(
                        { Text("Kirim file dari HP") }, { menuTambah = false; pilihFile.launch(arrayOf("*/*")) },
                        leadingIcon = { Ikon(R.drawable.lucide_upload, null) },
                    )
                }
            }
        },
    ) { sela ->
        when {
            antrean.sambungan == Sambungan.TANPA_KUNCI -> Kosong(
                R.drawable.lucide_key_round, "Kunci Admin belum diisi", "Antrean di VPS baru bisa dilihat setelah kunci Admin disimpan di HP ini.",
                Modifier.padding(sela), "Isi kunci Admin",
            ) { Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) }

            antrean.sambungan == Sambungan.KUNCI_SALAH -> Kosong(
                R.drawable.lucide_key_round, "Kunci Admin salah", "VPS menolak kunci ini. Ganti di Pengaturan, lalu daftar tersambung lagi.",
                Modifier.padding(sela), "Periksa kunci Admin",
            ) { Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) }

            antrean.jobs == null && kiriman.isEmpty() ->
                if (antrean.sambungan == Sambungan.TERPUTUS) Kosong(
                    R.drawable.lucide_wifi_off, "Terputus, menyambung lagi", "VPS belum terjangkau. Periksa internet; dicoba lagi otomatis.", Modifier.padding(sela),
                ) else Memuat()

            antrean.jobs?.isEmpty() == true && kiriman.isEmpty() && antrean.sambungan == Sambungan.TERSAMBUNG -> Kosong(
                R.drawable.lucide_list_checks, "Antrean kosong", "Tempel link atau kirim file dari HP untuk membuat job.",
                Modifier.padding(sela), "Tambah job",
            ) { KeadaanRemoter.tampil = Tampil.Tambah }

            else -> Column(Modifier.fillMaxSize()) {
              // Di luar daftar supaya terlihat di posisi gulir mana pun.
              if (antrean.sambungan != Sambungan.TERSAMBUNG) Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                  PitaSambungan(if (antrean.sambungan == Sambungan.TERPUTUS) "Terputus, menyambung lagi" else "Menyambung ke VPS…")
              }
              LazyColumn(
                Modifier.fillMaxWidth().weight(1f), state = gulir,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp + sela.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (kiriman.isNotEmpty()) {
                    item("judul-kirim") { JudulBagian("Kiriman dari HP") }
                    items(kiriman, key = { "kirim-${it.kode}" }) { k -> KartuKiriman(k, berjalan?.takeIf { it.first == k.kode }?.second) }
                }
                for (k in Kelompok.entries) {
                    val isi = kelompokJob[k] ?: continue
                    item("judul-${k.name}") { JudulBagian("${k.judul} (${isi.size})") }
                    for (j in isi) {
                        item("job-${j.id}") {
                            val laju = antrean.laju[j.id]?.takeIf { kini - antrean.waktu < 20_000 }
                            KartuJob(j, laju)
                        }
                        if (j.id in KeadaanRemoter.terbuka) {
                            items(j.files.size, key = { "file-${j.id}-$it" }) { BarisFile(j.files[it]) }
                        }
                    }
                }
              }
            }
        }
    }

    KeadaanRemoter.batalJob?.let { job ->
        val selesai = job.stage == "selesai"
        DialogYakin(
            if (selesai) "Sembunyikan job #${job.id}?" else "Batalkan job #${job.id}?",
            if (selesai) "Hanya hilang dari daftar. File yang sudah terupload tetap ada."
            else "File kerja di VPS dibuang. File yang sudah terupload tidak ikut terhapus." +
                if (job.src.any { it.startsWith("unggah:") }) " Kiriman dari HP ini harus dikirim ulang bila masih dibutuhkan." else "",
            if (selesai) "Sembunyikan" else "Batalkan job", bahaya = !selesai,
            saatTutup = { KeadaanRemoter.batalJob = null },
        ) {
            KeadaanRemoter.batalJob = null
            KeadaanRemoter.perintah("/api/jobs/${job.id}/batal")
        }
    }
    KeadaanRemoter.sembunyi.takeIf { it.isNotEmpty() }?.let { ids ->
        DialogYakin(
            "Sembunyikan ${ids.size} job selesai?", "Hanya hilang dari daftar. File yang sudah terupload tetap ada.",
            "Sembunyikan", bahaya = false, saatTutup = { KeadaanRemoter.sembunyi = emptyList() },
        ) {
            KeadaanRemoter.sembunyi = emptyList()
            KeadaanRemoter.sembunyikan(ids)
        }
    }
    KeadaanRemoter.batalKirim?.let { k ->
        DialogYakin(
            "Batalkan kiriman?", "${AntreanKirim.ringkas(k)} berhenti dikirim dan bagian yang sudah sampai di VPS dibuang. File di HP tetap ada.",
            "Batalkan kiriman", bahaya = true, saatTutup = { KeadaanRemoter.batalKirim = null },
        ) {
            KeadaanRemoter.batalKirim = null
            AntreanKirim.batal(k.kode)
        }
    }
    DialogSandi(antrean.jobs)
    BackHandler(menuTambah || menuLain) { menuTambah = false; menuLain = false }
}

@Composable
internal fun PitaSambungan(teks: String) = Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Ikon(R.drawable.lucide_wifi_off, null, Modifier.size(20.dp))
        Text(teks, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun Bingkai(sorot: Boolean = false, saatKlik: (() -> Unit)? = null, isi: @Composable () -> Unit) {
    val bentuk = RoundedCornerShape(20.dp)
    val warna = MaterialTheme.colorScheme.surfaceContainerHigh
    val tepi = if (sorot) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    val dalam: @Composable () -> Unit = {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { isi() }
    }
    if (saatKlik == null) Surface(Modifier.fillMaxWidth(), bentuk, warna, border = tepi, content = dalam)
    else Surface(saatKlik, Modifier.fillMaxWidth(), shape = bentuk, color = warna, border = tepi, content = dalam)
}

@Composable
internal fun Redup(teks: String, barisMaks: Int = 4) = Text(
    teks, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = barisMaks, overflow = TextOverflow.Ellipsis,
)

private fun keteranganOpsi(job: Job) = listOfNotNull(
    job.alat.takeIf { it != "otomatis" }?.let { "Alat $it" },
    job.preset?.let { "Preset $it" },
    job.hardsub?.let { if (it) "Hardsub nyala" else "Hardsub mati" },
).joinToString(" · ")

@Composable
private fun KartuJob(job: Job, laju: Long?) {
    val u = uraikan(job)
    val bagian = kemajuan(job)
    val gagal = job.status == "gagal"
    Bingkai(sorot = u.aksi != null, saatKlik = { KeadaanRemoter.buka(job) }) {
        Text(u.judul, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            u.keadaan, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            color = if (gagal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        if (bagian != null && job.stage != "selesai") {
            LinearProgressIndicator(progress = { bagian }, modifier = Modifier.fillMaxWidth())
            val kecepatan = lajuCatatan(job) ?: laju?.let { "${teksUkuran(it)}/dtk" }
            Text(listOfNotNull("${Math.round(bagian * 100)}%", kecepatan).joinToString(" · "), style = MaterialTheme.typography.labelMedium)
        }
        if (u.catatan.isNotEmpty()) Redup(u.catatan)
        if (job.formulirAwal == true) Redup("Formulir sudah diisi, lanjut otomatis setelah diunduh")
        job.catatan?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        val opsi = keteranganOpsi(job)
        if (opsi.isNotEmpty()) Redup(opsi)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val ukuran = Modifier.heightIn(min = 48.dp)
            when (u.aksi) {
                Aksi.FORMULIR -> Button({ KeadaanRemoter.buka(job) }, ukuran) { Text("Isi formulir") }
                Aksi.SANDI -> Button({ KeadaanRemoter.buka(job) }, ukuran) { Text("Isi sandi") }
                null -> if (job.formulirAwal != null) OutlinedButton({ KeadaanRemoter.bukaFormulir(job.id) }, ukuran) {
                    Text(if (job.formulirAwal) "Ubah formulir" else "Isi formulir")
                }
            }
            for (t in tombolJob(job)) {
                if (t.aksi == "batal") TextButton({ KeadaanRemoter.batalJob = job }, ukuran) { Text(t.label, color = MaterialTheme.colorScheme.error) }
                else OutlinedButton({ KeadaanRemoter.perintah("/api/jobs/${job.id}/${t.aksi}") }, ukuran) { Text(t.label) }
            }
            if (job.files.isNotEmpty()) {
                val buka = job.id in KeadaanRemoter.terbuka
                TextButton({ KeadaanRemoter.terbuka = if (buka) KeadaanRemoter.terbuka - job.id else KeadaanRemoter.terbuka + job.id }, ukuran) {
                    Text(if (buka) "Tutup daftar file" else "Lihat ${job.files.size} file")
                }
            }
        }
    }
}

@Composable
private fun BarisFile(f: BerkasJob) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val ikon = when (f.keadaan) {
        "terupload" -> R.drawable.lucide_circle_check
        "siap" -> R.drawable.lucide_circle_dot
        "dilewati" -> R.drawable.lucide_circle_x
        else -> R.drawable.lucide_circle
    }
    Ikon(ikon, null, Modifier.size(18.dp), if (f.keadaan == "dilewati") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    Text(f.nama, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Redup(f.keadaan, 1)
}

/** [terkirim] null = tidak sedang berjalan. */
@Composable
private fun KartuKiriman(k: Kiriman, terkirim: Long?) = Bingkai {
    Text(AntreanKirim.ringkas(k), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (k.galat != null) {
        Text(k.galat, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        TombolKunci(k.galat)
    } else if (terkirim != null) {
        val bagian = if (k.total > 0) terkirim.toFloat() / k.total else 0f
        LinearProgressIndicator(progress = { bagian }, modifier = Modifier.fillMaxWidth())
        Text("${(bagian * 100).toInt()}% · ${teksUkuran(terkirim)} dari ${teksUkuran(k.total)}", style = MaterialTheme.typography.labelMedium)
    } else {
        val wifi = Reel.setelan.hanyaWifi.nilai && AntreanKirim.jaringanBerbayar()
        Redup("${teksUkuran(k.total)} · ${if (wifi) "Menunggu Wi-Fi" else "Menunggu giliran atau jaringan"}")
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val ukuran = Modifier.heightIn(min = 48.dp)
        if (k.galat != null && !k.tamat) {
            OutlinedButton({ AntreanKirim.ulang(k.kode) }, ukuran) { Text("Coba lagi") }
            if (k.batch != null && k.galat.startsWith("ID ")) OutlinedButton({ AntreanKirim.ulang(k.kode, tanpaBatch = true) }, ukuran) { Text("Coba tanpa ID batch") }
        }
        TextButton({ if (k.tamat) AntreanKirim.batal(k.kode) else KeadaanRemoter.batalKirim = k }, ukuran) {
            Text(if (k.tamat) "Buang dari daftar" else "Batal", color = MaterialTheme.colorScheme.error)
        }
    }
}
