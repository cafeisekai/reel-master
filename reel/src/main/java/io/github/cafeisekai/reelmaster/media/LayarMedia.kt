package io.github.cafeisekai.reelmaster.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksDurasi
import io.github.cafeisekai.reelmaster.ui.teksUkuran

/** Media ReelOFF di tab File. [saatPilihLokasi] membuka pemilih lokasi. */
@Composable
fun LayarMedia(saatPilihLokasi: () -> Unit) {
    val vm = viewModel { MediaVm() }
    LifecycleResumeEffect(Unit) {
        vm.tampilLagi()
        onPauseOrDispose { }
    }
    val isi = remember(vm.db, vm.folder, vm.cari, vm.urut, vm.naik, vm.saring) {
        isiFolder(vm.db, vm.folder, vm.cari, vm.urut, vm.naik, vm.saring)
    }
    val tempat = vm.tempat
    val penampil = vm.tonton != null && tempat == Tempat.Daftar && vm.adaKunci
    val sembunyi = penampil || vm.memilih || vm.pilihKreator.isNotEmpty() || tempat is Tempat.Potong || tempat is Tempat.UbahPemeran || tempat is Tempat.UrutPlaylist
    if (sembunyi) DisposableEffect(Unit) {
        Reel.kemudi.sembunyikanBilah = true
        onDispose { Reel.kemudi.sembunyikanBilah = false }
    }

    Box(Modifier.fillMaxSize()) {
        when {
            !vm.adaKunci -> LayarReel("Media ReelOFF", saatJudul = saatPilihLokasi) {
                Kosong(
                    R.drawable.lucide_key_round, "Belum ada kunci Admin",
                    "Isi kunci Admin untuk melihat dan mengatur Media ReelOFF. File di HP tetap bisa dibuka lewat judul di atas.",
                    tombol = "Isi kunci Admin", saatTombol = { Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) },
                )
            }
            tempat == Tempat.Kreator -> KreatorManager(vm)
            tempat == Tempat.Tag -> KreatorManager(vm, vm.jenisTag)
            tempat == Tempat.Pemeran -> KreatorManager(vm, "character")
            tempat is Tempat.UbahPemeran -> UbahPemeran(vm, tempat.isian)
            tempat is Tempat.Potong -> PotongFoto(vm, tempat)
            tempat is Tempat.UrutPlaylist -> UrutPlaylist(vm, tempat.seri)
            tempat == Tempat.Rincian -> LayarRincian(vm)
            // Penampil menutup daftar; daftar tidak digambar di belakangnya.
            penampil -> Penampil(vm, isi.media)
            else -> Daftar(vm, isi, saatPilihLokasi)
        }
        SnackbarHost(vm.pesan, Modifier.align(Alignment.BottomCenter).padding(bottom = if (sembunyi || (vm.potongan != null && tempat == Tempat.Daftar)) 72.dp else 0.dp))
    }
    if (vm.adaKunci) JendelaMedia(vm)
}

@Composable
private fun Daftar(vm: MediaVm, isi: Isi, saatPilihLokasi: () -> Unit) {
    val db = vm.db
    val memilih = vm.memilih
    val potongan = vm.potongan
    val folder = db.folder[vm.folder]
    val kreatorSaja = vm.dariKreator && vm.saring.label.isNotEmpty()
    fun keKreator() = vm.kembaliKePengelola()

    // Yang terakhir dipasang ditangani lebih dulu: pilihan, lalu pencarian, lalu naik folder.
    BackHandler(folder != null) { vm.bukaFolder(folder?.induk.orEmpty()) }
    BackHandler(kreatorSaja) { keKreator() }
    BackHandler(vm.cari.isNotEmpty()) { vm.cari = "" }
    BackHandler(memilih) { vm.selesaiPilih() }

    val jumlah = when {
        !vm.dimuat -> null
        else -> listOfNotNull(
            isi.folder.size.takeIf { it > 0 }?.let { "$it folder" },
            "${isi.media.size} media",
        ).joinToString(" · ")
    }
    fun pilihSemua() {
        vm.pilih = vm.pilih + isi.media.map { it.id }
        if (vm.pilihFolder.isNotEmpty()) vm.pilihFolder += isi.folder.map { it.id }
    }

    LayarReel(
        judul = folder?.nama ?: "Media ReelOFF",
        keterangan = jumlah,
        saatKembali = when {
            folder != null -> ({ vm.bukaFolder(folder.induk) })
            kreatorSaja -> ({ keKreator() })
            else -> null
        },
        saatJudul = if (folder == null && !kreatorSaja) saatPilihLokasi else null,
        aksi = {
            TombolIkon(R.drawable.lucide_hard_drive, "Rincian Storage") { vm.tempat = Tempat.Rincian }
            TombolIkon(R.drawable.lucide_sliders_horizontal, "Urutkan dan saring", titik = vm.saring.aktif) { vm.buka(Jendela.Saringan) }
            MenuTitik(vm, ::pilihSemua, isi.media.isNotEmpty())
        },
        bilah = if (memilih) ({
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(Color.Transparent, Color.Transparent),
                navigationIcon = { TombolIkon(R.drawable.lucide_x, "Batalkan pilihan") { vm.selesaiPilih() } },
                title = { Text("${vm.pilih.size + vm.pilihFolder.size} dipilih", maxLines = 1) },
                actions = { TombolIkon(R.drawable.lucide_check_check, "Pilih semua") { pilihSemua() } },
            )
        }) else null,
        bawahJudul = {
            Column {
                if (folder != null && vm.cari.isEmpty()) Jejak(vm)
                if (!memilih) KotakCari(vm.cari, "Cari nama atau label") { vm.cari = it }
                if (vm.saring.aktif) SaringanAktif(vm)
                // Tingginya tetap, supaya daftar tidak melompat saat sinkron.
                Box(Modifier.fillMaxWidth().heightIn(min = 4.dp).padding(horizontal = 32.dp)) {
                    if (vm.menyegarkan || vm.sibuk) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        tombolApung = {
            if (!memilih && vm.cari.isEmpty() && !vm.saring.label.isNotEmpty()) FloatingActionButton(onClick = { vm.buka(Jendela.FolderBaru) }, Modifier.padding(bottom = if (potongan != null) 72.dp else 0.dp)) {
                Ikon(R.drawable.lucide_plus, "Folder baru")
            }
        },
    ) { sela ->
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                PullToRefreshBox(isRefreshing = vm.menyegarkan && !vm.db.kosong, onRefresh = vm::segarkan, modifier = Modifier.fillMaxSize()) {
                    IsiDaftar(vm, isi, sela)
                }
            }
            if (vm.pilihFolder.isNotEmpty()) BilahAksiFolder(vm) else if (memilih) BilahAksi(vm, vm.pilih.toList()) else if (potongan != null) BilahTempel(vm, potongan)
        }
    }
}

@Composable
private fun MenuTitik(vm: MediaVm, pilihSemua: () -> Unit, adaMedia: Boolean) = Box {
    var terbuka by remember { mutableStateOf(false) }
    TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu") { terbuka = true }
    DropdownMenu(terbuka, onDismissRequest = { terbuka = false }) {
        fun tutupLalu(f: () -> Unit) = {
            terbuka = false
            f()
        }
        DropdownMenuItem(
            { Text("Kreator Manager") }, tutupLalu { vm.bukaPengelola(Tempat.Kreator) },
            leadingIcon = { Ikon(R.drawable.lucide_users, null) },
        )
        DropdownMenuItem({ Text("Pemeran Manager") }, tutupLalu { vm.bukaPengelola(Tempat.Pemeran) }, leadingIcon = { Ikon(R.drawable.lucide_user_round, null) })
        DropdownMenuItem({ Text("Tag Manager") }, tutupLalu { vm.bukaPengelola(Tempat.Tag) }, leadingIcon = { Ikon(R.drawable.lucide_tags, null) })
        DropdownMenuItem(
            { Text("Urutkan playlist") }, tutupLalu { vm.buka(Jendela.DaftarPlaylist) }, enabled = vm.playlist.isNotEmpty(),
            leadingIcon = { Ikon(R.drawable.lucide_layout_list, null) },
        )
        DropdownMenuItem({ Text("Pilih semua") }, tutupLalu(pilihSemua), leadingIcon = { Ikon(R.drawable.lucide_check_check, null) }, enabled = adaMedia)
        DropdownMenuItem(
            { Text(if (vm.kisi) "Tampilan daftar" else "Tampilan kisi") }, tutupLalu { vm.gantiKisi(!vm.kisi) },
            leadingIcon = { Ikon(if (vm.kisi) R.drawable.lucide_list else R.drawable.lucide_layout_grid, null) },
        )
        DropdownMenuItem({ Text("Segarkan") }, tutupLalu(vm::segarkan), leadingIcon = { Ikon(R.drawable.lucide_refresh_cw, null) })
    }
}

/** Jalur folder; tiap bagian bisa diketuk. */
@Composable
private fun Jejak(vm: MediaVm) {
    val jalur = jalurFolder(vm.db, vm.folder)
    val gulir = rememberScrollState()
    LaunchedEffect(vm.folder, gulir.maxValue) { gulir.scrollTo(gulir.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(gulir).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { vm.bukaFolder("") }, Modifier.heightIn(min = 48.dp)) { Text("Media ReelOFF") }
        jalur.forEachIndexed { i, f ->
            Ikon(R.drawable.lucide_chevron_right, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { vm.bukaFolder(f.id) }, Modifier.heightIn(min = 48.dp), enabled = i < jalur.lastIndex) { Text(f.nama, maxLines = 1) }
        }
    }
}

@Composable
fun KotakCari(nilai: String, petunjuk: String, modifier: Modifier = Modifier.padding(horizontal = 16.dp), saatUbah: (String) -> Unit) =
    TextField(
        nilai, saatUbah, modifier.fillMaxWidth().padding(bottom = 4.dp),
        placeholder = { Text(petunjuk, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true, shape = CircleShape,
        leadingIcon = { Ikon(R.drawable.lucide_search, null) },
        trailingIcon = if (nilai.isEmpty()) null else ({ TombolIkon(R.drawable.lucide_x, "Hapus pencarian") { saatUbah("") } }),
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
    )

@Composable
private fun SaringanAktif(vm: MediaVm) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable
        fun keping(teks: String, lepas: () -> Unit) = InputChip(
            selected = true, onClick = lepas, label = { Text(teks, maxLines = 1) },
            trailingIcon = { Ikon(R.drawable.lucide_x, "Lepas saringan $teks", Modifier.size(16.dp)) },
        )
        for (j in vm.saring.jenis) keping(if (j == "video") "Video" else "Gambar") { vm.saring = vm.saring.copy(jenis = vm.saring.jenis - j) }
        for (d in vm.saring.dim) keping(d) { vm.saring = vm.saring.copy(dim = vm.saring.dim - d) }
        for (l in vm.saring.label) keping(vm.db.label[l]?.nama.orEmpty()) {
            vm.saring = vm.saring.copy(label = vm.saring.label - l)
            vm.dariKreator = false
        }
    }

/** Baris pertama: playlist dan nomor part, bila ada. */
private fun keteranganMedia(vm: MediaVm, m: Media, denganFolder: Boolean) =
    listOfNotNull(teksPart(m, vm.playlist)?.let { "Playlist: $it" }, sifatMedia(vm.db, m, denganFolder)).joinToString("\n")

private fun sifatMedia(db: Db, m: Media, denganFolder: Boolean) = listOfNotNull(
    m.dim,
    if (m.video && m.durasiMs > 0) teksDurasi(m.durasiMs) else null,
    if (m.ukuran > 0) teksUkuran(m.ukuran) else null,
    if (denganFolder) db.folder[m.folder]?.nama else null,
).joinToString(" · ")

private fun isiFolderTeks(db: Db, f: Folder): String {
    val sub = db.folder.values.count { it.induk == f.id }
    val media = db.media.values.count { it.folder == f.id }
    return listOfNotNull(sub.takeIf { it > 0 }?.let { "$it folder" }, "$media media").joinToString(" · ")
}

@Composable
private fun IsiDaftar(vm: MediaVm, isi: Isi, sela: PaddingValues) {
    val db = vm.db
    val galat = vm.galatSinkron
    val kosong = isi.folder.isEmpty() && isi.media.isEmpty()
    when {
        !vm.dimuat || (vm.menyegarkan && db.kosong) -> return Memuat()
        kosong && db.kosong && galat != null ->
            return Gulir { Kosong(R.drawable.lucide_wifi_off, "Daftar belum bisa diambil", galat, tombol = "Coba lagi", saatTombol = vm::segarkan) }
    }
    val bawah = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = sela.calculateBottomPadding() + 88.dp)
    val luring: @Composable () -> Unit = { if (galat != null) SpandukLuring(galat, vm::segarkan) }
    if (kosong) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp)) {
            luring()
            Gulir {
                when {
                    vm.cari.isNotEmpty() -> Kosong(R.drawable.lucide_search, "Tidak ditemukan", "Coba kata lain, atau hapus pencarian.")
                    vm.saring.aktif -> Kosong(
                        R.drawable.lucide_sliders_horizontal, "Tidak ada yang cocok", "Saringan menyembunyikan semua media di sini.",
                        tombol = "Atur ulang saringan", saatTombol = { vm.saring = Saring(); vm.dariKreator = false },
                    )
                    else -> Kosong(R.drawable.lucide_folder_open, "Masih kosong", "Buat folder dengan tombol +, atau tambah media lewat Remoter.")
                }
            }
        }
        return
    }
    val memilih = vm.memilih
    val mencari = vm.cari.isNotEmpty() || vm.saring.label.isNotEmpty()
    fun ketuk(m: Media) = if (memilih) vm.tekanPilih(m.id) else vm.tonton = m.id
    fun ketuk(f: Folder) = if (memilih) vm.tekanPilihFolder(f.id) else vm.bukaFolder(f.id)
    fun redup(dipotong: Boolean?) = if (dipotong == true) Modifier.alpha(0.4f) else Modifier
    // Posisi gulir per folder.
    val kunciGulir = "${vm.folder}|${vm.cari}"
    if (vm.kisi) {
        val gulir = androidx.compose.runtime.saveable.rememberSaveable(kunciGulir, saver = androidx.compose.foundation.lazy.grid.LazyGridState.Saver) {
            androidx.compose.foundation.lazy.grid.LazyGridState()
        }
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), gulir, bawah,
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (galat != null) item("luring", span = { GridItemSpan(maxLineSpan) }) { luring() }
            items(isi.folder, key = { "f:${it.id}" }) { f ->
                Petak(f.nama, f.id in vm.pilihFolder, if (memilih) f.id in vm.pilihFolder else null, { ketuk(f) }, { vm.tekanPilihFolder(f.id) }, redup(vm.potongan?.folder?.contains(f.id))) {
                    GambarKecil(null, R.drawable.lucide_folder, Modifier.fillMaxSize(), 40.dp)
                }
            }
            items(isi.media, key = { "m:${it.id}" }) { m ->
                Petak(m.nama, m.id in vm.pilih, if (memilih) m.id in vm.pilih else null, { ketuk(m) }, { vm.tekanPilih(m.id) }, redup(vm.potongan?.media?.contains(m.id))) {
                    GambarKecil(db.alamatKecil(m), if (m.video) R.drawable.lucide_film else R.drawable.lucide_image, Modifier.fillMaxSize())
                    if (m.dalamPlaylist) vm.playlist[m.seri]?.let { p ->
                        LencanaPart(ikonPlaylist(p.album), m.part!!, "Playlist ${teksPart(m, vm.playlist)}", Modifier.align(Alignment.TopStart))
                    }
                    if (m.video) Lencana(if (m.durasiMs > 0) teksDurasi(m.durasiMs) else null, Modifier.align(Alignment.BottomEnd))
                }
            }
        }
    } else {
        val gulir = androidx.compose.runtime.saveable.rememberSaveable(kunciGulir, saver = androidx.compose.foundation.lazy.LazyListState.Saver) {
            androidx.compose.foundation.lazy.LazyListState()
        }
        val total = isi.folder.size + isi.media.size
        LazyColumn(Modifier.fillMaxSize(), gulir, bawah, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            if (galat != null) item("luring") { luring() }
            itemsIndexed(isi.folder, key = { _, f -> "f:${f.id}" }) { i, f ->
                val dipilih = f.id in vm.pilihFolder
                BarisKartu(
                    f.nama, i, total, redup(vm.potongan?.folder?.contains(f.id)).semantics { selected = dipilih }, keterangan = isiFolderTeks(db, f), ikon = R.drawable.lucide_folder,
                    belakang = {
                        if (memilih) TandaPilih(dipilih)
                        else TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu folder ${f.nama}") { vm.buka(Jendela.MenuFolder(f.id)) }
                    },
                    terpilih = dipilih,
                    saatTahan = { vm.tekanPilihFolder(f.id) },
                ) { ketuk(f) }
            }
            itemsIndexed(isi.media, key = { _, m -> "m:${m.id}" }) { i, m ->
                val dipilih = m.id in vm.pilih
                BarisKartu(
                    m.nama, isi.folder.size + i, total, redup(vm.potongan?.media?.contains(m.id)).semantics { selected = dipilih },
                    keterangan = keteranganMedia(vm, m, mencari),
                    depan = {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp))) {
                            GambarKecil(db.alamatKecil(m), if (m.video) R.drawable.lucide_film else R.drawable.lucide_image, Modifier.fillMaxSize())
                        }
                    },
                    belakang = if (memilih) ({ TandaPilih(dipilih) }) else null,
                    terpilih = dipilih,
                    saatTahan = { vm.tekanPilih(m.id) },
                ) { ketuk(m) }
            }
        }
    }
}

/** Isi kosong tetap bisa digulir supaya tarik-untuk-menyegarkan jalan. */
@Composable
private fun Gulir(isi: @Composable () -> Unit) = LazyColumn(Modifier.fillMaxSize()) { item { Box(Modifier.fillParentMaxSize()) { isi() } } }

@Composable
private fun SpandukLuring(galat: String, ulang: () -> Unit) =
    Surface(Modifier.fillMaxWidth().padding(bottom = 6.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Ikon(R.drawable.lucide_wifi_off, null)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(galat, style = MaterialTheme.typography.bodySmall)
                Text("Yang tampil adalah daftar tersimpan.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = ulang, Modifier.heightIn(min = 48.dp)) { Text("Coba lagi", color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }

@Composable
fun TandaPilih(dipilih: Boolean, modifier: Modifier = Modifier) = Box(
    modifier.size(24.dp).background(if (dipilih) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f), CircleShape),
    contentAlignment = Alignment.Center,
) {
    Ikon(
        if (dipilih) R.drawable.lucide_check else R.drawable.lucide_circle, null, Modifier.size(if (dipilih) 16.dp else 24.dp),
        if (dipilih) MaterialTheme.colorScheme.onPrimary else Color.White,
    )
}

@Composable
private fun Lencana(durasi: String?, modifier: Modifier) =
    Row(
        modifier.padding(6.dp).background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ikon(R.drawable.lucide_play, "Video", Modifier.size(10.dp), Color.White)
        if (durasi != null) Text(durasi, Modifier.padding(start = 4.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
    }

/** Nomor part di petak; judulnya sudah terbaca di nama dan dibacakan lewat [ket]. */
@Composable
private fun LencanaPart(ikon: Int, part: Int, ket: String, modifier: Modifier) =
    Row(
        modifier.padding(6.dp).background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ikon(ikon, ket, Modifier.size(12.dp), Color.White)
        Text("$part", Modifier.padding(start = 4.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
    }

@Composable
private fun Petak(
    nama: String, terpilih: Boolean, tanda: Boolean?, saatKlik: () -> Unit, saatTahan: () -> Unit, modifier: Modifier = Modifier,
    gambar: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) = Column(
    modifier.clip(RoundedCornerShape(16.dp)).combinedClickable(onClick = saatKlik, onLongClick = saatTahan).semantics { selected = terpilih },
) {
    Surface(
        Modifier.fillMaxWidth().aspectRatio(1f), shape = RoundedCornerShape(16.dp),
        border = if (terpilih) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(if (terpilih) Modifier.padding(3.dp).clip(RoundedCornerShape(13.dp)) else Modifier) {
            gambar()
            if (tanda != null) TandaPilih(tanda, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
    }
    Text(
        nama, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium,
        maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
    )
}
