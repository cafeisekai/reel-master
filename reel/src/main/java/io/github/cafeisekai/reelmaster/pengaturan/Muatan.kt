package io.github.cafeisekai.reelmaster.pengaturan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Data dari server untuk satu halaman. Data lama tetap ada saat memuat ulang atau gagal. */
class Muatan<T : Any>(private val lingkup: CoroutineScope) {
    var data by mutableStateOf<T?>(null)
    var galat by mutableStateOf<Throwable?>(null)
    var sibuk by mutableStateOf(false)
        private set

    /** Satu permintaan pada satu waktu; false bila masih sibuk. */
    fun jalankan(saatBerhasil: (T) -> Unit = {}, kerja: suspend () -> T): Boolean {
        if (sibuk) return false
        sibuk = true
        galat = null
        lingkup.launch {
            try {
                val hasil = kerja()
                data = hasil
                saatBerhasil(hasil)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                galat = e
            } finally {
                sibuk = false
            }
        }
        return true
    }
}

/** Tanpa kunci Admin atau kuncinya salah: jelaskan dan arahkan ke halaman kunci. */
@Composable
fun PerluKunci(salah: Boolean, modifier: Modifier = Modifier) = Kosong(
    R.drawable.lucide_key_round,
    if (salah) "Kunci Admin salah" else "Perlu kunci Admin",
    if (salah) "VPS menolak kunci yang tersimpan. Ganti dengan kunci yang benar."
    else "Bagian ini mengatur VPS, jadi butuh kunci Admin.",
    modifier,
    tombol = "Buka Kunci Admin",
    saatTombol = { Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) },
)

fun Throwable?.kunciDitolak() = this is GalatServer && kunciSalah

fun Throwable?.mesinTua() = this is GalatServer && mesinLama

const val PENJELASAN_MESIN_LAMA = "Fitur ini belum ada di mesin VPS yang terpasang. Mesin memperbarui diri lewat perintah Termux dari persiapan Reel Master."

/** Isi halaman yang datanya dari VPS: memuat, tanpa kunci, gagal, atau mesin lama. */
@Composable
fun <T : Any> IsiMuatan(m: Muatan<T>, sela: PaddingValues, muat: () -> Unit, isi: @Composable ColumnScope.(T) -> Unit) {
    val nomorKunci by Reel.brankas.perubahan.collectAsState()
    val adaKunci = androidx.compose.runtime.remember(nomorKunci) { Reel.jaringan.kunci() != null }
    androidx.compose.runtime.LaunchedEffect(nomorKunci) { if (adaKunci) muat() }
    val data = m.data
    val galat = m.galat
    when {
        !adaKunci -> PerluKunci(salah = false)
        galat.kunciDitolak() -> PerluKunci(salah = true)
        data == null && galat.mesinTua() -> Kosong(R.drawable.lucide_server_cog, "Mesin VPS perlu diperbarui", PENJELASAN_MESIN_LAMA, tombol = "Coba lagi", saatTombol = muat)
        data == null && galat != null -> Kosong(R.drawable.lucide_wifi_off, "Gagal memuat", galat.pesanPemakai(), tombol = "Coba lagi", saatTombol = muat)
        data == null -> Memuat()
        else -> KolomGulir(sela) {
            if (m.sibuk) LinearProgressIndicator(Modifier.fillMaxWidth())
            isi(data)
        }
    }
}

/** Pesan di dalam halaman. */
@Composable
fun Spanduk(teks: String, bahaya: Boolean = false) = Kartu(
    warna = if (bahaya) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Ikon(if (bahaya) R.drawable.lucide_circle_alert else R.drawable.lucide_info, if (bahaya) "Perhatian" else null, Modifier.size(20.dp))
        Text(teks, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Keterangan(teks: String, modifier: Modifier = Modifier) =
    Text(teks, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Isian teks satu gaya. [rahasia] disamarkan, dengan tombol lihat. */
@Composable
fun Isian(
    nilai: String, saatUbah: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    rahasia: Boolean = false, galat: String? = null, bantuan: String? = null, angka: Boolean = false, baris: Int = 1, aktif: Boolean = true,
) {
    var lihat by androidx.compose.runtime.remember { mutableStateOf(false) }
    OutlinedTextField(
        nilai, saatUbah, modifier.fillMaxWidth(), enabled = aktif,
        label = { Text(label) },
        singleLine = baris == 1, minLines = baris, maxLines = if (baris == 1) 1 else 6,
        isError = galat != null,
        supportingText = (galat ?: bantuan)?.let { { Text(it) } },
        visualTransformation = if (rahasia && !lihat) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = when { rahasia -> KeyboardType.Password; angka -> KeyboardType.Number; else -> KeyboardType.Text },
            autoCorrectEnabled = false,
        ),
        trailingIcon = if (!rahasia) null else {
            { TombolIkon(if (lihat) R.drawable.lucide_eye_off else R.drawable.lucide_eye, if (lihat) "Sembunyikan isian" else "Lihat isian") { lihat = !lihat } }
        },
    )
}

/** Satu pilihan dari beberapa. */
@Composable
fun <T> Chip(pilihan: List<T>, terpilih: T, nama: (T) -> String, aktif: Boolean = true, saatPilih: (T) -> Unit) =
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pilihan.forEach {
            FilterChip(
                selected = it == terpilih, onClick = { saatPilih(it) }, enabled = aktif, label = { Text(nama(it)) },
                leadingIcon = if (it == terpilih) {
                    { Ikon(R.drawable.lucide_check, null, Modifier.size(16.dp)) }
                } else null,
            )
        }
    }

@Composable
fun TombolCli(perintah: String, modifier: Modifier = Modifier) = OutlinedButton(
    onClick = { Reel.kemudi.bukaTerminal(perintah, sesiBaru = true) },
    modifier = modifier.heightIn(min = 48.dp),
) {
    Ikon(R.drawable.lucide_square_terminal, null, Modifier.padding(end = 8.dp).size(18.dp))
    Text("Atur lewat CLI")
}

/** Ditandai rahasia, jadi Android tidak memperlihatkannya di pratinjau salinan. */
fun salinRahasia(konteks: Context, teks: String) = konteks.getSystemService(ClipboardManager::class.java).setPrimaryClip(
    ClipData.newPlainText("kunci", teks).apply { description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } }
)

fun salin(konteks: Context, label: String, teks: String) =
    konteks.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, teks))

/** Pesan di bawah layar, tetap terlihat walau halamannya digulir. Ketuk tutup untuk menghilangkan. */
@Composable
fun PesanBawah(teks: String?, bahaya: Boolean = false, saatTutup: () -> Unit) {
    if (teks == null) return
    androidx.compose.material3.Surface(
        Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = if (bahaya) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(teks, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            TombolIkon(R.drawable.lucide_x, "Tutup pesan", saatKlik = saatTutup)
        }
    }
}

/** Kesalahan tindakan saat datanya sudah tampil. Selain itu layar penuh di [IsiMuatan] yang menjelaskan. */
@Composable
fun PesanMuatan(m: Muatan<*>, info: String? = null, tutupInfo: () -> Unit = {}) {
    val galat = m.galat
    if (galat != null && m.data != null) PesanBawah(galat.pesanPemakai(), bahaya = true) { m.galat = null }
    else PesanBawah(info, saatTutup = tutupInfo)
}
