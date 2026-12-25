package io.github.cafeisekai.reelmaster.pembaruan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.teksUkuran

const val PESAN_PLAY_PROTECT = "Bila Play Protect muncul, pilih pindai atau tetap pasang. Kalau gagal, tekan Pasang lagi."

/** Lembar tawaran, progres, dan kegagalan pembaruan. Dipasang sekali oleh kerangka. */
@Composable
fun PembaruanHost() {
    val t by Pembaruan.tampilan.collectAsState()
    LifecycleResumeEffect(t.perluIzin) {
        if (t.perluIzin) Pembaruan.lanjutkanSetelahIzin()
        onPauseOrDispose { }
    }
    val r = t.rilis
    if (!t.lembar || r == null) return
    Lembar("Versi ${r.versi}", Pembaruan::nanti) { IsiPembaruan(t, r) }
}

@Composable
private fun IsiPembaruan(t: Tampilan, r: Rilis) = Column(
    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    @Composable
    fun utama(teks: String, klik: () -> Unit) = Button(klik, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(teks) }

    @Composable
    fun kedua(teks: String, klik: () -> Unit) = TextButton(klik, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(teks) }

    @Composable
    fun isi(teks: String) = Text(teks, style = MaterialTheme.typography.bodyMedium)

    @Composable
    fun salah(teks: String) = Text(teks, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)

    if (t.perluIzin) {
        isi("Android perlu izin \"Pasang aplikasi tak dikenal\" untuk Reel Master. Nyalakan, lalu kembali ke sini; pemasangan berlanjut sendiri.")
        utama("Buka setelan", Pembaruan::izinkan)
        kedua("Nanti", Pembaruan::nanti)
        return@Column
    }
    when (t.tahap) {
        Tahap.KOSONG -> Unit
        Tahap.TAWARAN -> {
            r.catatan.forEach { isi("•  $it") }
            isi("Ukuran ${teksUkuran(r.ukuran)}.")
            t.galat?.let { salah(it) }
            val sebagian = t.diunduh > 0
            utama(if (sebagian) "Lanjutkan unduhan (${t.diunduh * 100 / r.ukuran}%)" else "Unduh", Pembaruan::unduh)
            kedua("Nanti", Pembaruan::nanti)
        }
        Tahap.MENGUNDUH -> {
            isi("Mengunduh ${teksUkuran(t.diunduh)} dari ${teksUkuran(r.ukuran)}")
            LinearProgressIndicator(progress = { (t.diunduh.toFloat() / r.ukuran).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            OutlinedButton(Pembaruan::jeda, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Jeda") }
            kedua("Sembunyikan", Pembaruan::nanti)
        }
        Tahap.SIAP -> {
            isi("Sudah diunduh dan diperiksa.")
            isi(PESAN_PLAY_PROTECT)
            utama("Pasang", Pembaruan::pasang)
            kedua("Nanti", Pembaruan::nanti)
        }
        Tahap.MEMASANG -> {
            isi("Menunggu sistem memasang. Aplikasi akan tertutup sendiri bila berhasil.")
            LinearProgressIndicator(Modifier.fillMaxWidth())
            isi(PESAN_PLAY_PROTECT)
            OutlinedButton(Pembaruan::pasang, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Pasang lagi") }
            kedua("Sembunyikan", Pembaruan::nanti)
        }
        Tahap.GAGAL -> {
            salah(t.galat ?: "Pemasangan gagal.")
            isi("Berkasnya masih tersimpan, tidak perlu diunduh ulang.")
            isi(PESAN_PLAY_PROTECT)
            utama("Pasang lagi", Pembaruan::pasang)
            if (t.gagalPasang >= 2) OutlinedButton(Pembaruan::pasangSistem, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Pasang lewat pemasang sistem") }
            kedua("Nanti", Pembaruan::nanti)
        }
    }
}
