package io.github.cafeisekai.reelmaster.kerangka

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kerneldroid.karchiver.data.SettingsRepository
import com.kerneldroid.karchiver.data.VolumeStats
import com.kerneldroid.karchiver.data.loadVolumeStats
import com.kerneldroid.karchiver.data.storage.AppVolume
import com.kerneldroid.karchiver.data.storage.VolumeKind
import com.kerneldroid.karchiver.data.storage.loadAppVolumes
import com.kerneldroid.karchiver.presentation.MintaBerkas
import com.kerneldroid.karchiver.presentation.RootRoute
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pemilih lokasi tab File. Semua isi menu samping KArchiver ada di sini. */
@Composable
fun LembarLokasi(sekarang: Lokasi, saatTutup: () -> Unit, saatLokasi: (Lokasi, MintaBerkas?) -> Unit) {
    val konteks = LocalContext.current
    val repo = remember { SettingsRepository(konteks.applicationContext) }
    val favorit by repo.favoriteOrder.collectAsStateWithLifecycle(emptyList())
    val simpanan by produceState(emptyList<Pair<AppVolume, VolumeStats?>>()) {
        value = withContext(Dispatchers.IO) {
            val isi = loadVolumeStats(konteks).associateBy { it.path }
            loadAppVolumes(konteks).map { it to isi[it.root.absolutePath] }
        }
    }
    Lembar("Pilih lokasi", saatTutup) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val lokasi = buildList<@Composable (Int, Int) -> Unit> {
                add { i, n ->
                    BarisKartu("Media ReelOFF", i, n, ikon = R.drawable.lucide_clapperboard, terpilih = sekarang == Lokasi.MEDIA) { saatLokasi(Lokasi.MEDIA, null) }
                }
                simpanan.forEach { (v, s) ->
                    add { i, n ->
                        BarisKartu(
                            if (v.isPrimary) "Penyimpanan HP" else v.label, i, n,
                            keterangan = s?.let { "${teksUkuran(it.usedBytes)} dari ${teksUkuran(it.totalBytes)} terpakai" },
                            ikon = if (v.isPrimary) R.drawable.lucide_smartphone else if (v.kind == VolumeKind.USB) R.drawable.lucide_usb else R.drawable.lucide_memory_stick,
                            belakang = s?.takeIf { it.totalBytes > 0 }?.let {
                                { LinearProgressIndicator({ it.usedBytes.toFloat() / it.totalBytes }, Modifier.widthIn(max = 56.dp)) }
                            },
                        ) { saatLokasi(Lokasi.PENYIMPANAN, MintaBerkas(RootRoute.BROWSER, volume = v)) }
                    }
                }
                add { i, n ->
                    BarisKartu("File Termux", i, n, ikon = R.drawable.lucide_square_terminal, terpilih = sekarang == Lokasi.FILE_TERMUX) { saatLokasi(Lokasi.FILE_TERMUX, null) }
                }
            }
            SusunanKartu { lokasi.forEachIndexed { i, baris -> baris(i, lokasi.size) } }

            JudulBagian("Pintasan")
            val pintasan = listOf(
                Triple("Terbaru", R.drawable.lucide_clock, RootRoute.RECENTS),
                Triple("Riwayat", R.drawable.lucide_history, RootRoute.HISTORY),
                Triple("Proses", R.drawable.lucide_activity, RootRoute.PROCESSES),
                Triple("Tempat sampah", R.drawable.lucide_trash_2, RootRoute.TRASH),
                Triple("Ringkasan penyimpanan", R.drawable.lucide_house, RootRoute.HOME),
            )
            SusunanKartu {
                pintasan.forEachIndexed { i, (nama, ikon, rute) ->
                    BarisKartu(nama, i, pintasan.size, ikon = ikon) { saatLokasi(Lokasi.PENYIMPANAN, MintaBerkas(rute)) }
                }
            }

            JudulBagian("Favorit")
            SusunanKartu {
                if (favorit.isEmpty()) BarisKartu("Belum ada favorit", 0, 1, keterangan = "Buka sebuah folder, lalu ketuk bintangnya.", ikon = R.drawable.lucide_star, aktif = false) {}
                favorit.forEachIndexed { i, jalur ->
                    BarisKartu(File(jalur).name.ifEmpty { jalur }, i, favorit.size, keterangan = File(jalur).parent, ikon = R.drawable.lucide_star) {
                        saatLokasi(Lokasi.PENYIMPANAN, MintaBerkas(RootRoute.BROWSER, jalur = File(jalur)))
                    }
                }
            }
        }
    }
}
