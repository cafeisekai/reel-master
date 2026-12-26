package io.github.cafeisekai.reelmaster.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun alamatAvatar(id: Int, hash: String?) = hash?.let { "${Reel.jaringan.worker}/v1/avatar/$id/$it" }

@Composable
internal fun Foto(id: Int, hash: String?) =
    GambarKecil(alamatAvatar(id, hash), R.drawable.lucide_user_round, Modifier.size(48.dp).clip(CircleShape))

/** Kreator Manager, Pemeran Manager, atau Tag Manager (tag dan negara, tanpa foto). */
@Composable
fun KreatorManager(vm: MediaVm, jenis: String = "actor") {
    val sebut = sebutan(jenis)
    val kreator = jenis == "actor"
    val pemeran = jenis == "character"
    val konteks = LocalContext.current
    val lingkup = rememberCoroutineScope()
    val memilih = vm.pilihKreator.isNotEmpty()
    val daftar = remember(vm.db, vm.cariKreator, vm.urutJumlah, jenis) { daftarKreator(vm.db, vm.cariKreator, vm.urutJumlah, jenis) }
    val pemilihFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = vm.fotoUntuk
        vm.fotoUntuk = null
        if (uri != null && id != null) lingkup.launch {
            val gambar = withContext(Dispatchers.IO) { runCatching { bacaGambar(konteks, uri) }.getOrNull() }
            if (gambar == null) vm.tampilkan("Gambar tidak bisa dibuka. Pilih gambar lain.") else vm.tempat = Tempat.Potong(id, gambar)
        }
    }
    fun pilihFoto(id: Int) {
        vm.fotoUntuk = id
        pemilihFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    BackHandler { vm.tempat = Tempat.Daftar }
    BackHandler(vm.cariKreator.isNotEmpty()) { vm.cariKreator = "" }
    BackHandler(memilih) { vm.pilihKreator = emptySet() }

    LayarReel(
        if (kreator) "Kreator" else if (pemeran) "Pemeran Manager" else "Tag Manager",
        keterangan = "${daftar.size} $sebut",
        saatKembali = { vm.tempat = Tempat.Daftar },
        bilah = if (memilih) ({
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(Color.Transparent, Color.Transparent),
                navigationIcon = { TombolIkon(R.drawable.lucide_x, "Batalkan pilihan") { vm.pilihKreator = emptySet() } },
                title = { Text("${vm.pilihKreator.size} dipilih", maxLines = 1) },
                actions = {
                    TombolIkon(R.drawable.lucide_check_check, "Pilih semua") { vm.pilihKreator = vm.pilihKreator + daftar.map { it.id } }
                    TombolIkon(R.drawable.lucide_trash_2, "Hapus $sebut") { vm.siapHapusKreator(vm.pilihKreator.toList()) }
                },
            )
        }) else null,
        bawahJudul = {
            Column {
                KotakCari(vm.cariKreator, "Cari $sebut") { vm.cariKreator = it }
                if (!kreator && !pemeran) Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Kreator dan pemeran punya layar sendiri.
                    for ((j, teks) in JENIS_LABEL.filter { it.first != "actor" && it.first != "character" }.reversed()) {
                        FilterChip(selected = jenis == j, onClick = { vm.pilihKreator = emptySet(); vm.jenisTag = j }, label = { Text(teks) })
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((jumlah, teks) in listOf(false to "Urut nama", true to "Urut jumlah media")) {
                        FilterChip(selected = vm.urutJumlah == jumlah, onClick = { vm.urutJumlah = jumlah }, label = { Text(teks) })
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 4.dp).padding(horizontal = 32.dp)) {
                    if (vm.menyegarkan || vm.sibuk) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
    ) { sela ->
        PullToRefreshBox(isRefreshing = false, onRefresh = vm::segarkan, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = sela.calculateBottomPadding() + 16.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                if (daftar.isEmpty()) item {
                    Box(Modifier.fillParentMaxSize()) {
                        Kosong(
                            if (kreator) R.drawable.lucide_users else if (pemeran) R.drawable.lucide_user_round else R.drawable.lucide_tags, if (vm.cariKreator.isEmpty()) "Belum ada $sebut" else "Tidak ditemukan",
                            if (vm.cariKreator.isEmpty()) "Tambahkan label ${sebut.replaceFirstChar(Char::uppercase)} ke media, lalu muncul di sini." else "Coba nama lain.",
                        )
                    }
                }
                itemsIndexed(daftar, key = { _, c -> c.id }) { i, c ->
                    val dipilih = c.id in vm.pilihKreator
                    fun tekan() {
                        vm.pilihKreator = if (dipilih) vm.pilihKreator - c.id else vm.pilihKreator + c.id
                    }
                    BarisKartu(
                        c.nama, i, daftar.size, keterangan = "${c.jumlah} media", depan = if (kreator || pemeran) ({ Foto(c.id, c.avatar) }) else null, terpilih = dipilih,
                        belakang = { if (memilih) TandaPilih(dipilih) else MenuKreator(vm, c, if (kreator) ({ pilihFoto(c.id) }) else null, pemeran) },
                        saatTahan = ::tekan,
                    ) { if (memilih) tekan() else if (pemeran) vm.ubahPemeran(c.id) else vm.lihatKreator(c.id) }
                }
            }
        }
    }
}

@Composable
private fun MenuKreator(vm: MediaVm, c: Kreator, gantiFoto: (() -> Unit)?, pemeran: Boolean) = Box {
    var terbuka by remember { mutableStateOf(false) }
    TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu ${c.nama}") { terbuka = true }
    DropdownMenu(terbuka, onDismissRequest = { terbuka = false }) {
        @Composable
        fun butir(ikon: Int, teks: String, aksi: () -> Unit) =
            DropdownMenuItem({ Text(teks) }, { terbuka = false; aksi() }, leadingIcon = { Ikon(ikon, null) })
        if (gantiFoto != null) butir(R.drawable.lucide_camera, "Ganti foto", gantiFoto)
        if (pemeran) butir(R.drawable.lucide_images, "Lihat media") { vm.lihatKreator(c.id) }
        if (gantiFoto != null && c.avatar != null) butir(R.drawable.lucide_image_off, "Hapus foto") { vm.buka(Jendela.HapusFoto(c.id)) }
        butir(R.drawable.lucide_pencil, "Ganti nama") { vm.buka(Jendela.NamaKreator(c.id)) }
        butir(R.drawable.lucide_git_merge, "Gabungkan") { vm.buka(Jendela.PilihGabung(c.id)) }
        butir(R.drawable.lucide_trash_2, "Hapus") { vm.siapHapusKreator(listOf(c.id)) }
    }
}

@Composable
fun JendelaKreator(vm: MediaVm, j: Jendela) {
    val db = vm.db
    val galat = vm.galat
    fun akhiran() = galat?.let { "\n\n$it" }.orEmpty()
    when (j) {
        is Jendela.NamaKreator -> db.label[j.id]?.let { l ->
            DialogTeks(
                "Ganti nama ${sebutan(l.jenis)}", awal = l.nama, galat = galat, sibuk = vm.sibuk, periksa = ::periksaNama, saatTutup = vm::tutup,
            ) { vm.gantiNamaKreator(l.id, it) }
        }
        is Jendela.PilihGabung -> db.label[j.id]?.let { asal ->
            Lembar("Gabungkan \"${asal.nama}\" ke", vm::tutup) {
                var cari by rememberSaveable { mutableStateOf("") }
                val tujuan = daftarKreator(db, cari, jenis = asal.jenis).filter { it.id != j.id }
                KotakCari(cari, "Cari ${sebutan(asal.jenis)}", Modifier.padding(horizontal = 16.dp)) { cari = it }
                LazyColumn(
                    Modifier.weight(1f, fill = false), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    if (tujuan.isEmpty()) item { Text("Tidak ada ${sebutan(asal.jenis)} lain yang cocok.", Modifier.padding(8.dp)) }
                    itemsIndexed(tujuan, key = { _, c -> c.id }) { i, c ->
                        BarisKartu(c.nama, i, tujuan.size, keterangan = "${c.jumlah} media", depan = if (asal.jenis == "actor" || asal.jenis == "character") ({ Foto(c.id, c.avatar) }) else null) {
                            vm.siapGabung(j.id, c.id)
                        }
                    }
                }
            }
        }
        is Jendela.Gabung -> {
            val asal = db.label[j.id]?.nama ?: return
            val ke = db.label[j.ke]?.nama ?: return
            val belum = j.media == null
            val jenis = db.label[j.id]?.jenis
            DialogYakin(
                "Gabungkan ${sebutan(jenis)}?",
                when {
                    !belum -> "${j.media} media pindah dari \"$asal\" ke \"$ke\", lalu \"$asal\" dihapus. " +
                        when (jenis) {
                            "actor" -> "Foto \"$ke\" dipakai, atau foto \"$asal\" bila belum punya. "
                            "character" -> "Isi \"$ke\" didahulukan, foto digabung sampai $MAKS_FOTO_ORANG, dan \"$asal\" jadi nama lain. "
                            else -> ""
                        } + "Tidak bisa dibatalkan." + akhiran()
                    galat != null -> galat
                    else -> "Menghitung media…"
                },
                if (belum && galat != null) "Coba lagi" else "Gabungkan",
                bahaya = !belum, sibuk = vm.sibuk || (belum && galat == null), saatTutup = vm::tutup,
            ) { if (belum) vm.siapGabung(j.id, j.ke) else vm.gabung(j.id, j.ke) }
        }
        is Jendela.HapusKreator -> {
            val jenis = db.label[j.ids.firstOrNull()]?.jenis
            val judul = if (j.ids.size == 1) "Hapus \"${db.label[j.ids[0]]?.nama.orEmpty()}\"?" else "Hapus ${j.ids.size} ${sebutan(jenis)}?"
            val belum = j.media == null
            DialogYakin(
                judul,
                when {
                    !belum -> when (jenis) {
                        "actor" -> "Label dan foto kreator hilang."
                        "character" -> "Label, bio, dan foto pemeran hilang."
                        else -> "Label ini hilang dari semua media."
                    } + " ${j.media} media yang terdampak tetap ada. Tidak bisa dibatalkan." + akhiran()
                    galat != null -> galat
                    else -> "Menghitung media…"
                },
                if (belum && galat != null) "Coba lagi" else "Hapus",
                bahaya = !belum, sibuk = vm.sibuk || (belum && galat == null), saatTutup = vm::tutup,
            ) { if (belum) vm.siapHapusKreator(j.ids) else vm.hapusKreator(j.ids) }
        }
        is Jendela.HapusFoto -> DialogYakin(
            "Hapus foto?", "Foto ${db.label[j.id]?.nama.orEmpty()} dihapus." + akhiran(), "Hapus", bahaya = true, sibuk = vm.sibuk, saatTutup = vm::tutup,
        ) { vm.kirimFoto(j.id, null) }
        is Jendela.BuangIsian -> DialogYakin(
            "Buang perubahan?", "Perubahan pada pemeran ini belum disimpan.", "Buang", bahaya = true, saatTutup = vm::tutup,
        ) { vm.tutup(); vm.tempat = Tempat.Pemeran }
        else -> {}
    }
}

// ---- Potong foto ----

internal const val SISI_MAKS = 2048

/** Membaca gambar dari HP, diperkecil sampai [maks], dengan arah sesuai EXIF. [saatUkur] menerima lebar dan tinggi aslinya. */
internal fun bacaGambar(k: android.content.Context, uri: Uri, maks: Int = SISI_MAKS, saatUkur: (Int, Int) -> Unit = { _, _ -> }): Bitmap {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(k.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            saatUkur(info.size.width, info.size.height)
            val besar = maxOf(info.size.width, info.size.height)
            if (besar > maks) d.setTargetSize(maxOf(1, info.size.width * maks / besar), maxOf(1, info.size.height * maks / besar))
        }
    }
    fun buka() = checkNotNull(k.contentResolver.openInputStream(uri))
    val ukur = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    buka().use { BitmapFactory.decodeStream(it, null, ukur) }
    val opsi = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(ukur.outWidth, ukur.outHeight) / inSampleSize > maks) inSampleSize *= 2
    }
    val b = checkNotNull(buka().use { BitmapFactory.decodeStream(it, null, opsi) })
    val derajat = when (buka().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (derajat % 180 == 0f) saatUkur(ukur.outWidth, ukur.outHeight) else saatUkur(ukur.outHeight, ukur.outWidth)
    if (derajat == 0f) return b
    return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(derajat) }, true)
}

/** Potong sesuai [kotak], jadikan 256x256 di bawah batas server: JPEG, atau WebP bila [bening] dipertahankan. */
fun fotoBulat(gambar: Bitmap, kotak: Kotak, bening: Boolean = false): ByteArray {
    val hasil = Bitmap.createBitmap(SISI_FOTO, SISI_FOTO, Bitmap.Config.ARGB_8888)
    Canvas(hasil).apply {
        if (!bening) drawColor(android.graphics.Color.WHITE)
        drawBitmap(
            gambar, Rect(kotak.kiri, kotak.atas, kotak.kiri + kotak.sisi, kotak.atas + kotak.sisi),
            RectF(0f, 0f, SISI_FOTO.toFloat(), SISI_FOTO.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
        )
    }
    return kecilkan { mutu -> ByteArrayOutputStream().also { hasil.compress(if (bening) WEBP else Bitmap.CompressFormat.JPEG, mutu, it) }.toByteArray() }
}

@Composable
fun PotongFoto(vm: MediaVm, t: Tempat.Potong) {
    val g = t.gambar
    var potongan by remember(g) { mutableStateOf(Potongan()) }
    var bingkai by remember { mutableStateOf(0f) }
    val lingkup = rememberCoroutineScope()
    fun batal() {
        if (!vm.sibuk) vm.tempat = t.kembali
    }
    BackHandler { batal() }
    LayarReel("Potong foto", keterangan = vm.db.label[t.id]?.nama, saatKembali = ::batal) { sela ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(sela).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BoxWithConstraints(Modifier.sizeIn(maxWidth = 360.dp).fillMaxWidth().aspectRatio(1f)) {
                val sisi = constraints.maxWidth.toFloat()
                bingkai = sisi
                val kini by rememberUpdatedState(sisi)
                Box(
                    Modifier.fillMaxSize().clipToBounds()
                        .semantics { contentDescription = "Geser dan cubit untuk mengatur potongan" }
                        .pointerInput(g) {
                            detectTransformGestures { _, geser, cubit, _ -> potongan = potongan.ubah(cubit, geser.x, geser.y, g.width, g.height, kini) }
                        }
                        .drawBehind {
                            val k = potongan.kotak(g.width, g.height, size.width)
                            drawIntoCanvas {
                                it.nativeCanvas.drawBitmap(
                                    g, Rect(k.kiri, k.atas, k.kiri + k.sisi, k.atas + k.sisi), RectF(0f, 0f, size.width, size.height),
                                    Paint(Paint.FILTER_BITMAP_FLAG),
                                )
                            }
                            // Gelapkan di luar lingkaran: fotonya ditampilkan bulat.
                            val luar = Path().apply {
                                addRect(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset.Zero, Size(size.width, size.height)))
                                addOval(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset.Zero, Size(size.width, size.height)))
                                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                            }
                            drawPath(luar, Color.Black.copy(alpha = 0.55f))
                        },
                )
            }
            Text("Geser untuk memindah, cubit untuk memperbesar.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = {
                    val k = potongan.kotak(g.width, g.height, bingkai)
                    lingkup.launch {
                        val jpeg = withContext(Dispatchers.Default) { runCatching { fotoBulat(g, k, bening = t.kembali != Tempat.Kreator && g.hasAlpha()) } }
                        jpeg.onSuccess { vm.kirimFoto(t.id, it) }.onFailure { vm.tampilkan(it.message ?: "Gambar tidak bisa dipakai") }
                    }
                },
                enabled = !vm.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(if (vm.sibuk) "Tunggu…" else "Simpan foto") }
            OutlinedButton(onClick = ::batal, enabled = !vm.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Batal") }
        }
    }
}
