package io.github.cafeisekai.reelmaster.termux

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel

/** Penyambungan pertama kali, tiga langkah. */
@Composable
fun LayarPanduan(p: PengelolaSesi, saatKembali: (() -> Unit)?, saatSelesai: () -> Unit) {
    val konteks = LocalContext.current
    var terpasang by remember { mutableStateOf(termuxTerpasang(konteks)) }
    var boleh by remember { mutableStateOf(bolehMenjalankan(konteks)) }
    var disalin by rememberSaveable { mutableStateOf(false) }
    var diuji by rememberSaveable { mutableStateOf(false) }
    var lupakan by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        terpasang = termuxTerpasang(konteks)
        boleh = bolehMenjalankan(konteks)
        onPauseOrDispose {}
    }
    val perintah = remember { perintahPenyambungan(KunciSsh.barisPublik(KunciSsh.ambil(Reel.brankas))) }
    val uji = mintaIzinTermux { diizinkan ->
        boleh = diizinkan
        diuji = true
        p.ujiSambungan()
    }
    // Uji berhasil saat panduan dibuka dari menu: kembali ke terminal.
    if (diuji && !p.sedangUji && p.galatUji == null && p.siap.nilai) androidx.compose.runtime.LaunchedEffect(Unit) { saatSelesai() }

    LayarReel("Termux", keterangan = "Sambungkan pertama kali", saatKembali = saatKembali) { sela ->
        KolomGulir(sela) {
            Text(
                "Terminal di sini menjalankan Termux asli lewat sambungan di dalam HP. Cukup disiapkan sekali.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Langkah(1, "Pasang Termux", terpasang) {
                if (terpasang) Keterangan("Termux sudah terpasang.")
                else {
                    Keterangan("Termux belum terpasang. Pasang dari GitHub atau F-Droid, bukan dari Play Store: versi Play Store sudah lama tidak sama.")
                    Tombol("Unduh Termux") { bukaUnduhan(konteks) }
                }
            }
            Langkah(2, "Tempel perintah di Termux", false) {
                Keterangan("Salin, buka Termux, tahan layarnya lalu pilih Paste, kemudian tekan Enter. Tunggu sampai muncul tulisan \"Siap\". Aman ditempel berulang.")
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        perintah, Modifier.padding(12.dp), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tombol(if (disalin) "Tersalin" else "Salin perintah") {
                        salin(konteks, perintah)
                        disalin = true
                    }
                    FilledTonalButton(onClick = { bukaTermux(konteks) }, enabled = terpasang, modifier = Modifier.heightIn(min = 48.dp)) { Text("Buka Termux") }
                }
            }
            Langkah(3, "Izinkan dan uji", false) {
                Keterangan(
                    if (boleh) "Izin menjalankan perintah di Termux sudah diberikan."
                    else "Saat ditanya, izinkan Reel Master menjalankan perintah di Termux supaya server bisa dinyalakan otomatis."
                )
                val galat = p.galatUji
                if (galat != null) Text(galat, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                if (p.ujiSidikBerubah) TextButton({ lupakan = true }, Modifier.heightIn(min = 48.dp)) { Text("Lupakan sidik lama") }
                Button(onClick = uji, enabled = terpasang && !p.sedangUji, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (p.sedangUji) "Menguji…" else "Uji sambungan")
                }
            }
        }
    }
    if (lupakan) DialogYakin(
        "Lupakan sidik lama?", PESAN_LUPAKAN, "Lupakan", bahaya = true, saatTutup = { lupakan = false },
    ) {
        lupakan = false
        p.lupakanSidik()
    }
}

private fun salin(konteks: Context, teks: String) =
    konteks.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Perintah Termux", teks))

@Composable
private fun Keterangan(teks: String) =
    Text(teks, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Tombol(teks: String, saatKlik: () -> Unit) =
    Button(onClick = saatKlik, modifier = Modifier.heightIn(min = 48.dp)) { Text(teks) }

@Composable
private fun Langkah(nomor: Int, judul: String, selesai: Boolean, isi: @Composable () -> Unit) = Kartu {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            if (selesai) Ikon(R.drawable.lucide_check, "Selesai", Modifier.size(18.dp), MaterialTheme.colorScheme.onPrimaryContainer)
            else Text("$nomor", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
        }
        Text(judul, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
    }
    isi()
}
