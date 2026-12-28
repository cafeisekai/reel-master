package io.github.cafeisekai.reelmaster.pengaturan

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.badanJson
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

class KeadaanYtdlp(lingkup: CoroutineScope) {
    val info = Muatan<Ytdlp>(lingkup)
    var pesan by mutableStateOf<String?>(null)

    var tinggi by mutableStateOf<Int?>(null)
    var format by mutableStateOf("terbaik")
    var potongan by mutableStateOf(1)
    var domain by mutableStateOf("")
    var kuki by mutableStateOf("")
    var hapus by mutableStateOf<String?>(null)
    var memperbarui by mutableStateOf(false)
        private set

    val berubah get() = bedaDari(info.data)

    private fun bedaDari(y: Ytdlp?) = y != null && (y.tinggiMaks != tinggi || y.format != format || y.potongan != potongan)

    private fun salinDraf(y: Ytdlp) {
        tinggi = y.tinggiMaks
        format = y.format
        potongan = y.potongan
    }

    fun muat() {
        // Draf yang sudah diubah tidak ditimpa, termasuk yang diubah selagi jawabannya ditunggu.
        val lama = info.data
        info.jalankan({ if (!bedaDari(lama)) salinDraf(it) }) { Ytdlp.dari(Reel.jaringan.vps("/api/ytdlp")) }
    }

    fun simpan() {
        val badan = JSONObject().put("tinggi_maks", tinggi ?: JSONObject.NULL).put("format", format).put("potongan", potongan)
        pesan = null
        info.jalankan({ salinDraf(it); pesan = "Pengaturan yt-dlp tersimpan." }) { Ytdlp.dari(Reel.jaringan.vps("/api/ytdlp", badan)) }
    }

    private fun kirimKuki(d: String, isi: Any, teks: String, selesai: () -> Unit = {}) {
        pesan = null
        val badan = JSONObject().put("domain", d).put("isi", isi)
        info.jalankan({ pesan = teks; selesai() }) { Ytdlp.dari(Reel.jaringan.vps("/api/ytdlp/kuki", badan)) }
    }

    fun simpanKuki() {
        val d = rapikanDomain(domain) ?: return
        kirimKuki(d, kuki.trim(), "Cookie untuk $d tersimpan.") {
            domain = ""
            kuki = ""
        }
    }

    fun hapusKuki(d: String) = kirimKuki(d, JSONObject.NULL, "Cookie $d dihapus.")

    fun perbarui() {
        pesan = null
        val mulai = info.jalankan({ memperbarui = false; pesan = "yt-dlp sekarang versi ${it.versi}." }) {
            try {
                // Server menunggu pip sampai 90 detik; beri kelonggaran.
                val lama = Reel.jaringan.klien.newBuilder().readTimeout(120, TimeUnit.SECONDS).build()
                Ytdlp.dari(Reel.jaringan.vpsMentah("POST", "/api/ytdlp/perbarui", JSONObject().badanJson(), lama))
            } finally {
                memperbarui = false
            }
        }
        if (mulai) memperbarui = true
    }
}

@Composable
fun HalamanYtdlp(m: ModelPengaturan) {
    val k = m.ytdlp
    LayarReel("yt-dlp", saatKembali = m::kembali, pesan = { PesanMuatan(k.info, k.pesan) { k.pesan = null } }) { sela ->
        IsiMuatan(k.info, sela, k::muat) { data ->
            Kartu {
                Text("Versi terpasang", style = MaterialTheme.typography.titleSmall)
                Text(data.versi.ifEmpty { "tidak terbaca" }, style = MaterialTheme.typography.headlineSmall)
                FilledTonalButton(onClick = k::perbarui, enabled = !k.info.sibuk, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (k.memperbarui) "Memperbarui…" else "Perbarui yt-dlp")
                }
            }
            JudulBagian("Kualitas maksimum")
            Chip(Ytdlp.TINGGI, k.tinggi, { if (it == null) "Tanpa batas" else "${it}p" }) { k.tinggi = it }
            JudulBagian("Format")
            Chip(Ytdlp.FORMAT, k.format, { if (it == "terbaik") "Terbaik" else it.uppercase() }) { k.format = it }
            JudulBagian("Potongan bersamaan")
            Row(verticalAlignment = Alignment.CenterVertically) {
                TombolIkon(R.drawable.lucide_minus, "Kurangi potongan", aktif = k.potongan > 1) { k.potongan-- }
                Text("${k.potongan}", style = MaterialTheme.typography.titleLarge)
                TombolIkon(R.drawable.lucide_plus, "Tambah potongan", aktif = k.potongan < 16) { k.potongan++ }
                Keterangan("1 sampai 16")
            }
            Button(onClick = k::simpan, enabled = k.berubah && !k.info.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Simpan") }

            JudulBagian("Cookie per situs")
            Kartu {
                if (data.kuki.isEmpty()) Keterangan("Belum ada cookie. Perlu hanya untuk situs yang minta masuk akun.")
                data.kuki.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$d · tersimpan", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TombolIkon(R.drawable.lucide_trash_2, "Hapus cookie $d", aktif = !k.info.sibuk) { k.hapus = d }
                    }
                }
                Isian(
                    k.domain, { k.domain = it }, "Domain, misalnya contoh.com",
                    galat = if (k.domain.isNotBlank() && rapikanDomain(k.domain) == null) "Domain belum benar" else null,
                )
                Isian(k.kuki, { k.kuki = it }, "Cookie", rahasia = true, baris = 3, bantuan = "a=1; b=2 atau isi berkas cookie Netscape")
                FilledTonalButton(
                    onClick = k::simpanKuki, enabled = rapikanDomain(k.domain) != null && k.kuki.isNotBlank() && !k.info.sibuk,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Simpan cookie") }
            }
            TombolCli(CLI_YTDLP, Modifier.fillMaxWidth())
        }
    }
    k.hapus?.let { d ->
        DialogYakin("Hapus cookie $d?", "Unduhan dari situs ini tidak lagi masuk akun.", "Hapus", bahaya = true, saatTutup = { k.hapus = null }) {
            k.hapus = null
            k.hapusKuki(d)
        }
    }
}
