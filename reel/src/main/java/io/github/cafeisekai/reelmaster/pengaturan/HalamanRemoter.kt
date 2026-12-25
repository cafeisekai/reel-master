package io.github.cafeisekai.reelmaster.pengaturan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.IkonBulat
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import kotlinx.coroutines.CoroutineScope
import org.json.JSONArray
import org.json.JSONObject

/** Profil encode lama (CRF dan batas bitrate), lewat /api/profiles. */
class KeadaanProfil(lingkup: CoroutineScope) {
    val daftar = Muatan<List<Profil>>(lingkup)
    val draf = mutableStateListOf<Profil>()
    var info by mutableStateOf<String?>(null)

    /** Jumlah file yang dikirim ke IA bersamaan dan tempat titipan saat disk penuh. Kosong di mesin lama. */
    val jalur = Muatan<Jalur>(lingkup)

    fun muat() {
        daftar.jalankan(::salinDraf) { Profil.daftar(Reel.jaringan.vps("/api/profiles")) }
        jalur.jalankan { Jalur.baca(Reel.jaringan.vps("/api/jalur")) }
    }

    fun pilihUpload(n: Int) {
        info = null
        jalur.jalankan({ info = "Tersimpan. Berlaku untuk file berikutnya." }) { Jalur.baca(Reel.jaringan.vps("/api/jalur", JSONObject().put("upload", n))) }
    }

    private fun salinDraf(data: List<Profil>) {
        draf.clear()
        draf.addAll(data)
    }

    private fun kirim(badan: JSONObject, pesan: String) {
        info = null
        daftar.jalankan({ salinDraf(it); info = pesan }) { Profil.daftar(Reel.jaringan.vps("/api/profiles", badan)) }
    }

    fun simpan() {
        if (draf.all { it.sah }) kirim(Profil.badan(draf), "Profil tersimpan. Berlaku untuk encode berikutnya.")
    }

    fun kembalikan() = kirim(JSONObject().put("profiles", JSONArray()), "Profil kembali ke bawaan.")
}

/** Isian CRF dan kbps tiap profil; dipakai halaman Upload dan halaman preset untuk mesin lama. */
@Composable
fun EditorProfil(k: KeadaanProfil) {
    Keterangan("CRF makin kecil berarti makin tajam dan makin besar. Berlaku untuk encode berikutnya.")
    k.draf.forEachIndexed { i, p ->
        io.github.cafeisekai.reelmaster.ui.Kartu {
            Text("Profil ${p.dim}", style = MaterialTheme.typography.titleMedium)
            Isian(
                p.crf, { k.draf[i] = p.copy(crf = it) }, "CRF", angka = true,
                galat = if (p.crf.toIntOrNull()?.let { it in BATAS_CRF } == true) null else "Isi ${BATAS_CRF.first} sampai ${BATAS_CRF.last}",
            )
            Isian(
                p.mbr, { k.draf[i] = p.copy(mbr = it) }, "Bitrate maksimum (kbps)", angka = true,
                galat = if (p.mbr.toIntOrNull()?.let { it in BATAS_MBR } == true) null else "Isi ${BATAS_MBR.first} sampai ${BATAS_MBR.last}",
            )
        }
    }
    FlowTombol {
        Button(onClick = k::simpan, enabled = !k.daftar.sibuk && k.draf.all { it.sah }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Simpan profil") }
        OutlinedButton(onClick = k::kembalikan, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) { Text("Kembalikan bawaan") }
    }
}

@Composable
fun HalamanUpload(m: ModelPengaturan) {
    val k = m.profil
    LayarReel("Upload", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar, k.info) { k.info = null } }) { sela ->
        IsiMuatan(k.daftar, sela, k::muat) {
            SusunanKartu {
                BarisKartu("Akun Internet Archive", 0, 1, keterangan = "Akun upload dan status penolakan", ikon = R.drawable.lucide_users) { m.ke(Halaman.AKUN_IA) }
            }
            k.jalur.data?.let { j ->
                io.github.cafeisekai.reelmaster.ui.Kartu {
                    Text("Upload bersamaan", style = MaterialTheme.typography.titleMedium)
                    Chip((1..j.maks).toList(), j.upload, { "$it file" }, aktif = !k.jalur.sibuk) { k.pilihUpload(it) }
                    Keterangan(
                        if (j.titip.isEmpty()) "Saat disk VPS hampir penuh, job berikutnya menunggu upload selesai."
                        else "Saat disk VPS hampir penuh, hasil yang antre dititipkan ke ${j.titip} lalu dihapus setelah sampai di IA.",
                    )
                    k.jalur.galat?.let { Keterangan(it.pesanPemakai()) }
                }
            }
            EditorProfil(k)
        }
    }
}

/** Kartu besar di atas halaman: ringkasan alat, ketuk untuk mengatur. */
@Composable
private fun KartuAlat(nama: String, ikon: Int, ringkasan: String, perintah: String, saatKlik: () -> Unit) =
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.clickable(onClickLabel = "Atur $nama", onClick = saatKlik).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IkonBulat(ikon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                Column(Modifier.weight(1f)) {
                    Text(nama, style = MaterialTheme.typography.headlineSmall)
                    Keterangan(ringkasan)
                }
                io.github.cafeisekai.reelmaster.ui.Ikon(R.drawable.lucide_chevron_right, null)
            }
            TombolCli(perintah)
        }
    }

private fun <T : Any> ringkas(m: Muatan<T>, isi: (T) -> String): String = m.data?.let(isi)
    ?: m.galat?.let { if (it.mesinTua()) "Mesin VPS perlu diperbarui" else it.pesanPemakai() }
    ?: "Memuat…"

const val CLI_RCLONE = "ssh -t vps rclone config"
const val CLI_YTDLP = "ssh vps"

@Composable
fun HalamanRemoter(m: ModelPengaturan) = LayarReel("Konfigurasi Remoter", saatKembali = m::kembali) { sela ->
    val nomor by Reel.brankas.perubahan.collectAsState()
    val adaKunci = remember(nomor) { Reel.jaringan.kunci() != null }
    LaunchedEffect(nomor) {
        if (adaKunci) {
            m.rclone.muat()
            m.ytdlp.muat()
        }
    }
    val r = m.rclone.daftar
    val y = m.ytdlp.info
    when {
        !adaKunci -> PerluKunci(salah = false)
        r.galat.kunciDitolak() || y.galat.kunciDitolak() -> PerluKunci(salah = true)
        else -> KolomGulir(sela) {
            if (r.galat.mesinTua() || y.galat.mesinTua()) Spanduk("Mesin VPS perlu diperbarui. rclone dan yt-dlp belum bisa diatur dari sini; sumber, upload, dan akun tetap jalan.")
            KartuAlat("rclone", R.drawable.lucide_cloud, ringkas(r) { if (it.ada) "${it.remote.size} remote · ${it.versi}" else "Belum terpasang di VPS" }, CLI_RCLONE) { m.ke(Dalam.RCLONE) }
            KartuAlat("yt-dlp", R.drawable.lucide_download, ringkas(y) { "Versi ${it.versi.ifEmpty { "tidak terbaca" }}" }, CLI_YTDLP) { m.ke(Dalam.YTDLP) }
            SusunanKartu {
                BarisKartu("Sumber per situs", 0, 2, keterangan = "Alat, header, dan cookie", ikon = R.drawable.lucide_globe) { m.ke(Dalam.SUMBER) }
                BarisKartu("Upload", 1, 2, keterangan = "Jumlah bersamaan, profil encode, dan akun", ikon = R.drawable.lucide_upload) { m.ke(Dalam.UPLOAD) }
            }
        }
    }
}
