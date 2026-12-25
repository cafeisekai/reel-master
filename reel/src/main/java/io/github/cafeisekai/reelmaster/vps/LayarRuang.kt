package io.github.cafeisekai.reelmaster.vps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Keterangan
import io.github.cafeisekai.reelmaster.pengaturan.Muatan
import io.github.cafeisekai.reelmaster.pengaturan.PENJELASAN_MESIN_LAMA
import io.github.cafeisekai.reelmaster.pengaturan.PerluKunci
import io.github.cafeisekai.reelmaster.pengaturan.PesanBawah
import io.github.cafeisekai.reelmaster.pengaturan.kunciDitolak
import io.github.cafeisekai.reelmaster.pengaturan.mesinTua
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import kotlinx.coroutines.CoroutineScope
import org.json.JSONArray
import org.json.JSONObject

/** Daftar folder kerja sisa dan pilihannya. */
class KeadaanRuang(private val lingkup: CoroutineScope) {
    var daftar by mutableStateOf(Muatan<Ruang>(lingkup))
        private set
    var pilih by mutableStateOf(emptySet<String>())
        private set
    var yakin by mutableStateOf(false)
    var pesan by mutableStateOf<String?>(null)

    val terpilih get() = daftar.data?.folder.orEmpty().filter { it.bisaHapus && it.nama in pilih }

    fun alih(f: Folder) {
        if (!f.bisaHapus) return
        pilih = if (f.nama in pilih) pilih - f.nama else pilih + f.nama
    }

    fun kosongkanPilihan() {
        pilih = emptySet()
    }

    /** Pilihan yang sudah hilang atau jadi terkunci dibuang. */
    private fun pangkas(r: Ruang) {
        pilih = pilih intersect r.folder.filter { it.bisaHapus }.map { it.nama }.toSet()
    }

    fun muat() {
        daftar.jalankan(::pangkas) { Ruang.dari(Reel.jaringan.vps("/api/ruang")) }
    }

    fun bersihkan() {
        val nama = terpilih.map { it.nama }
        if (nama.isEmpty()) return
        pesan = null
        daftar.jalankan(::pangkas) {
            val hasil = try {
                Reel.jaringan.vps("/api/ruang/bersihkan", JSONObject().put("nama", JSONArray(nama)))
            } catch (e: GalatServer) {
                // 409: semuanya ditolak; alasannya ada di badan jawaban.
                if (e.kode == 409 && e.data.has("ditolak")) e.data else throw e
            }
            pesan = teksHasil(hasil)
            Ruang.dari(Reel.jaringan.vps("/api/ruang"))
        }
    }

    fun lupakan() {
        daftar = Muatan(lingkup)
        pilih = emptySet()
        yakin = false
        pesan = null
    }
}

@Composable
fun LayarRuang(m: ModelVps) {
    val k = m.ruang
    val daftar = k.daftar
    fun tutup() {
        m.halamanRuang = false
    }
    BackHandler { if (k.pilih.isNotEmpty()) k.kosongkanPilihan() else tutup() }
    LaunchedEffect(daftar) { k.muat() }
    val data = daftar.data
    val galat = daftar.galat
    LayarReel(
        "Bersihkan ruang", saatKembali = ::tutup,
        keterangan = data?.let { "Terpakai ${ukuranDisk(it.terpakai)} dari ${ukuranDisk(it.jatah)}" },
        aksi = { TombolIkon(R.drawable.lucide_refresh_cw, "Muat ulang", aktif = !daftar.sibuk) { k.muat() } },
        pesan = {
            if (galat != null && data != null) PesanBawah(galat.pesanPemakai(), bahaya = true) { daftar.galat = null }
            else PesanBawah(k.pesan) { k.pesan = null }
        },
    ) { sela ->
        when {
            galat.kunciDitolak() -> PerluKunci(salah = true)
            data == null && galat.mesinTua() -> Kosong(R.drawable.lucide_server_cog, "Mesin VPS perlu diperbarui", PENJELASAN_MESIN_LAMA)
            data == null && galat != null -> Kosong(R.drawable.lucide_wifi_off, "Gagal memuat", galat.pesanPemakai(), tombol = "Coba lagi", saatTombol = k::muat)
            data == null -> Memuat()
            data.folder.isEmpty() -> Kosong(R.drawable.lucide_brush_cleaning, "Sudah bersih", "Tidak ada folder kerja yang tertinggal. Sisa disk ${ukuranDisk(data.sisaDisk)}.")
            else -> Column(Modifier.fillMaxSize().padding(sela)) {
                if (daftar.sibuk) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp, 12.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    itemsIndexed(data.folder, key = { _, f -> f.nama }) { i, f ->
                        val dipilih = f.nama in k.pilih
                        BarisKartu(
                            f.judul, i, data.folder.size,
                            keterangan = if (f.bisaHapus) f.keterangan else "${f.keterangan}\nTidak bisa dihapus: ${f.alasan}",
                            belakang = { Checkbox(dipilih, onCheckedChange = { k.alih(f) }, enabled = f.bisaHapus) },
                            terpilih = dipilih, aktif = f.bisaHapus,
                        ) { k.alih(f) }
                    }
                }
                val terpilih = k.terpilih
                if (terpilih.isEmpty()) Keterangan("Centang folder yang mau dihapus.", Modifier.padding(16.dp))
                else Button(
                    onClick = { k.yakin = true }, enabled = !daftar.sibuk,
                    modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp).heightIn(min = 48.dp),
                ) { Text("Bersihkan ${terpilih.size} folder (${ukuranDisk(terpilih.sumOf { it.ukuran })})") }
            }
        }
    }
    if (k.yakin) DialogYakin(
        "Bersihkan folder?", teksKonfirmasi(k.terpilih), "Hapus", bahaya = true, saatTutup = { k.yakin = false },
    ) {
        k.yakin = false
        k.bersihkan()
    }
}
