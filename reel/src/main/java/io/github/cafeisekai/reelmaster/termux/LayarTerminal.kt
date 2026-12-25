package io.github.cafeisekai.reelmaster.termux

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.TombolIkon

internal const val PESAN_LUPAKAN =
    "Sidik server berikutnya akan diterima dan dicatat. Lanjutkan hanya bila kamu tahu kenapa sidiknya berubah, misalnya Termux baru dipasang ulang."

@Composable
fun LayarTerminal(p: PengelolaSesi, saatPanduan: () -> Unit) {
    val kendali = remember { KendaliTerminal() }
    val aktif = p.aktif
    var menu by remember { mutableStateOf(false) }
    var cepat by rememberSaveable { mutableStateOf(false) }
    var urutkan by rememberSaveable { mutableStateOf(false) }
    var gantiNama by remember { mutableStateOf<SesiTab?>(null) }
    var tutup by remember { mutableStateOf<SesiTab?>(null) }
    var lupakan by rememberSaveable { mutableStateOf(false) }

    val papanKetik = WindowInsets.isImeVisible
    LaunchedEffect(papanKetik) { Reel.kemudi.sembunyikanBilah = papanKetik }
    DisposableEffect(Unit) { onDispose { Reel.kemudi.sembunyikanBilah = false } }
    LifecycleResumeEffect(aktif) {
        p.sambungBilaPerlu(aktif)
        onPauseOrDispose {}
    }

    LayarReel(
        "Termux",
        keterangan = aktif?.let { keteranganKeadaan(it.keadaan.jenis) },
        aksi = {
            TombolIkon(R.drawable.lucide_zap, "Perintah cepat") { cepat = true }
            TombolIkon(R.drawable.lucide_keyboard, "Papan ketik", aktif = aktif != null) { kendali.papanKetik(!papanKetik) }
            Box {
                TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu lainnya") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    fun butir(teks: String, aktifkan: Boolean = true, kerja: () -> Unit) = @Composable {
                        DropdownMenuItem({ Text(teks) }, {
                            menu = false
                            kerja()
                        }, enabled = aktifkan)
                    }
                    butir("Ganti nama sesi", aktif != null) { gantiNama = aktif }()
                    butir("Tutup sesi", aktif != null) { tutup = aktif }()
                    butir("Atur baris tombol") { urutkan = true }()
                    butir("Panduan penyambungan") { saatPanduan() }()
                    butir("Lupakan sidik server", p.sidik.nilai.isNotEmpty()) { lupakan = true }()
                }
            }
        },
        bawahJudul = { BarisSesi(p, saatMenu = { p.pilih(it); menu = true }) },
    ) { sela ->
        Column(Modifier.fillMaxSize().padding(sela).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (aktif == null) {
                    Kosong(R.drawable.lucide_square_terminal, "Tidak ada sesi", "Semua sesi sudah ditutup.", tombol = "Sesi baru") {
                        p.pilih(p.tambah())
                    }
                } else {
                    TampilanTerminal(
                        p, aktif, kendali,
                        latar = MaterialTheme.colorScheme.surface,
                        teks = MaterialTheme.colorScheme.onSurface,
                        kursor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, top = 12.dp),
                    )
                    KartuKeadaan(p, aktif, saatLupakan = { lupakan = true }, saatPanduan = saatPanduan, Modifier.align(Alignment.BottomCenter))
                }
            }
            BarisTombol(p, kendali)
        }
    }

    if (cepat) LembarPerintahCepat(p, saatTutup = { cepat = false })
    if (urutkan) LembarTombol(p, saatTutup = { urutkan = false })
    gantiNama?.let { t ->
        DialogTeks("Ganti nama sesi", awal = t.nama, saatTutup = { gantiNama = null }) {
            p.gantiNama(t, it)
            gantiNama = null
        }
    }
    tutup?.let { t ->
        val hidup = t.keadaan.jenis == Jenis.TERSAMBUNG
        DialogYakin(
            "Tutup sesi ${t.nama}?",
            if (hidup) "Program yang sedang berjalan di sesi ini dihentikan."
            else "Tab ditutup. Karena belum tersambung, sesi tmux di Termux (bila ada) tidak ikut dihentikan.",
            "Tutup", bahaya = hidup, saatTutup = { tutup = null },
        ) {
            p.tutup(t)
            p.sambungBilaPerlu()
            tutup = null
        }
    }
    if (lupakan) DialogYakin(
        "Lupakan sidik lama?",
        PESAN_LUPAKAN, "Lupakan", bahaya = true, saatTutup = { lupakan = false },
    ) {
        lupakan = false
        p.lupakanSidik()
    }
}

private fun keteranganKeadaan(j: Jenis) = when (j) {
    Jenis.BELUM, Jenis.MENYAMBUNG -> "Menyambung…"
    Jenis.TERSAMBUNG -> "Tersambung"
    Jenis.PUTUS -> "Terputus"
    Jenis.SELESAI -> "Sesi selesai"
    Jenis.GAGAL, Jenis.KUNCI, Jenis.SIDIK -> "Tidak tersambung"
}

@Composable
private fun BarisSesi(p: PengelolaSesi, saatMenu: (SesiTab) -> Unit) {
    val gulir = rememberLazyListState()
    val urutan = p.tab.indexOf(p.aktif)
    LaunchedEffect(urutan, p.tab.size) { if (urutan >= 0) gulir.animateScrollToItem(urutan) }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = gulir, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(p.tab, key = { System.identityHashCode(it) }) { t ->
                val terpilih = t === p.aktif
                Box(
                    Modifier.heightIn(min = 48.dp).widthIn(min = 72.dp, max = 180.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (terpilih) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .combinedClickable(onLongClickLabel = "Ganti nama atau tutup", onLongClick = { saatMenu(t) }) { p.pilih(t) }
                        .semantics { role = Role.Tab; selected = terpilih }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t.nama, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        TombolIkon(R.drawable.lucide_plus, "Sesi baru") { p.pilih(p.tambah()) }
    }
}

/** Apa yang terjadi bila tidak tersambung, dan jalan keluarnya. */
@Composable
private fun KartuKeadaan(p: PengelolaSesi, t: SesiTab, saatLupakan: () -> Unit, saatPanduan: () -> Unit, modifier: Modifier) {
    val k = t.keadaan
    if (k.jenis == Jenis.BELUM || k.jenis == Jenis.TERSAMBUNG) return
    val konteks = LocalContext.current
    val izinkan = mintaIzinTermux(bukaSetelanBilaDitolak = true) { if (it) p.sambung(t) }
    Surface(
        modifier.fillMaxWidth().padding(12.dp), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 3.dp,
    ) {
        // Bisa digulir: di layar pendek (papan ketik terbuka) tombolnya tetap terjangkau.
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val judul = when (k.jenis) {
                Jenis.MENYAMBUNG -> "Menyambung ke Termux…"
                Jenis.PUTUS -> "Terputus"
                Jenis.SELESAI -> "Sesi selesai"
                Jenis.SIDIK -> "Sidik server berubah"
                Jenis.KUNCI -> "Kunci ditolak"
                else -> "Belum tersambung"
            }
            Text(judul, style = MaterialTheme.typography.titleMedium)
            if (k.pesan.isNotEmpty()) Text(k.pesan, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (k.jenis == Jenis.MENYAMBUNG) return@Column
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val utama = Modifier.heightIn(min = 48.dp)
                when (k.jenis) {
                    Jenis.SIDIK -> Button(saatLupakan, utama) { Text("Lupakan sidik lama") }
                    Jenis.KUNCI -> {
                        Button(saatPanduan, utama) { Text("Buka panduan") }
                        TextButton({ p.sambung(t) }, utama) { Text("Coba lagi") }
                    }
                    Jenis.GAGAL -> {
                        Button({ p.sambung(t) }, utama) { Text("Coba lagi") }
                        TextButton({ bukaTermux(konteks) }, utama) { Text("Buka Termux") }
                        if (!bolehMenjalankan(konteks)) TextButton(izinkan, utama) { Text("Beri izin") }
                        TextButton(saatPanduan, utama) { Text("Panduan") }
                    }
                    else -> Button({ p.sambung(t) }, utama) { Text(if (k.jenis == Jenis.PUTUS) "Sambung lagi" else "Buka lagi") }
                }
            }
        }
    }
}

/** Dua baris berisi enam tombol; urutannya bisa diatur. */
@Composable
private fun BarisTombol(p: PengelolaSesi, kendali: KendaliTerminal) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 4.dp, vertical = 2.dp)) {
        p.tombol.chunked(6).forEach { baris ->
            Row(Modifier.fillMaxWidth()) {
                baris.forEach { t ->
                    val nyala = (t == TombolTambahan.CTRL && kendali.ctrl) || (t == TombolTambahan.ALT && kendali.alt)
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).padding(2.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (nyala) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
                            .combinedClickable(role = Role.Button) {
                                kendali.tombol(t) { p.aktif?.let(p::tempel) }
                            }
                            .semantics {
                                contentDescription = t.ket
                                if (t == TombolTambahan.CTRL || t == TombolTambahan.ALT) stateDescription = if (nyala) "Aktif" else "Mati"
                            }
                            .heightIn(min = 44.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val warna = if (nyala) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        if (t == TombolTambahan.TEMPEL) Ikon(R.drawable.lucide_clipboard_paste, null, warna = warna)
                        else Text(t.label, color = warna, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace, maxLines = 1)
                    }
                }
            }
        }
    }
}
