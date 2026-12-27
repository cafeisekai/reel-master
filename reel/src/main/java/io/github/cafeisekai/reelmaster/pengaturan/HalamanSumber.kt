package io.github.cafeisekai.reelmaster.pengaturan

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

/** Draf satu sumber; [id] null = baru. */
data class DrafSumber(
    val id: String? = null, val nama: String = "", val domain: String = "", val alat: String = "otomatis",
    val koneksi: String = "8", val header: String = "", val kuki: String = "",
) {
    val sah get() = nama.isNotBlank() && rapikanDomain(domain) != null && koneksi.toIntOrNull()?.let { it in 1..16 } == true

    fun badan(): JSONObject = JSONObject().put("id", id ?: JSONObject.NULL).put("name", nama.trim()).put("domain", rapikanDomain(domain))
        .put("tool", alat).put("connections", koneksi.toInt()).put("headers", header).put("cookie", kuki.trim())
}

class KeadaanSumber(lingkup: CoroutineScope) {
    val daftar = Muatan<List<Sumber>>(lingkup)
    var draf by mutableStateOf(DrafSumber())
    var info by mutableStateOf<String?>(null)
    var hapus by mutableStateOf<Sumber?>(null)

    fun muat() {
        daftar.jalankan { Sumber.daftar(Reel.jaringan.vps("/api/sources")) }
    }

    fun simpan(selesai: () -> Unit) {
        if (!draf.sah) return
        val badan = draf.badan()
        info = null
        daftar.jalankan({ info = "Sumber tersimpan."; draf = DrafSumber(); selesai() }) { Sumber.daftar(Reel.jaringan.vps("/api/sources", badan)) }
    }

    fun buang(s: Sumber) {
        info = null
        daftar.jalankan({ info = "Sumber ${s.nama} dihapus." }) { Sumber.daftar(Reel.jaringan.vps("/api/sources/${s.id}/hapus", JSONObject())) }
    }
}

@Composable
fun HalamanSumber(m: ModelPengaturan) {
    val k = m.sumber
    LayarReel("Sumber per situs", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar, k.info) { k.info = null } }) { sela ->
        IsiMuatan(k.daftar, sela, k::muat) { data ->
            Keterangan("Link langsung, situs yt-dlp, dan remote rclone sudah jalan tanpa ini. Tambahkan hanya untuk situs yang perlu header, cookie, atau jumlah koneksi khusus.")
            Keterangan("Terabox, UC, dan Pixeldrain terisi sendiri: masuk akunnya sekali lewat browser di Remoter.")
            data.forEach { s ->
                Kartu {
                    Text(s.nama, style = MaterialTheme.typography.titleMedium)
                    Keterangan(
                        listOfNotNull(
                            s.domain, s.alat, "${s.koneksi} koneksi",
                            if (s.header.isEmpty()) null else "header: ${s.header.joinToString()}",
                            if (s.kuki) "cookie tersimpan" else null,
                        ).joinToString(" · ")
                    )
                    FlowTombol {
                        FilledTonalButton(onClick = {
                            k.draf = DrafSumber(s.id, s.nama, s.domain, s.alat, s.koneksi.toString())
                            m.ke(Dalam.SUMBER_UBAH)
                        }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Ubah") }
                        TextButton(onClick = { k.hapus = s }, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Hapus", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            Button(onClick = { k.draf = DrafSumber(); m.ke(Dalam.SUMBER_UBAH) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Tambah sumber") }
        }
    }
    k.hapus?.let { s ->
        DialogYakin("Hapus sumber ${s.nama}?", "Header dan cookie-nya ikut dibuang dari VPS.", "Hapus", bahaya = true, saatTutup = { k.hapus = null }) {
            k.hapus = null
            k.buang(s)
        }
    }
}

@Composable
fun HalamanSumberUbah(m: ModelPengaturan) {
    val k = m.sumber
    val d = k.draf
    LayarReel(if (d.id == null) "Tambah sumber" else "Ubah sumber", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar) }) { sela ->
        KolomGulir(sela) {
            Isian(d.nama, { k.draf = d.copy(nama = it) }, "Nama")
            Isian(
                d.domain, { k.draf = d.copy(domain = it) }, "Domain, misalnya contoh.com",
                galat = if (d.domain.isNotBlank() && rapikanDomain(d.domain) == null) "Domain belum benar" else null,
            )
            JudulBagian("Alat")
            Chip(Sumber.ALAT, d.alat, { if (it == "otomatis") "Otomatis" else it }) { k.draf = d.copy(alat = it) }
            Isian(
                d.koneksi, { k.draf = d.copy(koneksi = it) }, "Jumlah koneksi", angka = true,
                galat = if (d.koneksi.toIntOrNull()?.let { it in 1..16 } == true) null else "Isi 1 sampai 16",
            )
            if (d.id != null) Keterangan("Header dan cookie yang dikosongkan tetap memakai yang tersimpan. Bila domain diganti, keduanya dibuang.")
            Isian(d.header, { k.draf = d.copy(header = it) }, "Header, satu per baris: Nama: nilai", rahasia = true, baris = 3)
            Isian(d.kuki, { k.draf = d.copy(kuki = it) }, "Cookie: a=1; b=2", rahasia = true)
            Button(onClick = { k.simpan { m.tutup(Dalam.SUMBER_UBAH) } }, enabled = d.sah && !k.daftar.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (k.daftar.sibuk) "Menyimpan…" else "Simpan sumber")
            }
        }
    }
}
