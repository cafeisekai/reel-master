package io.github.cafeisekai.reelmaster.pengaturan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.kunci.SidikJari
import io.github.cafeisekai.reelmaster.pembaruan.Pembaruan
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.SusunanKartu

/** Halaman Pengaturan milik Reel Master, untuk Kemudi.bukaPengaturan. */
object Halaman {
    const val KUNCI_ADMIN = "kunci-admin"
    const val AKUN_IA = "akun-ia"
    const val PENONTON = "penonton"
    const val REMOTER = "remoter"
    const val PRESET = "preset"
    const val TENTANG = "tentang"
}

/** Halaman di dalam paket ini yang tidak dibuka dari luar. */
internal object Dalam {
    const val FILE_ARSIP = "file-arsip"
    const val RCLONE = "rclone"
    const val RCLONE_TAMBAH = "rclone-tambah"
    const val YTDLP = "ytdlp"
    const val SUMBER = "sumber"
    const val SUMBER_UBAH = "sumber-ubah"
    const val UPLOAD = "upload"
    const val PRESET_LIHAT = "preset-lihat"
    const val PRESET_UBAH = "preset-ubah"
    const val YANG_BARU = "yang-baru"
    const val KREDIT = "kredit"
}

/** Halaman pengaturan bawaan KArchiver yang dibuka dari sini. Layarnya ada di modul app. */
enum class HalamanKArchiver { TAMPILAN, FILE, ARSIP, PENCARIAN, PENYIMPANAN, AKSES_TINGGI, TENTANG }

/** Posisi dan isi semua halaman Pengaturan; bertahan saat pindah tab dan putar layar. */
class ModelPengaturan : ViewModel() {
    /** Halaman yang sedang dibuka, paling atas di akhir. Kosong = halaman utama. */
    val tumpukan = mutableStateListOf<String>()

    val kunci = KeadaanKunci(viewModelScope)
    val akun = KeadaanAkun(viewModelScope)
    val penonton = KeadaanPenonton(viewModelScope)
    val rclone = KeadaanRclone(viewModelScope)
    val ytdlp = KeadaanYtdlp(viewModelScope)
    val sumber = KeadaanSumber(viewModelScope)
    val preset = KeadaanPreset(viewModelScope)
    val profil = KeadaanProfil(viewModelScope)

    fun ke(halaman: String) {
        if (tumpukan.lastOrNull() != halaman) tumpukan.add(halaman)
    }

    fun kembali() {
        tumpukan.removeLastOrNull()
    }

    /** Menutup [halaman] hanya bila masih di atas: jawaban server bisa datang setelah pemakai pindah. */
    fun tutup(halaman: String) {
        if (tumpukan.lastOrNull() == halaman) kembali()
    }
}

/** Dipisah supaya uji bisa menirukan sidik jari, yang tidak ada di Robolectric. */
internal object PintuSidik {
    var tersedia: (Context) -> Boolean = SidikJari::tersedia
    var minta: (Activity, String, (String?) -> Unit) -> Unit = { a, judul, hasil -> SidikJari.minta(a, judul, hasil) }
}

@Composable
fun LayarPengaturan(bukaKArchiver: (HalamanKArchiver) -> Unit) {
    val m: ModelPengaturan = viewModel()
    val minta = Reel.kemudi.mintaPengaturan
    LaunchedEffect(minta) {
        if (minta != null) {
            if (m.tumpukan.lastOrNull() != minta) {
                m.tumpukan.clear()
                m.tumpukan.add(minta)
            }
            Reel.kemudi.mintaPengaturan = null
        }
    }
    BackHandler(enabled = m.tumpukan.isNotEmpty()) { m.kembali() }
    val halaman = m.tumpukan.lastOrNull().orEmpty()
    // Posisi gulir tiap halaman diingat.
    rememberSaveableStateHolder().SaveableStateProvider(halaman) {
        when (halaman) {
            Halaman.KUNCI_ADMIN -> HalamanKunci(m)
            Halaman.AKUN_IA -> HalamanAkun(m)
            Halaman.PENONTON -> HalamanPenonton(m)
            Halaman.REMOTER -> HalamanRemoter(m)
            Halaman.PRESET -> HalamanPreset(m)
            Halaman.TENTANG -> HalamanUtama(m, bukaKArchiver, hanyaTentang = true)
            Dalam.FILE_ARSIP -> HalamanFileArsip(m, bukaKArchiver)
            Dalam.RCLONE -> HalamanRclone(m)
            Dalam.RCLONE_TAMBAH -> HalamanRcloneTambah(m)
            Dalam.YTDLP -> HalamanYtdlp(m)
            Dalam.SUMBER -> HalamanSumber(m)
            Dalam.SUMBER_UBAH -> HalamanSumberUbah(m)
            Dalam.UPLOAD -> HalamanUpload(m)
            Dalam.PRESET_LIHAT -> HalamanPresetLihat(m)
            Dalam.PRESET_UBAH -> HalamanPresetUbah(m)
            Dalam.YANG_BARU -> HalamanYangBaru(m)
            Dalam.KREDIT -> HalamanKredit(m, bukaKArchiver)
            else -> HalamanUtama(m, bukaKArchiver)
        }
    }
}

@Composable
private fun HalamanUtama(m: ModelPengaturan, bukaKArchiver: (HalamanKArchiver) -> Unit, hanyaTentang: Boolean = false) =
    LayarReel(if (hanyaTentang) "Tentang" else "Pengaturan", saatKembali = if (hanyaTentang) m::kembali else null) { sela ->
        KolomGulir(sela) {
            if (!hanyaTentang) {
                Umum(m, bukaKArchiver)
                JudulBagian("Akun dan preferensi")
                SusunanKartu {
                    val nomor by Reel.brankas.perubahan.collectAsState()
                    val ada = remember(nomor) { Reel.jaringan.kunci() != null }
                    BarisKartu("Kunci Admin", 0, 5, keterangan = if (ada) "Tersimpan di HP ini" else "Belum diisi", ikon = R.drawable.lucide_key_round) { m.ke(Halaman.KUNCI_ADMIN) }
                    BarisKartu("Kunci ReelOFF", 1, 5, keterangan = "Siapa yang boleh membuka koleksimu", ikon = R.drawable.lucide_shield_check) { m.ke(Halaman.PENONTON) }
                    BarisKartu("Akun Internet Archive", 2, 5, keterangan = "Akun untuk upload", ikon = R.drawable.lucide_users) { m.ke(Halaman.AKUN_IA) }
                    BarisKartu("Konfigurasi Remoter", 3, 5, keterangan = "rclone, yt-dlp, sumber, upload", ikon = R.drawable.lucide_server_cog) { m.ke(Halaman.REMOTER) }
                    BarisKartu("Preset FFmpeg", 4, 5, keterangan = "Kualitas hasil encode", ikon = R.drawable.lucide_clapperboard) { m.ke(Halaman.PRESET) }
                }
                JudulBagian("Tentang")
            }
            Tentang(m)
        }
    }

@Composable
private fun Umum(m: ModelPengaturan, bukaKArchiver: (HalamanKArchiver) -> Unit) {
    val konteks = LocalContext.current
    val layar = LocalActivity.current
    val s = Reel.setelan
    val kunciSidik by s.kunciSidikJari.aliran.collectAsState()
    val buram by s.buramRecents.aliran.collectAsState()
    val notifikasi by s.notifikasiJob.aliran.collectAsState()
    val wifi by s.hanyaWifi.aliran.collectAsState()
    var jelaskan by remember { mutableStateOf<String?>(null) }
    val izinNotifikasi = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { boleh ->
        if (!boleh) jelaskan = "Izin notifikasi ditolak. Nyalakan dari Setelan HP > Aplikasi > Reel Master > Notifikasi."
    }

    fun ubahKunci(nyala: Boolean) {
        val a = layar ?: return
        if (!PintuSidik.tersedia(a)) {
            if (nyala) jelaskan = "HP ini belum punya kunci layar. Pasang dulu PIN, pola, atau sidik jari di Setelan HP, lalu nyalakan lagi."
            else s.kunciSidikJari.atur(false)
            return
        }
        PintuSidik.minta(a, if (nyala) "Nyalakan kunci sidik jari" else "Matikan kunci sidik jari") { gagal ->
            if (gagal == null) s.kunciSidikJari.atur(nyala) else if (gagal.isNotEmpty()) jelaskan = gagal
        }
    }

    JudulBagian("Umum")
    SusunanKartu {
        BarisKartu("Tampilan", 0, 6, keterangan = "Tema, warna, dan ukuran", ikon = R.drawable.lucide_palette) { bukaKArchiver(HalamanKArchiver.TAMPILAN) }
        BarisSaklar("Kunci sidik jari", kunciSidik, 1, 6, "Terkunci saat dibuka dan setelah 2 menit di latar", R.drawable.lucide_fingerprint, saatUbah = ::ubahKunci)
        BarisSaklar("Buramkan di recent app", buram, 2, 6, "Isi layar tertutup di daftar aplikasi terakhir", R.drawable.lucide_eye_off) { s.buramRecents.atur(it) }
        BarisKartu("File dan arsip", 3, 6, keterangan = "File, arsip, pencarian, penyimpanan", ikon = R.drawable.lucide_file_archive) { m.ke(Dalam.FILE_ARSIP) }
        BarisSaklar("Notifikasi job", notifikasi, 4, 6, "Kabar saat job selesai, gagal, atau menunggu kamu", R.drawable.lucide_bell) { nyala ->
            s.notifikasiJob.atur(nyala)
            if (nyala && Build.VERSION.SDK_INT >= 33 && konteks.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                izinNotifikasi.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        BarisSaklar("Hanya Wi-Fi untuk kiriman", wifi, 5, 6, "File dari HP tidak dikirim lewat data seluler", R.drawable.lucide_wifi) { s.hanyaWifi.atur(it) }
    }
    jelaskan?.let {
        AlertDialog(
            onDismissRequest = { jelaskan = null },
            title = { Text("Belum bisa") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { jelaskan = null }) { Text("Mengerti") } },
        )
    }
}

fun versiTerpasang(konteks: Context): String = konteks.packageManager.getPackageInfo(konteks.packageName, 0).versionName.orEmpty()

@Composable
private fun Tentang(m: ModelPengaturan) {
    val konteks = LocalContext.current
    val versi = remember { versiTerpasang(konteks) }
    val pembaruan by Pembaruan.tampilan.collectAsState()
    SusunanKartu {
        BarisKartu(
            "Versi $versi".trim(), 0, 3, ikon = R.drawable.lucide_package_check,
            keterangan = when {
                pembaruan.memeriksa -> "Memeriksa pembaruan…"
                else -> pembaruan.pesanCek ?: "Ketuk untuk memeriksa pembaruan"
            },
        ) { Pembaruan.cekSekarang() }
        BarisKartu("Yang baru", 1, 3, ikon = R.drawable.lucide_sparkles) { m.ke(Dalam.YANG_BARU) }
        BarisKartu("Kredit", 2, 3, keterangan = "Lisensi dan kode sumber", ikon = R.drawable.lucide_heart) { m.ke(Dalam.KREDIT) }
    }
}

@Composable
private fun HalamanFileArsip(m: ModelPengaturan, bukaKArchiver: (HalamanKArchiver) -> Unit) =
    LayarReel("File dan arsip", saatKembali = m::kembali) { sela ->
        val baris = listOf(
            Triple("File", R.drawable.lucide_file, HalamanKArchiver.FILE),
            Triple("Arsip", R.drawable.lucide_file_archive, HalamanKArchiver.ARSIP),
            Triple("Pencarian", R.drawable.lucide_search, HalamanKArchiver.PENCARIAN),
            Triple("Penyimpanan", R.drawable.lucide_hard_drive, HalamanKArchiver.PENYIMPANAN),
            Triple("Akses tinggi", R.drawable.lucide_shield, HalamanKArchiver.AKSES_TINGGI),
        )
        KolomGulir(sela) {
            SusunanKartu {
                baris.forEachIndexed { i, (nama, ikon, tujuan) -> BarisKartu(nama, i, baris.size, ikon = ikon) { bukaKArchiver(tujuan) } }
            }
        }
    }

@Composable
private fun HalamanYangBaru(m: ModelPengaturan) = LayarReel("Yang baru", saatKembali = m::kembali) { sela ->
    val konteks = LocalContext.current
    KolomGulir(sela) {
        JudulBagian("Versi ${versiTerpasang(konteks)}".trim())
        Kartu { Catatan.YANG_BARU.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) } }
    }
}

private const val SUMBER_KODE = "https://github.com/cafeisekai/reel-master"

private val KREDIT = listOf(
    "KArchiver" to "Dasar pengelola file, GPL-3.0",
    "Mesin arsip Rust" to "Bagian dari KArchiver, Apache-2.0",
    "Termux" to "Tampilan terminal, Apache-2.0",
    "Lucide" to "Ikon, ISC",
    "sshj" to "Sambungan SSH, Apache-2.0",
    "BouncyCastle" to "Kriptografi, lisensi MIT",
    "OkHttp" to "Jaringan, Apache-2.0",
    "Media3" to "Pemutar video, Apache-2.0",
    "Coil" to "Pemuat gambar, Apache-2.0",
)

@Composable
private fun HalamanKredit(m: ModelPengaturan, bukaKArchiver: (HalamanKArchiver) -> Unit) = LayarReel("Kredit", saatKembali = m::kembali) { sela ->
    val buka = LocalUriHandler.current
    KolomGulir(sela) {
        Kartu {
            Text("Reel Master berlisensi GPL-3.0: kode sumbernya terbuka dan boleh diubah dengan lisensi yang sama.", style = MaterialTheme.typography.bodyMedium)
        }
        SusunanKartu {
            BarisKartu("Kode sumber", 0, 3, keterangan = "github.com/cafeisekai/reel-master", ikon = R.drawable.lucide_code) { runCatching { buka.openUri(SUMBER_KODE) } }
            BarisKartu("Lisensi", 1, 3, keterangan = "GNU GPL versi 3", ikon = R.drawable.lucide_scale) { runCatching { buka.openUri("$SUMBER_KODE/blob/main/LICENSE") } }
            BarisKartu("Tentang KArchiver dan log", 2, 3, ikon = R.drawable.lucide_info) { bukaKArchiver(HalamanKArchiver.TENTANG) }
        }
        JudulBagian("Dibangun dengan")
        Kartu {
            KREDIT.forEach { (nama, ket) ->
                Column {
                    Text(nama, style = MaterialTheme.typography.titleMedium)
                    Keterangan(ket)
                }
            }
        }
    }
}
