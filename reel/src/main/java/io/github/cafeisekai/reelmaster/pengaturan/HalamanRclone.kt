package io.github.cafeisekai.reelmaster.pengaturan

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

class KeadaanRclone(private val lingkup: CoroutineScope) {
    val daftar = Muatan<DaftarRclone>(lingkup)
    var info by mutableStateOf<String?>(null)
    var hapus by mutableStateOf<String?>(null)

    /** Hasil uji per remote: teks, dan berhasil atau tidak. */
    val hasil = mutableStateMapOf<String, Pair<String, Boolean>>()

    // Draf formulir tambah; hanya di memori karena bisa berisi rahasia.
    var nama by mutableStateOf("")
    var jenis by mutableStateOf("")
        private set
    val isi = mutableStateMapOf<String, String>()

    fun pilihJenis(id: String) {
        if (id == jenis) return
        jenis = id
        isi.clear()
    }

    fun kosongkan() {
        nama = ""
        jenis = ""
        isi.clear()
    }

    fun muat() {
        daftar.jalankan { DaftarRclone.dari(Reel.jaringan.vps("/api/rclone")) }
    }

    fun tambah(saatSelesai: () -> Unit) {
        val j = daftar.data?.jenis?.firstOrNull { it.id == jenis } ?: return
        val badan = badanRemote(nama.trim(), j, isi)
        info = null
        daftar.jalankan({
            info = "Remote ${badan.getString("nama")} tersimpan."
            kosongkan()
            saatSelesai()
        }) { DaftarRclone.dari(Reel.jaringan.vps("/api/rclone", badan)) }
    }

    fun uji(n: String) {
        hasil[n] = "Menguji…" to true
        lingkup.launch {
            hasil[n] = try {
                val o = Reel.jaringan.vps("/api/rclone/uji", JSONObject().put("nama", n))
                if (o.optBoolean("ok")) "Tersambung" to true else "Gagal: ${o.optString("pesan")}" to false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.pesanPemakai() to false
            }
        }
    }

    fun buang(n: String) {
        info = null
        daftar.jalankan({ hasil.remove(n); info = "Remote $n dihapus." }) {
            DaftarRclone.dari(Reel.jaringan.vps("/api/rclone/hapus", JSONObject().put("nama", n)))
        }
    }
}

@Composable
fun HalamanRclone(m: ModelPengaturan) {
    val k = m.rclone
    LayarReel("rclone", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar, k.info) { k.info = null } }) { sela ->
        IsiMuatan(k.daftar, sela, k::muat) { data ->
            if (!data.ada) Spanduk("rclone belum terpasang di VPS.", bahaya = true)
            else if (data.remote.isEmpty()) Keterangan("Belum ada remote. Remote dipakai untuk mengunduh dari Drive, Mega, dan lainnya.")
            data.remote.forEach { r ->
                Kartu {
                    Text(r.nama, style = MaterialTheme.typography.titleMedium)
                    Keterangan(
                        listOfNotNull(
                            data.namaJenis(r.jenis),
                            r.isian.values.joinToString(" · ").ifEmpty { null },
                            if (r.tersimpan.isEmpty()) null else "${r.tersimpan.joinToString()}: tersimpan",
                        ).joinToString(" · ")
                    )
                    k.hasil[r.nama]?.let { (teks, ok) ->
                        Text(teks, style = MaterialTheme.typography.bodySmall, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                    FlowTombol {
                        FilledTonalButton(onClick = { k.uji(r.nama) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Uji") }
                        TextButton(onClick = { k.hapus = r.nama }, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Hapus", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            if (data.ada) Button(onClick = { m.ke(Dalam.RCLONE_TAMBAH) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Tambah remote") }
            TombolCli(CLI_RCLONE, Modifier.fillMaxWidth())
        }
    }
    k.hapus?.let { n ->
        DialogYakin(
            "Hapus remote $n?", "Token atau sandinya dibuang dari VPS. File di layanannya tidak ikut terhapus.", "Hapus",
            bahaya = true, saatTutup = { k.hapus = null },
        ) { k.hapus = null; k.buang(n) }
    }
}

@Composable
fun HalamanRcloneTambah(m: ModelPengaturan) {
    val k = m.rclone
    val konteks = LocalContext.current
    LayarReel("Tambah remote", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar) }) { sela ->
        val data = k.daftar.data
        if (data == null) {
            IsiMuatan(k.daftar, sela, k::muat) {}
            return@LayarReel
        }
        val jenis = data.jenis.firstOrNull { it.id == k.jenis }
        val salahNama = if (k.nama.isBlank()) null else periksaNamaRemote(k.nama.trim(), data.remote.map { it.nama })
        KolomGulir(sela) {
            Isian(k.nama, { k.nama = it }, "Nama remote", galat = salahNama, bantuan = "Dipakai di link, misalnya gdrive:folder/video.mkv")
            JudulBagian("Jenis")
            Chip(data.jenis.map { it.id }, k.jenis, data::namaJenis) { k.pilihJenis(it) }
            if (jenis == null) return@KolomGulir
            jenis.cli?.let { cli ->
                Kartu {
                    Text("Masuk akun lewat Termux", style = MaterialTheme.typography.titleSmall)
                    Keterangan("Jalankan perintah ini, masuk di browser, lalu salin hasilnya (mulai { sampai }) dan tempel ke kolom Token.")
                    Text(cli, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                    FlowTombol {
                        FilledTonalButton(onClick = { salin(konteks, "Perintah rclone", cli) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Salin") }
                        Button(onClick = { Reel.kemudi.bukaTerminal(cli, sesiBaru = true) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Buka di Termux") }
                    }
                }
            }
            jenis.isian.forEach { f ->
                val label = if (f.wajib) "${f.nama} (wajib)" else f.nama
                if (f.pilihan.isEmpty()) {
                    Isian(k.isi[f.id].orEmpty(), { k.isi[f.id] = it }, label, rahasia = f.rahasia)
                } else {
                    Keterangan(label)
                    val pilihan = if (f.wajib) f.pilihan else listOf("") + f.pilihan
                    Chip(pilihan, k.isi[f.id].orEmpty(), { it.ifEmpty { "Bawaan" } }) { k.isi[f.id] = it }
                }
            }
            val kurang = isianKurang(jenis, k.isi)
            if (kurang.isNotEmpty()) Keterangan("Belum diisi: ${kurang.joinToString()}")
            Button(
                onClick = { k.tambah { m.tutup(Dalam.RCLONE_TAMBAH) } },
                enabled = k.nama.isNotBlank() && salahNama == null && kurang.isEmpty() && !k.daftar.sibuk,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(if (k.daftar.sibuk) "Menyimpan…" else "Simpan remote") }
        }
    }
}
