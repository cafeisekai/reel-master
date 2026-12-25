package io.github.cafeisekai.reelmaster.pengaturan

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.Jaringan
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Kunci Admin. Isinya hanya ada di isian (sebelum disimpan) dan di brankas. */
class KeadaanKunci(private val lingkup: CoroutineScope) {
    var isian by mutableStateOf("")
        private set
    var mengganti by mutableStateOf(false)
    var sibuk by mutableStateOf(false)
        private set
    var pesan by mutableStateOf<String?>(null)
    var pesanBahaya by mutableStateOf(false)
        private set

    /** Uji gagal karena tidak tersambung: pemakai boleh menyimpan tanpa diuji. */
    var bolehTanpaUji by mutableStateOf(false)
        private set

    var alamat by mutableStateOf(Reel.setelan.alamatVps.nilai)
    var galatAlamat by mutableStateOf<String?>(null)

    fun ubah(teks: String) {
        isian = teks
        bolehTanpaUji = false
        pesan = null
    }

    private fun tampilkan(teks: String, bahaya: Boolean = false) {
        pesan = teks
        pesanBahaya = bahaya
    }

    private fun uji(kunci: String, saatBenar: () -> Unit, saatLuring: () -> Unit) {
        if (sibuk) return
        sibuk = true
        pesan = null
        bolehTanpaUji = false
        lingkup.launch {
            try {
                if (Reel.jaringan.cekKunci(kunci)) saatBenar()
                else tampilkan("Kunci salah. Server menolaknya.", bahaya = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tampilkan(e.pesanPemakai(), bahaya = true)
                if (e is IOException && e !is GalatServer) saatLuring()
            } finally {
                sibuk = false
            }
        }
    }

    fun ujiDanSimpan() {
        val kunci = Jaringan.bersihkanKunci(isian)
        if (kunci.isEmpty()) return tampilkan("Kunci masih kosong.", bahaya = true)
        val diuji = isian
        uji(kunci, saatBenar = {
            // Isian berubah selagi diuji: jangan simpan yang belum diuji.
            if (isian == diuji) simpan(kunci, "Kunci benar dan sudah disimpan.")
        }, saatLuring = { if (isian == diuji) bolehTanpaUji = true })
    }

    fun simpanTanpaUji() {
        if (bolehTanpaUji) simpan(Jaringan.bersihkanKunci(isian), "Kunci disimpan tanpa diuji. Uji lagi saat sudah tersambung.")
    }

    fun ujiTersimpan() {
        val kunci = Reel.jaringan.kunci() ?: return tampilkan("Kunci tidak bisa dibaca, masukkan ulang.", bahaya = true)
        uji(kunci, saatBenar = { tampilkan("Tersambung. Kunci benar.") }, saatLuring = {})
    }

    private fun simpan(kunci: String, teks: String) {
        Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, kunci)
        isian = ""
        mengganti = false
        bolehTanpaUji = false
        tampilkan(teks)
    }

    fun hapus() {
        Reel.brankas.hapus(Jaringan.KUNCI_ADMIN)
        mengganti = false
        ubah("")
        tampilkan("Kunci dihapus dari HP ini.")
    }

    fun batalGanti() {
        mengganti = false
        ubah("")
    }

    fun simpanAlamat() {
        galatAlamat = null
        try {
            val url = Jaringan.bersihkanAlamat(alamat)
            Reel.setelan.alamatVps.atur(url)
            alamat = url
            tampilkan(if (url.isEmpty()) "Memakai alamat bawaan." else "Alamat tersimpan.")
        } catch (e: IllegalArgumentException) {
            galatAlamat = e.message
        }
    }
}

@Composable
fun HalamanKunci(m: ModelPengaturan) {
    val k = m.kunci
    val nomor by Reel.brankas.perubahan.collectAsState()
    val tersimpan = remember(nomor) { Reel.jaringan.kunci() != null }
    var hapus by rememberSaveable { mutableStateOf(false) }
    var lanjutan by rememberSaveable { mutableStateOf(false) }

    LayarReel("Kunci Admin", saatKembali = m::kembali, pesan = { PesanBawah(k.pesan, k.pesanBahaya) { k.pesan = null } }) { sela ->
        KolomGulir(sela) {
            if (k.sibuk) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (tersimpan && !k.mengganti) {
                Kartu {
                    Text("Kunci tersimpan", style = MaterialTheme.typography.titleMedium)
                    Keterangan("Terenkripsi di HP ini dan tidak pernah ditampilkan lagi.")
                    FlowTombol {
                        Button(onClick = k::ujiTersimpan, enabled = !k.sibuk, modifier = Modifier.heightIn(min = 48.dp)) { Text("Uji") }
                        FilledTonalButton(onClick = { k.mengganti = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Ganti") }
                        OutlinedButton(onClick = { hapus = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Hapus dari HP ini") }
                    }
                }
            } else {
                Kartu {
                    Keterangan("Tempel kunci Admin yang kamu simpan. Kunci diuji dulu, lalu disimpan terenkripsi di HP ini.")
                    Isian(k.isian, k::ubah, "Kunci Admin", rahasia = true)
                    FlowTombol {
                        Button(onClick = k::ujiDanSimpan, enabled = !k.sibuk && k.isian.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (k.sibuk) "Menguji…" else "Uji dan simpan")
                        }
                        if (k.bolehTanpaUji) OutlinedButton(onClick = k::simpanTanpaUji, modifier = Modifier.heightIn(min = 48.dp)) { Text("Simpan tanpa diuji") }
                        if (k.mengganti) TextButton(onClick = k::batalGanti, modifier = Modifier.heightIn(min = 48.dp)) { Text("Batal") }
                    }
                }
            }
            TextButton(onClick = { lanjutan = !lanjutan }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (lanjutan) "Sembunyikan lanjutan" else "Lanjutan: alamat VPS")
            }
            if (lanjutan) Kartu {
                Isian(
                    k.alamat, { k.alamat = it; k.galatAlamat = null }, "Alamat VPS", galat = k.galatAlamat,
                    bantuan = "Kosongkan untuk ${Jaringan.VPS}",
                )
                Keterangan("Kunci Admin ikut dikirim ke alamat ini. Ganti hanya bila kamu yakin alamatnya milikmu.")
                FilledTonalButton(onClick = k::simpanAlamat, modifier = Modifier.heightIn(min = 48.dp)) { Text("Simpan alamat") }
            }
        }
    }
    if (hapus) DialogYakin(
        "Hapus kunci dari HP ini?",
        "Media dan VPS tidak bisa diatur sampai kunci dimasukkan lagi. Pastikan kamu masih menyimpan salinannya.",
        "Hapus", bahaya = true, saatTutup = { hapus = false },
    ) { hapus = false; k.hapus() }
}

/** Deretan tombol yang turun baris bila tidak muat. */
@Composable
fun FlowTombol(isi: @Composable () -> Unit) =
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { isi() }
