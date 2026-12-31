package io.github.cafeisekai.reelmaster.pengaturan

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject

data class Penonton(val id: String, val nama: String, val dibuat: Long)

/** [kunciBaru] hanya ada di jawaban saat dibuat; server hanya menyimpan sidiknya. */
data class DaftarPenonton(val wajib: Boolean, val isi: List<Penonton>, val kunciBaru: String? = null) {
    companion object {
        fun dari(j: JSONObject) = DaftarPenonton(
            j.optBoolean("required"),
            j.getJSONArray("viewers").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { Penonton(it.getString("id"), it.getString("name"), it.optLong("created_at")) },
            j.optString("key").ifEmpty { null },
        )
    }
}

/** Kunci untuk membaca daftar media di ReelOFF, satu per orang. Kunci Admin tidak pernah dibagikan. */
class KeadaanPenonton(lingkup: CoroutineScope) {
    val daftar = Muatan<DaftarPenonton>(lingkup)
    var nama by mutableStateOf("")
    var info by mutableStateOf<String?>(null)
    var cabut by mutableStateOf<Penonton?>(null)
    var mintaWajib by mutableStateOf<Boolean?>(null)

    /** (nama, kunci) yang baru dibuat, tampil sampai pemakai menutupnya sendiri. */
    var baru by mutableStateOf<Pair<String, String>?>(null)

    private fun kirim(badan: JSONObject, selesai: (DaftarPenonton) -> Unit = {}) {
        info = null
        daftar.jalankan(selesai) {
            try {
                DaftarPenonton.dari(Reel.jaringan.worker("/v1/viewers", badan))
            } catch (e: GalatServer) {
                throw if (e.kode == 404) GalatServer(404, "Server belum mengenal kunci ReelOFF. Perbarui servernya dulu.") else e
            }
        }
    }

    fun muat() = kirim(JSONObject().put("action", "list"))

    fun buat() {
        val n = nama.trim()
        kirim(JSONObject().put("action", "add").put("name", n)) { d ->
            nama = ""
            baru = d.kunciBaru?.let { n to it }
        }
    }

    fun hapus(p: Penonton) = kirim(JSONObject().put("action", "delete").put("id", p.id)) { info = "Kunci ${p.nama} dicabut." }

    fun wajibkan(ya: Boolean) = kirim(JSONObject().put("action", "require").put("on", ya)) {
        info = if (it.wajib) "Daftar media sekarang hanya terbuka dengan kunci." else "Daftar media terbuka lagi untuk umum."
    }
}

@Composable
fun HalamanPenonton(m: ModelPengaturan) {
    val k = m.penonton
    val konteks = LocalContext.current
    LayarReel("Kunci ReelOFF", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar, k.info) { k.info = null } }) { sela ->
        IsiMuatan(k.daftar, sela, k::muat) { data ->
            Keterangan("Satu kunci untuk satu orang. Diisi sekali di ReelOFF supaya koleksimu bisa dibuka.")
            SusunanKartu {
                BarisSaklar(
                    "Wajibkan kunci", data.wajib, 0, 1, aktif = !k.daftar.sibuk && (data.wajib || data.isi.isNotEmpty()),
                    keterangan = when {
                        data.wajib -> "Tanpa kunci, ReelOFF tidak menampilkan koleksimu"
                        data.isi.isEmpty() -> "Buat satu kunci dulu"
                        else -> "Mati: siapa pun masih bisa membaca daftar media"
                    },
                ) { k.mintaWajib = it }
            }
            JudulBagian("Kunci yang aktif (${data.isi.size})")
            if (data.isi.isEmpty()) Keterangan("Belum ada kunci. Buat di bawah.")
            for (p in data.isi) Kartu {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.nama, style = MaterialTheme.typography.titleMedium)
                        Keterangan("Dibuat " + SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("id")).format(Date(p.dibuat * 1000)))
                    }
                    TextButton(onClick = { k.cabut = p }, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Cabut", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            JudulBagian("Kunci baru")
            Kartu {
                Isian(k.nama, { if (it.length <= 40) k.nama = it }, "Untuk siapa", bantuan = "Misalnya: HP utama, atau nama temanmu")
                Button(onClick = k::buat, enabled = k.nama.isNotBlank() && !k.daftar.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (k.daftar.sibuk) "Menghubungi server…" else "Buat kunci")
                }
            }
        }
    }
    k.baru?.let { (nama, kunci) ->
        AlertDialog(
            onDismissRequest = {}, // kuncinya tidak bisa dilihat lagi, jadi tidak boleh tertutup karena salah ketuk
            title = { Text("Kunci untuk $nama") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SelectionContainer { Text(kunci, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace) }
                    Text("Hanya tampil sekali ini. Tempel di ReelOFF, menu Pengaturan. Kalau hilang, cabut lalu buat yang baru.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { salinRahasia(konteks, kunci) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Salin") }
                        OutlinedButton(onClick = { bagikan(konteks, kunci) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Bagikan") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { k.baru = null }) { Text("Sudah kusimpan") } },
        )
    }
    k.cabut?.let { p ->
        DialogYakin(
            "Cabut kunci ${p.nama}?", "ReelOFF yang memakai kunci ini tidak bisa memuat daftar media lagi. Kunci lain tidak terpengaruh.", "Cabut",
            bahaya = true, saatTutup = { k.cabut = null },
        ) { k.cabut = null; k.hapus(p) }
    }
    k.mintaWajib?.let { ya ->
        DialogYakin(
            if (ya) "Wajibkan kunci?" else "Buka untuk umum lagi?",
            if (ya) "Pastikan dulu: ReelOFF di HP-mu sudah versi yang mengenal kunci dan kuncinya sudah diisi, lalu VPS sudah diperbarui. ReelOFF versi lama tidak bisa memuat daftar media lagi."
            else "Siapa pun bisa membaca daftar media tanpa kunci. Kunci yang ada tidak dihapus.",
            if (ya) "Wajibkan" else "Buka", bahaya = !ya, saatTutup = { k.mintaWajib = null },
        ) { k.mintaWajib = null; k.wajibkan(ya) }
    }
}

private fun bagikan(konteks: Context, kunci: String) = konteks.startActivity(
    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, kunci), "Bagikan kunci")
)
