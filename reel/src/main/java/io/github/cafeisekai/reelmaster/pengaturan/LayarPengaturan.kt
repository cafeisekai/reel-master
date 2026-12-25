package io.github.cafeisekai.reelmaster.pengaturan

import androidx.compose.runtime.Composable
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.SusunanKartu

/** Halaman Pengaturan milik Reel Master, untuk Kemudi.bukaPengaturan. */
object Halaman {
    const val KUNCI_ADMIN = "kunci-admin"
    const val AKUN_IA = "akun-ia"
    const val REMOTER = "remoter"
    const val PRESET = "preset"
    const val TENTANG = "tentang"
}

/** Halaman pengaturan bawaan KArchiver yang dibuka dari sini. Layarnya ada di modul app. */
enum class HalamanKArchiver { TAMPILAN, FILE, ARSIP, PENCARIAN, PENYIMPANAN, AKSES_TINGGI, TENTANG }

@Composable
fun LayarPengaturan(bukaKArchiver: (HalamanKArchiver) -> Unit) = LayarReel("Pengaturan") { sela ->
    KolomGulir(sela) {
        SusunanKartu {
            BarisKartu("Tampilan", 0, 1, ikon = R.drawable.lucide_palette) { bukaKArchiver(HalamanKArchiver.TAMPILAN) }
        }
    }
}
