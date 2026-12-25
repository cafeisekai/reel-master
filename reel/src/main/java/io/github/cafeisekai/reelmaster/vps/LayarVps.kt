package io.github.cafeisekai.reelmaster.vps

import androidx.compose.runtime.Composable
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel

@Composable
fun LayarVps() = LayarReel("VPS") {
    Kosong(R.drawable.lucide_server, "Belum ada data", "Bagian ini sedang dikerjakan.")
}
