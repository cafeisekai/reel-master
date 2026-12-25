package io.github.cafeisekai.reelmaster.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R

// Komponen dasar yang meniru KArchiver: pita atas, panel bersudut bundar, kartu bersusun.

/** Ikon Lucide (res/drawable/lucide_*). [ket] null = hiasan, tidak dibacakan. */
@Composable
fun Ikon(@DrawableRes id: Int, ket: String?, modifier: Modifier = Modifier.size(24.dp), warna: Color = LocalContentColor.current) =
    Icon(painterResource(id), ket, modifier, warna)

/** Tombol ikon 48 dp. */
@Composable
fun TombolIkon(@DrawableRes id: Int, ket: String, modifier: Modifier = Modifier, aktif: Boolean = true, titik: Boolean = false, saatKlik: () -> Unit) =
    IconButton(onClick = saatKlik, enabled = aktif, modifier = modifier) {
        Box {
            Ikon(id, ket)
            if (titik) Titik(Modifier.align(Alignment.TopEnd))
        }
    }

@Composable
fun Titik(modifier: Modifier = Modifier, warna: Color = MaterialTheme.colorScheme.primary) =
    Box(modifier.size(8.dp).background(warna, CircleShape))

/**
 * Kerangka satu layar. [saatJudul] membuat judul jadi pemilih lokasi (ada panah kecil).
 * [bilah] mengganti seluruh bilah atas (mode pilih, pencarian). [bawahJudul] di dalam pita atas, misalnya jalur folder.
 */
@Composable
fun LayarReel(
    judul: String,
    modifier: Modifier = Modifier,
    keterangan: String? = null,
    saatKembali: (() -> Unit)? = null,
    saatJudul: (() -> Unit)? = null,
    aksi: @Composable RowScope.() -> Unit = {},
    bilah: (@Composable () -> Unit)? = null,
    bawahJudul: @Composable () -> Unit = {},
    tombolApung: @Composable () -> Unit = {},
    pesan: @Composable () -> Unit = {},
    isi: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = tombolApung,
        snackbarHost = pesan,
        topBar = {
            Column {
                if (bilah != null) bilah() else TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(Color.Transparent, Color.Transparent),
                    navigationIcon = { if (saatKembali != null) TombolIkon(R.drawable.lucide_arrow_left, "Kembali", saatKlik = saatKembali) },
                    title = { Judul(judul, keterangan, saatJudul) },
                    actions = aksi,
                )
                bawahJudul()
            }
        },
    ) { sela ->
        Surface(
            modifier = Modifier.fillMaxSize().padding(top = sela.calculateTopPadding()),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = MaterialTheme.colorScheme.surface,
        ) { isi(PaddingValues(bottom = sela.calculateBottomPadding())) }
    }
}

@Composable
private fun Judul(judul: String, keterangan: String?, saatJudul: (() -> Unit)?) {
    val dasar = if (saatJudul == null) Modifier else Modifier
        .clip(RoundedCornerShape(12.dp))
        .combinedClickable(onClickLabel = "Pilih lokasi", onClick = saatJudul)
        .semantics { role = Role.DropdownList }
        .heightIn(min = 48.dp)
        .padding(horizontal = 4.dp)
    Column(dasar, verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(judul, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (saatJudul != null) Ikon(R.drawable.lucide_chevrons_up_down, null, Modifier.padding(start = 6.dp).size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (keterangan != null) Text(
            keterangan, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Isi layar yang digulir, berisi kelompok kartu (Pengaturan, VPS, formulir). */
@Composable
fun KolomGulir(sela: PaddingValues, isi: @Composable ColumnScope.() -> Unit) =
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 840.dp).verticalScroll(rememberScrollState())
                .padding(sela).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = isi,
        )
    }

@Composable
fun JudulBagian(teks: String, modifier: Modifier = Modifier) = Text(
    teks, modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
)

/** Ikon di dalam lingkaran, seperti baris folder KArchiver. */
@Composable
fun IkonBulat(@DrawableRes id: Int, wadah: Color = MaterialTheme.colorScheme.surfaceContainerHighest, warna: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Box(Modifier.size(44.dp).background(wadah, CircleShape), contentAlignment = Alignment.Center) { Ikon(id, null, Modifier.size(22.dp), warna) }

/**
 * Satu baris kartu dalam susunan. [urutan]/[jumlah] menentukan sudut bundar baris pertama dan terakhir.
 * Beri jarak antarbaris dengan [ListItemDefaults.SegmentedGap].
 */
@Composable
fun BarisKartu(
    judul: String,
    urutan: Int,
    jumlah: Int,
    modifier: Modifier = Modifier,
    keterangan: String? = null,
    @DrawableRes ikon: Int? = null,
    depan: (@Composable () -> Unit)? = null,
    belakang: (@Composable () -> Unit)? = null,
    terpilih: Boolean = false,
    aktif: Boolean = true,
    barisJudul: Int = 2,
    saatTahan: (() -> Unit)? = null,
    saatKlik: () -> Unit,
) = SegmentedListItem(
    onClick = saatKlik,
    modifier = modifier,
    enabled = aktif,
    onLongClick = saatTahan,
    shapes = ListItemDefaults.segmentedShapes(index = urutan, count = jumlah),
    colors = ListItemDefaults.segmentedColors(
        containerColor = if (terpilih) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ),
    contentPadding = PaddingValues(14.dp),
    leadingContent = depan ?: ikon?.let { { IkonBulat(it) } },
    trailingContent = belakang,
    supportingContent = keterangan?.let {
        { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    },
) { Text(judul, style = MaterialTheme.typography.titleMedium, maxLines = barisJudul, overflow = TextOverflow.Ellipsis) }

@Composable
fun BarisSaklar(
    judul: String, nyala: Boolean, urutan: Int, jumlah: Int, keterangan: String? = null,
    @DrawableRes ikon: Int? = null, aktif: Boolean = true, saatUbah: (Boolean) -> Unit,
) = BarisKartu(
    judul, urutan, jumlah, keterangan = keterangan, ikon = ikon, aktif = aktif,
    belakang = { Switch(checked = nyala, onCheckedChange = saatUbah, enabled = aktif) },
    saatKlik = { saatUbah(!nyala) },
)

/** Kelompok baris dengan jarak antarkartu yang benar. */
@Composable
fun SusunanKartu(modifier: Modifier = Modifier, isi: @Composable ColumnScope.() -> Unit) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), content = isi)

/** Kartu bebas untuk isi khusus (grafik, isian). */
@Composable
fun Kartu(modifier: Modifier = Modifier, warna: Color = MaterialTheme.colorScheme.surfaceContainerHigh, isi: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = warna) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = isi)
    }

/** Keadaan kosong, belum tersambung, atau gagal: apa yang terjadi dan apa yang bisa dilakukan. */
@Composable
fun Kosong(
    @DrawableRes ikon: Int, judul: String, teks: String, modifier: Modifier = Modifier,
    tombol: String? = null, saatTombol: () -> Unit = {},
) = Column(
    modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
        Ikon(ikon, null, Modifier.size(32.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(16.dp))
    Text(judul, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(4.dp))
    Text(teks, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    if (tombol != null) {
        Spacer(Modifier.height(16.dp))
        Button(onClick = saatTombol, modifier = Modifier.heightIn(min = 48.dp)) { Text(tombol) }
    }
}

@Composable
fun Memuat(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
