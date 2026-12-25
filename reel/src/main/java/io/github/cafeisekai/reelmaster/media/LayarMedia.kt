package io.github.cafeisekai.reelmaster.media

import androidx.compose.runtime.Composable
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel

/** Media ReelOFF di tab File. [saatPilihLokasi] membuka pemilih lokasi. */
@Composable
fun LayarMedia(saatPilihLokasi: () -> Unit) = LayarReel("Media ReelOFF", saatJudul = saatPilihLokasi) {
    Kosong(R.drawable.lucide_clapperboard, "Belum ada isi", "Bagian ini sedang dikerjakan.")
}
