package io.github.cafeisekai.reelmaster.pembaruan

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.cafeisekai.reelmaster.UjiLayar
import io.github.cafeisekai.reelmaster.pengaturan.tunggu
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h780dp-xhdpi")
class UjiPembaruan : UjiLayar() {
    @get:Rule
    val sementara = TemporaryFolder()

    private val server by lazy { RilisTiruan(sementara.newFolder("pembaruan")) }
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @After
    fun mati() {
        Pembaruan.ganti(null)
        server.tutup()
    }

    private fun ada(teks: String) = layar.onAllNodesWithText(teks, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun lembar_dari_tawaran_sampai_gagal_dua_kali() {
        val a = server.alur()
        Pembaruan.ganti(a)
        pasang { PembaruanHost() }
        Pembaruan.cekSekarang()
        layar.tunggu { ada("Versi 1.1.0") }
        potretSemua("baru-tawaran")
        layar.onNodeWithText("Unduh").performClick()
        layar.tunggu { a.tampilan.value.tahap == Tahap.SIAP && ada("Sudah diunduh") }
        layar.onNodeWithText(PESAN_PLAY_PROTECT).assertExists()
        potretSemua("baru-siap")
        repeat(2) { i ->
            layar.onNodeWithText(if (i == 0) "Pasang" else "Pasang lagi").performClick()
            layar.tunggu { server.pemasang.dipasang.size == i + 1 && ada("Menunggu sistem") }
            if (i == 0) potretSemua("baru-memasang")
            layar.runOnUiThread { server.pemasang.jawab!!(HasilPasang.Dibatalkan) }
            layar.tunggu { ada("tidak perlu diunduh ulang") }
            if (i == 0) {
                assertFalse(ada("Pasang lewat pemasang sistem"))
                potretSemua("baru-gagal")
            }
        }
        potretSemua("baru-gagal-dua-kali")
        layar.onNodeWithText("Pasang lewat pemasang sistem").performClick()
        layar.tunggu { server.pemasang.sistem.size == 1 }
        assertEquals(1, server.apk.size)
    }

    @Test
    fun lembar_izin_dan_unduhan_terputus() {
        val a = server.alur()
        Pembaruan.ganti(a)
        server.putus = true
        runBlocking {
            a.cekSekarang()
            a.unduh()
        }
        pasang { PembaruanHost() }
        layar.tunggu { ada("Lanjutkan unduhan") }
        potretSemua("baru-terputus")
        layar.onNodeWithText("Lanjutkan unduhan", substring = true).performClick()
        layar.tunggu { a.tampilan.value.tahap == Tahap.SIAP && ada("Sudah diunduh") }
        server.pemasang.boleh = false
        layar.onNodeWithText("Pasang").performClick()
        layar.tunggu { ada("Buka setelan") }
        potretSemua("baru-izin")
    }

    @Test
    fun notifikasi_setelah_diganti_versi_baru() {
        val a = server.alur()
        Pembaruan.ganti(a)
        a.rapikan()
        server.pemasang.versi = 10100
        SudahDiperbarui().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        layar.setContent { }
        layar.tunggu { nm.allNotifications.isNotEmpty() }
        assertEquals("Reel Master sudah diperbarui", shadowOf(nm.allNotifications.single()).contentTitle.toString())
    }
}
