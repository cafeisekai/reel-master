package io.github.cafeisekai.reelmaster.termux

import androidx.compose.runtime.Composable
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel

@Composable
fun LayarTermux() = LayarReel("Termux") {
    Kosong(R.drawable.lucide_square_terminal, "Belum tersambung", "Bagian ini sedang dikerjakan.")
}

/** File Termux di tab File, lewat izin folder resmi (com.termux.documents). */
@Composable
fun LayarFileTermux(saatPilihLokasi: () -> Unit) = LayarReel("File Termux", saatJudul = saatPilihLokasi) {
    Kosong(R.drawable.lucide_folder_lock, "Belum ada izin", "Bagian ini sedang dikerjakan.")
}
