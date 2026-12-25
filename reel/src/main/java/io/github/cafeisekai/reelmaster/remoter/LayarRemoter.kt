package io.github.cafeisekai.reelmaster.remoter

import androidx.compose.runtime.Composable
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel

@Composable
fun LayarRemoter() = LayarReel("Remoter") {
    Kosong(R.drawable.lucide_list_checks, "Belum ada job", "Bagian ini sedang dikerjakan.")
}
