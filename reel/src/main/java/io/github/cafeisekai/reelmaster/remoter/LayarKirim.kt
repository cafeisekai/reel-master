package io.github.cafeisekai.reelmaster.remoter

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Layar konfirmasi sebelum file dikirim. */
internal class KeadaanKirim(val uri: List<Uri>) {
    var berkas by mutableStateOf<List<BerkasKirim>?>(null)
    var ditolak by mutableStateOf(emptyList<String>())

    /** Ada file yang izin bacanya hanya sementara. */
    var sementara by mutableStateOf(false)
    var batch by mutableStateOf("")
    var cekBatch by mutableStateOf<Pair<String, String?>?>(null)
    val opsi = KeadaanOpsi()

    suspend fun muat(sumber: SumberAndroid, izinkan: (Uri) -> Boolean) {
        if (berkas != null) return
        val hasil = mutableListOf<BerkasKirim>()
        val buruk = mutableListOf<String>()
        var pinjaman = false
        withContext(Dispatchers.IO) {
            for (u in uri) {
                try {
                    if (u.scheme == "content" && !izinkan(u)) pinjaman = true
                    val b = sumber.keterangan(u)
                    when {
                        b.ukuran > 0 -> hasil += b
                        b.ukuran == 0L -> buruk += "${b.nama} kosong"
                        else -> buruk += "${b.nama}: ukurannya tidak diketahui"
                    }
                } catch (_: Exception) {
                    buruk += "${u.lastPathSegment?.substringAfterLast('/') ?: "File"} tidak bisa dibaca"
                }
            }
        }
        ditolak = buruk
        sementara = pinjaman
        berkas = hasil
    }
}

@Composable
internal fun LayarKirim(k: KeadaanKirim) {
    LayarPenuh()
    val konteks = LocalContext.current.applicationContext
    val izin = mintaIzinNotifikasi()
    val tutup = {
        KeadaanRemoter.tampil = Tampil.Daftar
        KeadaanRemoter.kirim = null
    }
    BackHandler(onBack = tutup)
    LaunchedEffect(k) {
        k.muat(SumberAndroid(konteks)) { u ->
            runCatching { konteks.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        }
    }

    PeriksaBatch(k.batch, k.cekBatch) { k.cekBatch = it }

    LayarReel("Kirim file", saatKembali = tutup) { sela ->
        val berkas = k.berkas
        when {
            Reel.jaringan.kunci() == null -> Kosong(
                R.drawable.lucide_key_round, "Kunci Admin belum diisi", "Isi kunci Admin dulu sebelum mengirim file ke VPS.",
                Modifier.padding(sela), "Isi kunci Admin",
            ) { Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) }

            berkas == null -> Memuat()

            berkas.isEmpty() -> Kosong(
                R.drawable.lucide_triangle_alert, "Tidak ada file yang bisa dikirim", k.ditolak.joinToString("\n"), Modifier.padding(sela), "Tutup", tutup,
            )

            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp + sela.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                item("total") {
                    Text(
                        "${berkas.size} file, total ${teksUkuran(berkas.sumOf { it.ukuran })}. Hasilnya satu job.",
                        Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(berkas.size, key = { "$it-${berkas[it].uri}" }) { i ->
                    BarisKartu(berkas[i].nama, i, berkas.size, keterangan = teksUkuran(berkas[i].ukuran), ikon = R.drawable.lucide_file) {}
                }
                items(k.ditolak.size, key = { "tolak-$it" }) { Keterangan(k.ditolak[it] + ", tidak ikut dikirim.", salah = true) }
                item("batch") { IsianBatch(k.batch, k.cekBatch, "ID batch (boleh kosong)") { k.batch = it } }
                item("preset") { androidx.compose.foundation.layout.Column { PilihanPreset(k.opsi) } }
                item("catatan") {
                    if (k.opsi.mesinLama) Keterangan("Mesin VPS perlu diperbarui sebelum bisa menerima file dari HP.", salah = true)
                    Keterangan(
                        if (Reel.setelan.hanyaWifi.nilai) "Hanya lewat Wi-Fi. Di data seluler kiriman menunggu; ubah di Pengaturan."
                        else "Data seluler ikut dipakai bila tidak ada Wi-Fi.",
                    )
                    if (k.sementara) Keterangan("Izin file ini hanya sementara. Jangan tutup Reel Master dari daftar aplikasi terbaru sampai selesai, atau pilih lewat tombol + di Remoter.")
                }
                item("kirim") {
                    val batch = k.batch.trim()
                    val batchSalah = batch.isNotEmpty() && k.cekBatch?.takeIf { it.first == batch }?.second != null
                    Button(
                        {
                            izin()
                            AntreanKirim.tambah(berkas, batch.ifEmpty { null }, k.opsi.preset, k.opsi.hardsub)
                            tutup()
                        },
                        Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !k.opsi.mesinLama && !batchSalah,
                    ) { Text("Kirim ${berkas.size} file") }
                }
            }
        }
    }
}
