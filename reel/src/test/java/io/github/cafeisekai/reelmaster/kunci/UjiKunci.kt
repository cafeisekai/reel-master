package io.github.cafeisekai.reelmaster.kunci

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.UjiLayar
import io.github.cafeisekai.reelmaster.brankasUji
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UjiKunci : UjiLayar() {
    @Test
    fun aturan_dua_menit() {
        var kini = 0L
        var nyala = true
        val a = AturanKunci({ nyala }, { kini })
        assertTrue("terkunci saat dibuka", a.terkunci)
        a.buka(); a.keLatar(); kini += AturanKunci.BATAS_MS; a.keDepan()
        assertFalse("tepat dua menit belum terkunci", a.terkunci)
        a.keLatar(); kini += AturanKunci.BATAS_MS + 1; a.keDepan()
        assertTrue(a.terkunci)
        a.buka(); nyala = false; a.keLatar(); kini += 10 * AturanKunci.BATAS_MS; a.keDepan()
        assertFalse("mati = tidak pernah terkunci", a.terkunci)
    }

    @Test
    fun brankas_menyimpan_terenkripsi() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val b = brankasUji(app)
        b.simpan("kunci_admin", "rahasia-sekali")
        assertEquals("rahasia-sekali", b.ambil("kunci_admin"))
        val mentah = app.getSharedPreferences("reel_brankas", 0).all
        assertFalse(mentah.toString().contains("rahasia"))
        // Isi yang dipindah ke nama lain tidak bisa dibuka.
        app.getSharedPreferences("reel_brankas", 0).edit().putString("lain", mentah["kunci_admin"] as String).commit()
        assertNull(b.ambil("lain"))
        b.hapus("kunci_admin")
        assertNull(b.ambil("kunci_admin"))
    }

    @Test
    fun potret_komponen_dasar() {
        pasang {
            LayarReel("Media ReelOFF", keterangan = "128 media", saatJudul = {}, aksi = {
                TombolIkon(R.drawable.lucide_search, "Cari") {}
                TombolIkon(R.drawable.lucide_sliders_horizontal, "Urutan dan filter", titik = true) {}
            }) { sela ->
                KolomGulir(sela) {
                    JudulBagian("Umum")
                    SusunanKartu {
                        BarisKartu("Tampilan", 0, 3, keterangan = "Tema, warna, dan ukuran", ikon = R.drawable.lucide_palette) {}
                        BarisSaklar("Kunci sidik jari", true, 1, 3, "Terkunci setelah 2 menit di latar", R.drawable.lucide_fingerprint) {}
                        BarisKartu("File dan arsip", 2, 3, ikon = R.drawable.lucide_file_archive) {}
                    }
                }
            }
        }
        potret("dasar")
    }
}
