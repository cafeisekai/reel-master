package io.github.cafeisekai.reelmaster.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.remoter.GulirSaatMenyeret
import io.github.cafeisekai.reelmaster.remoter.Pegangan
import io.github.cafeisekai.reelmaster.remoter.Penyeret
import io.github.cafeisekai.reelmaster.remoter.barisSeret
import io.github.cafeisekai.reelmaster.remoter.pindahkan
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom

// Pemeran dan kreator: bio, nama lain, dan sampai tiga foto. Fotonya disiapkan di HP, lalu dikirim ke Worker.

/** Alasan yang bisa langsung dibaca pemakai. */
class FotoDitolak(pesan: String) : Exception(pesan)

/** Foto baru yang belum tersimpan. [berkas] menurut ukuran; [terkirim] = ukuran yang sudah sampai di server. */
class FotoSiap(val foto: FotoOrang, val jenis: String, val berkas: Map<String, File>) {
    val terkirim = HashSet<String>()
}

/** Isian layar pemeran atau kreator ([jenis] labelnya). Hidup di ViewModel, jadi tidak hilang saat layar diputar. */
class IsianPemeran(val id: Int, val nama: String, val awal: Orang, val jenis: String = "character") {
    /** Pengelola asalnya. */
    val asal: Tempat get() = if (jenis == "actor") Tempat.Kreator else Tempat.Pemeran
    var bio by mutableStateOf(awal.bio)
    var teksAlias by mutableStateOf(awal.alias.joinToString(", "))
    var foto by mutableStateOf(awal.foto)
    val siap = mutableStateMapOf<String, FotoSiap>()
    /** Yang sedang dikerjakan; null = tidak ada. */
    var kerja by mutableStateOf<String?>(null)
    /** Foto utama yang potongan bulatnya sudah diatur sendiri. */
    var bulatDari: String? = null

    val alias get() = bacaAlias(teksAlias, nama)
    val berubah get() = Orang(bio.trim(), alias, foto) != awal
    val salah get() = when {
        bio.trim().length > MAKS_BIO -> "Bio paling panjang $MAKS_BIO huruf"
        alias.size > MAKS_ALIAS -> "Nama lain paling banyak $MAKS_ALIAS"
        else -> alias.firstNotNullOfOrNull(::periksaNama)
    }
}

internal fun jalurFoto(id: String, ukuran: String) = "/v1/photo/$id/$ukuran"

@Suppress("DEPRECATION")
internal val WEBP get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

private const val MAKS_ASLI = 25_000_000L
/** Ukuran ringan: sisi terpanjang dan batas byte di server. */
private val RINGAN = listOf(Triple("sedang", 1280, 1_500_000), Triple("kecil", 480, 200_000))

/** Dikenali dari isinya, bukan dari namanya. null = selain JPEG, PNG, dan WebP. */
fun jenisGambar(b: ByteArray): String? {
    fun ada(mulai: Int, vararg isi: Int) = b.size >= mulai + isi.size && isi.indices.all { b[mulai + it] == isi[it].toByte() }
    return when {
        ada(0, 0xff, 0xd8, 0xff) -> "image/jpeg"
        ada(0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
        ada(0, 0x52, 0x49, 0x46, 0x46) && ada(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp"
        else -> null
    }
}

private fun idAcak() = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

private fun folderFoto(k: Context) = File(k.cacheDir, "pemeran")

/** Menyalin gambar pilihan apa adanya, lalu membuat versi ringannya. Transparansi dipertahankan. */
fun siapkanFoto(k: Context, uri: Uri): FotoSiap {
    val id = idAcak()
    val folder = File(folderFoto(k), id).apply { mkdirs() }
    try {
        val asli = File(folder, "asli")
        checkNotNull(k.contentResolver.openInputStream(uri)).use { dari ->
            asli.outputStream().use { ke ->
                val wadah = ByteArray(1 shl 16)
                var jumlah = 0L
                while (true) {
                    val n = dari.read(wadah)
                    if (n < 0) break
                    jumlah += n
                    if (jumlah > MAKS_ASLI) throw FotoDitolak("Foto paling besar ${teksUkuran(MAKS_ASLI)}. Pilih foto lain.")
                    ke.write(wadah, 0, n)
                }
            }
        }
        val kepala = ByteArray(12).also { b -> asli.inputStream().use { it.read(b) } }
        val jenis = jenisGambar(kepala) ?: throw FotoDitolak("Foto harus JPEG, PNG, atau WebP. Pilih foto lain.")
        var lebar = 0
        var tinggi = 0
        var gambar = bacaGambar(k, Uri.fromFile(asli), RINGAN[0].second) { l, t -> lebar = l; tinggi = t }
        val berkas = linkedMapOf<String, File>()
        for ((nama, sisi, batas) in RINGAN) {
            val besar = maxOf(gambar.width, gambar.height)
            if (besar > sisi) gambar = Bitmap.createScaledBitmap(gambar, maxOf(1, gambar.width * sisi / besar), maxOf(1, gambar.height * sisi / besar), true)
            val isi = (82 downTo 12 step 10).firstNotNullOfOrNull { mutu ->
                ByteArrayOutputStream().also { gambar.compress(WEBP, mutu, it) }.toByteArray().takeIf { it.size <= batas }
            } ?: throw FotoDitolak("Foto tidak bisa dikecilkan. Pilih foto lain.")
            berkas[nama] = File(folder, nama).apply { writeBytes(isi) }
        }
        berkas["asli"] = asli
        return FotoSiap(FotoOrang(id, lebar, tinggi, asli.length()), jenis, berkas)
    } catch (e: Throwable) {
        folder.deleteRecursively()
        throw e
    }
}

private val SEBUTAN_FOTO = listOf("Foto utama", "Foto kedua", "Foto ketiga")

/** Alamat atau berkas untuk pemuat gambar. */
private fun sumberFoto(isian: IsianPemeran, f: FotoOrang, ukuran: String): Any =
    isian.siap[f.id]?.berkas?.get(ukuran) ?: (Reel.jaringan.worker + jalurFoto(f.id, ukuran))

@Composable
fun UbahPemeran(vm: MediaVm, isian: IsianPemeran) {
    val label = vm.db.label[isian.id]
    val tunggu = vm.sibuk || isian.kerja != null
    var lihat by remember { mutableStateOf<FotoOrang?>(null) }
    val pemilih = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) vm.tambahFoto(isian, it) }
    fun keluar() {
        if (tunggu) return
        if (isian.berubah) vm.buka(Jendela.BuangIsian) else vm.tempat = isian.asal
    }
    BackHandler { keluar() }

    val gulir = rememberLazyListState()
    val penyeret = remember(isian, gulir) {
        fun id(kunci: String) = kunci.removePrefix("foto-")
        Penyeret(
            gulir, { _, ke -> ke.startsWith("foto-") },
            { a, b ->
                val urut = pindahkan(isian.foto.map { it.id }, id(a), id(b))
                isian.foto = isian.foto.sortedBy { urut.indexOf(it.id) }
            }, {},
        )
    }
    GulirSaatMenyeret(penyeret, with(LocalDensity.current) { 72.dp.toPx() })

    LayarReel(isian.nama, keterangan = sebutan(isian.jenis).replaceFirstChar(Char::uppercase), saatKembali = ::keluar) { sela ->
        LazyColumn(
            Modifier.fillMaxSize().imePadding(), state = gulir,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp + sela.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("kepala") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    GambarKecil(alamatAvatar(isian.id, label?.avatar), R.drawable.lucide_user_round, Modifier.size(88.dp).clip(CircleShape), 36.dp)
                    Column {
                        Text(isian.nama, style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (isian.foto.isEmpty() && label?.avatar != null) "Foto bulat yang sekarang tetap dipakai."
                            else if (isian.foto.isEmpty()) "Foto bulat diambil dari foto utama." else "Foto bulat ikut foto utama, atau atur sendiri.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (isian.foto.isNotEmpty()) item("bulat") {
                OutlinedButton({ vm.aturBulat(isian) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !tunggu) {
                    Ikon(R.drawable.lucide_crop, null, Modifier.size(18.dp))
                    Text("Atur foto bulat", Modifier.padding(start = 8.dp))
                }
            }
            item("media") {
                val n = remember(vm.db) { mediaTerdampak(vm.db, setOf(isian.id)) }
                OutlinedButton({ vm.lihatKreator(isian.id) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !tunggu && !isian.berubah && n > 0) {
                    Ikon(R.drawable.lucide_images, null, Modifier.size(18.dp))
                    Text("Lihat $n media", Modifier.padding(start = 8.dp))
                }
            }
            item("judul-foto") {
                Column {
                    Text("Foto (${isian.foto.size} dari $MAKS_FOTO_ORANG)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "PNG transparan didukung. Ketuk foto untuk melihat ukuran aslinya" + if (isian.foto.size > 1) ", seret pegangan untuk mengubah urutan." else ".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(isian.foto, key = { _, f -> "foto-${f.id}" }) { i, f ->
                Row(barisSeret(penyeret, "foto-${f.id}"), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Lihat ukuran asli") { lihat = f }.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                            AsyncImage(sumberFoto(isian, f, "kecil"), null, Gambar.pemuat(LocalContext.current), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                        Column {
                            Text(SEBUTAN_FOTO[i], style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${f.lebar} x ${f.tinggi} · ${teksUkuran(f.ukuran)}" + if (f.id in isian.siap) " · belum disimpan" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TombolIkon(R.drawable.lucide_trash_2, "Buang ${SEBUTAN_FOTO[i].lowercase()}", aktif = !tunggu) { isian.foto = isian.foto - f }
                    if (isian.foto.size > 1 && !tunggu) Pegangan(penyeret, "foto-${f.id}", "Seret ${SEBUTAN_FOTO[i].lowercase()}")
                }
            }
            if (isian.foto.size < MAKS_FOTO_ORANG) item("tambah") {
                OutlinedButton(
                    { pemilih.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !tunggu,
                ) {
                    Ikon(R.drawable.lucide_plus, null, Modifier.size(18.dp))
                    Text("Tambah foto", Modifier.padding(start = 8.dp))
                }
            }
            item("alias") {
                OutlinedTextField(
                    isian.teksAlias, { isian.teksAlias = it }, Modifier.fillMaxWidth(), enabled = !tunggu, label = { Text("Nama lain") },
                    supportingText = { Text("Pisahkan dengan koma. Ikut dicari di ReelOFF.") }, isError = isian.salah != null && isian.bio.trim().length <= MAKS_BIO,
                )
            }
            item("bio") {
                OutlinedTextField(
                    isian.bio, { isian.bio = it }, Modifier.fillMaxWidth(), enabled = !tunggu, label = { Text("Bio") }, minLines = 4,
                    supportingText = { Text("${isian.bio.trim().length} dari $MAKS_BIO huruf") }, isError = isian.bio.trim().length > MAKS_BIO,
                )
            }
            item("simpan") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    isian.salah?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button(
                        { vm.simpanPemeran(isian) }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = !tunggu && isian.berubah && isian.salah == null,
                    ) { Text(isian.kerja ?: "Simpan", textAlign = TextAlign.Center) }
                }
            }
        }
    }
    lihat?.let { FotoPenuh(sumberFoto(isian, it, "asli"), "${it.lebar} x ${it.tinggi}") { lihat = null } }
}

/** Foto asli sepenuh layar; cubit untuk memperbesar, geser untuk memindah. */
@Composable
private fun FotoPenuh(sumber: Any, keterangan: String, saatTutup: () -> Unit) =
    Dialog(saatTutup, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var zoom by remember { mutableFloatStateOf(1f) }
        var geser by remember { mutableStateOf(Offset.Zero) }
        var gagal by remember { mutableStateOf(false) }
        val k = LocalContext.current
        // Surface supaya tombol dan teksnya ikut warna tema; Dialog tidak membawanya.
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerHighest) { Box(Modifier.fillMaxSize()) {
            AsyncImage(
                // Tanpa ini gambar dikecilkan ke ukuran layar dan buram saat diperbesar.
                remember(sumber) { ImageRequest.Builder(k).data(sumber).size(Size.ORIGINAL).build() }, "Foto ukuran asli", Gambar.pemuat(k),
                Modifier.fillMaxSize().clipToBounds()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, cubit, _ ->
                            zoom = (zoom * cubit).coerceIn(1f, 8f)
                            val x = size.width * (zoom - 1) / 2
                            val y = size.height * (zoom - 1) / 2
                            geser = Offset((geser.x + pan.x).coerceIn(-x, x), (geser.y + pan.y).coerceIn(-y, y))
                        }
                    }
                    .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = geser.x; translationY = geser.y },
                contentScale = ContentScale.Fit, onError = { gagal = true },
            )
            if (gagal) Text("Foto tidak bisa dimuat. Periksa internet, lalu buka lagi.", Modifier.align(Alignment.Center).padding(32.dp), textAlign = TextAlign.Center)
            TombolIkon(R.drawable.lucide_x, "Tutup foto", Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp), saatKlik = saatTutup)
            Text(keterangan, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp), style = MaterialTheme.typography.bodySmall)
        } }
    }
