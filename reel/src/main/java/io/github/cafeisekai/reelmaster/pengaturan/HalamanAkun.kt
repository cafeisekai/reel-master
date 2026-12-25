package io.github.cafeisekai.reelmaster.pengaturan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.LayarReel
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

class KeadaanAkun(lingkup: CoroutineScope) {
    val daftar = Muatan<DaftarAkun>(lingkup)
    var access by mutableStateOf("")
    var secret by mutableStateOf("")
    var info by mutableStateOf<String?>(null)
    var hapus by mutableStateOf<Akun?>(null)

    val bolehTambah get() = kunciIaSah(access) && kunciIaSah(secret)

    fun muat() {
        daftar.jalankan { DaftarAkun.dari(Reel.jaringan.vps("/api/accounts")) }
    }

    private fun kirim(jalur: String, badan: JSONObject = JSONObject(), selesai: (DaftarAkun) -> Unit = {}) {
        info = null
        daftar.jalankan(selesai) { DaftarAkun.dari(Reel.jaringan.vps(jalur, badan)) }
    }

    fun tambah() = kirim("/api/accounts", JSONObject().put("access", access.trim()).put("secret", secret.trim())) {
        access = ""
        secret = ""
        info = "Akun tersimpan."
    }

    fun uji(a: Akun) = kirim("/api/accounts/${a.id}/tes") { info = it.pesan }
    fun utama(a: Akun) = kirim("/api/accounts/${a.id}/utama") { info = "Akun utama diganti." }
    fun buang(a: Akun) = kirim("/api/accounts/${a.id}/hapus") { info = "Akun dihapus." }
    fun bukaUpload() = kirim("/api/upload/buka") { info = "Upload dibuka lagi." }
}

@Composable
fun HalamanAkun(m: ModelPengaturan) {
    val k = m.akun
    LayarReel("Akun Internet Archive", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar, k.info) { k.info = null } }) { sela ->
        IsiMuatan(k.daftar, sela, k::muat) { data ->
            data.terblokir?.let { alasan ->
                Kartu(warna = MaterialTheme.colorScheme.errorContainer) {
                    Text("Upload dihentikan karena Internet Archive menolak", style = MaterialTheme.typography.titleMedium)
                    Text(alasan, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = k::bukaUpload, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) { Text("Buka upload lagi") }
                }
            }
            if (data.akun.isEmpty()) Keterangan("Belum ada akun. Tambahkan di bawah.")
            data.akun.forEachIndexed { i, a ->
                Kartu {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${a.nama.ifEmpty { "Belum diuji" }} · ••••${a.empatAkhir}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (i == 0) Lencana("Utama")
                    }
                    FlowTombol {
                        FilledTonalButton(onClick = { k.uji(a) }, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) { Text("Uji") }
                        if (i > 0) OutlinedButton(onClick = { k.utama(a) }, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) { Text("Jadikan utama") }
                        if (data.akun.size > 1) TextButton(onClick = { k.hapus = a }, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Hapus", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (data.akun.size == 1) Keterangan("Akun terakhir tidak bisa dihapus.")
                }
            }
            JudulBagian("Tambah akun")
            Kartu {
                Keterangan("Kunci S3 dari archive.org/account/s3.php. Dikirim ke VPS saja, tidak disimpan di HP.")
                Isian(k.access, { k.access = it }, "Access key")
                Isian(k.secret, { k.secret = it }, "Secret key", rahasia = true)
                Button(onClick = k::tambah, enabled = k.bolehTambah && !k.daftar.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (k.daftar.sibuk) "Menghubungi VPS…" else "Tambah akun")
                }
            }
        }
    }
    k.hapus?.let { a ->
        DialogYakin(
            "Hapus akun ••••${a.empatAkhir}?", "Kuncinya dibuang dari VPS. File di Internet Archive tidak ikut terhapus.", "Hapus",
            bahaya = true, saatTutup = { k.hapus = null },
        ) { k.hapus = null; k.buang(a) }
    }
}

@Composable
fun Lencana(teks: String) = Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
    Text(teks, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
}
