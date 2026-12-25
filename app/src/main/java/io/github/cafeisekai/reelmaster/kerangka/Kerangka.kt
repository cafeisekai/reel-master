package io.github.cafeisekai.reelmaster.kerangka

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kerneldroid.karchiver.presentation.KArchiverRoot
import com.kerneldroid.karchiver.presentation.MintaBerkas
import com.kerneldroid.karchiver.presentation.browser.BrowserViewModel
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.Tab
import io.github.cafeisekai.reelmaster.media.LayarMedia
import io.github.cafeisekai.reelmaster.pembaruan.Pembaruan
import io.github.cafeisekai.reelmaster.pembaruan.PembaruanHost
import io.github.cafeisekai.reelmaster.pengaturan.HalamanKArchiver
import io.github.cafeisekai.reelmaster.pengaturan.LayarPengaturan
import io.github.cafeisekai.reelmaster.remoter.LayarRemoter
import io.github.cafeisekai.reelmaster.termux.LayarFileTermux
import io.github.cafeisekai.reelmaster.termux.LayarTermux
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Titik
import io.github.cafeisekai.reelmaster.vps.LayarVps
import java.io.File

enum class Lokasi { MEDIA, PENYIMPANAN, FILE_TERMUX }

private data class Tombol(val tab: Tab, val nama: String, val ikon: Int)

private val TOMBOL = listOf(
    Tombol(Tab.FILE, "File", R.drawable.lucide_folder),
    Tombol(Tab.REMOTER, "Remoter", R.drawable.lucide_cloud_download),
    Tombol(Tab.TERMUX, "Termux", R.drawable.lucide_terminal),
    Tombol(Tab.VPS, "VPS", R.drawable.lucide_server),
    Tombol(Tab.PENGATURAN, "Pengaturan", R.drawable.lucide_settings),
)

/** Tinggi NavigationBar Material 3. */
private val TINGGI_BILAH = 80.dp

/** Lima tab dan bilah bawah. Tiap tab ingat posisi terakhirnya lewat SaveableStateHolder. */
@Composable
fun Kerangka(fileMasuk: File?, saatFileMasuk: () -> Unit) {
    val kemudi = Reel.kemudi
    val vm: BrowserViewModel = viewModel()
    val simpan = rememberSaveableStateHolder()
    var lokasi by rememberSaveable { mutableStateOf(Lokasi.MEDIA) }
    var minta by remember { mutableStateOf<MintaBerkas?>(null) }
    var pilihLokasi by rememberSaveable { mutableStateOf(false) }
    var kArchiver by rememberSaveable { mutableStateOf<HalamanKArchiver?>(null) }

    LaunchedEffect(fileMasuk) {
        if (fileMasuk != null) {
            lokasi = Lokasi.PENYIMPANAN
            kemudi.ke(Tab.FILE)
        }
    }

    // Permintaan halaman Pengaturan harus menang atas halaman KArchiver yang masih terbuka.
    LaunchedEffect(kemudi.mintaPengaturan) { if (kemudi.mintaPengaturan != null) kArchiver = null }
    LaunchedEffect(Unit) { Pembaruan.cekOtomatis() }

    BackHandler(enabled = kemudi.tab != Tab.FILE || lokasi != Lokasi.MEDIA) {
        if (kemudi.tab != Tab.FILE) kemudi.ke(Tab.FILE) else lokasi = Lokasi.MEDIA
    }

    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bilah = !kemudi.sembunyikanBilah
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        // Tinggi bilah dianggap sudah terpakai, supaya papan ketik tidak mendorong isi dua kali.
        val isi = if (bilah) Modifier.consumeWindowInsets(PaddingValues(bottom = TINGGI_BILAH + inset)) else Modifier
        Box(Modifier.weight(1f).then(isi)) {
            simpan.SaveableStateProvider(kemudi.tab) {
                when (kemudi.tab) {
                    Tab.FILE -> SimpanLokasi(lokasi) {
                        when (lokasi) {
                            Lokasi.MEDIA -> LayarMedia { pilihLokasi = true }
                            Lokasi.FILE_TERMUX -> LayarFileTermux { pilihLokasi = true }
                            Lokasi.PENYIMPANAN -> {
                                val keadaan by vm.state.collectAsStateWithLifecycle()
                                LaunchedEffect(keadaan.isSelectionMode) { kemudi.sembunyikanBilah = keadaan.isSelectionMode }
                                KArchiverRoot(
                                    vm = vm, minta = minta, saatRuteDibuka = { minta = null },
                                    saatPilihLokasi = { pilihLokasi = true }, saatSelesai = { lokasi = Lokasi.MEDIA },
                                    incomingFile = fileMasuk, onIncomingHandled = saatFileMasuk,
                                )
                            }
                        }
                    }
                    Tab.REMOTER -> LayarRemoter()
                    Tab.TERMUX -> LayarTermux()
                    Tab.VPS -> LayarVps()
                    Tab.PENGATURAN -> kArchiver.let { h ->
                        if (h == null) LayarPengaturan { kArchiver = it }
                        else {
                            BackHandler { kArchiver = null }
                            PengaturanKArchiver(h, vm) { kArchiver = null }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(bilah) { BilahBawah() }
    }

    PembaruanHost()

    if (pilihLokasi) LembarLokasi(
        lokasi, saatTutup = { pilihLokasi = false },
        saatLokasi = { l, m ->
            pilihLokasi = false
            if (l == Lokasi.PENYIMPANAN) vm.clearSelection()
            minta = m?.copy(lanjut = lokasi != Lokasi.PENYIMPANAN)
            lokasi = l
        },
    )
}

@Composable
private fun SimpanLokasi(lokasi: Lokasi, isi: @Composable () -> Unit) {
    val s = rememberSaveableStateHolder()
    s.SaveableStateProvider(lokasi, isi)
}

@Composable
private fun BilahBawah() {
    val kemudi = Reel.kemudi
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        TOMBOL.forEach { t ->
            val terpilih = kemudi.tab == t.tab
            val titik = t.tab == Tab.REMOTER && kemudi.remoterMenunggu
            NavigationBarItem(
                selected = terpilih,
                onClick = { kemudi.ke(t.tab) },
                modifier = if (titik) Modifier.semantics { stateDescription = "Ada job yang menunggu kamu" } else Modifier,
                icon = {
                    // Termux di tengah sedikit lebih menonjol. Digambar di luar batas ikon supaya labelnya tetap sejajar.
                    if (t.tab == Tab.TERMUX && !terpilih) {
                        val pil = MaterialTheme.colorScheme.primaryContainer
                        Ikon(t.ikon, null, Modifier.size(24.dp).drawBehind {
                            val besar = Size(56.dp.toPx(), 32.dp.toPx())
                            drawRoundRect(pil, Offset(center.x - besar.width / 2, center.y - besar.height / 2), besar, CornerRadius(besar.height / 2))
                        }, MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    else Box {
                        Ikon(t.ikon, null)
                        if (titik) Titik(Modifier.align(Alignment.TopEnd).padding(start = 2.dp), MaterialTheme.colorScheme.error)
                    }
                },
                label = { Text(t.nama, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, letterSpacing = 0.sp) },
            )
        }
    }
}
