package io.github.cafeisekai.reelmaster.pengaturan

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject

const val CLI_PRESET = "ssh vps reelctl preset daftar"

class KeadaanPreset(private val lingkup: CoroutineScope) {
    val daftar = Muatan<DaftarPreset>(lingkup)
    val font = Muatan<List<Font>>(lingkup)
    var info by mutableStateOf<String?>(null)

    /** Preset yang sedang dilihat. */
    var dilihat by mutableStateOf<String?>(null)
    var draf by mutableStateOf<Preset?>(null)
    var hapus by mutableStateOf<Preset?>(null)

    // Uji 10 detik.
    var ujiId by mutableStateOf<String?>(null)
        private set
    var hasil by mutableStateOf<HasilUji?>(null)
        private set

    /** Isian yang sedang atau terakhir diuji. */
    var diuji by mutableStateOf("")
        private set
    var galatUji by mutableStateOf<String?>(null)
        private set
    private var memulai by mutableStateOf(false)

    val sedangUji get() = memulai || hasil is HasilUji.Jalan

    fun cari(id: String?) = daftar.data?.preset?.firstOrNull { it.id == id }

    /** Nama preset selain [p]. */
    fun namaLain(p: Preset) = daftar.data?.preset.orEmpty().filter { it.id != p.id }.map { it.nama }

    fun muat() {
        daftar.jalankan { DaftarPreset.dari(Reel.jaringan.vps("/api/presets")) }
    }

    private fun kirim(jalur: String, badan: JSONObject, teks: String, selesai: () -> Unit = {}) {
        info = null
        daftar.jalankan({ info = teks; selesai() }) { DaftarPreset.dari(Reel.jaringan.vps(jalur, badan)) }
    }

    fun simpan(selesai: () -> Unit) {
        val p = draf ?: return
        if (periksaPreset(p, namaLain(p)).isNotEmpty()) return
        kirim("/api/presets", p.badan(), "Preset tersimpan.") {
            draf = null
            selesai()
        }
    }

    fun kembalikan(p: Preset) = kirim("/api/presets/kembalikan", JSONObject().put("id", p.id), "${p.nama} kembali ke bawaan.")

    fun buang(p: Preset, selesai: () -> Unit) = kirim("/api/presets/hapus", JSONObject().put("id", p.id), "Preset ${p.nama} dihapus.", selesai)

    fun mulaiUji(p: Preset) {
        if (sedangUji || daftar.data?.sibuk == true || periksaPreset(p, namaLain(p)).isNotEmpty()) return
        val badan = p.badan()
        memulai = true
        galatUji = null
        hasil = null
        ujiId = null
        diuji = badan.toString()
        lingkup.launch {
            try {
                ujiId = Reel.jaringan.vps("/api/presets/uji", badan).getString("uji")
                hasil = HasilUji.Jalan(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                galatUji = e.pesanPemakai()
            } finally {
                memulai = false
            }
        }
    }

    /** Satu kali tanya kemajuan uji. */
    suspend fun tanyaUji() {
        val id = ujiId ?: return
        try {
            val jawaban = HasilUji.dari(Reel.jaringan.vps("/api/presets/uji/$id"))
            if (id != ujiId) return
            hasil = jawaban
            galatUji = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is GalatServer && e.kode == 404) hasil = HasilUji.Gagal("Uji sudah tidak ada di VPS, ulangi.")
            else galatUji = e.pesanPemakai()
        }
    }

    // ---------- font ----------

    fun muatFont() {
        font.jalankan { Font.daftar(Reel.jaringan.vps("/api/fonts")) }
    }

    fun unggahFont(nama: String, ukuran: Long, badan: RequestBody) {
        Font.periksaBerkas(nama, ukuran)?.let {
            info = it
            return
        }
        info = null
        val sebelum = font.data.orEmpty().map { it.berkas }.toSet()
        font.jalankan({ daftarBaru ->
            val baru = daftarBaru.firstOrNull { it.berkas != null && it.berkas !in sebelum }
            if (baru != null) draf = draf?.copy(font = baru.nama)
            info = if (baru != null) "Font ${baru.nama} terpasang dan dipilih." else "Font terunggah."
        }) { Font.daftar(Reel.jaringan.vpsMentah("POST", "/api/fonts?berkas=" + Uri.encode(nama), badan)) }
    }

    fun hapusFont(f: Font) {
        font.jalankan({
            if (draf?.font == f.nama) draf = draf?.copy(font = "Noto Sans")
            info = "Font ${f.nama} dihapus."
        }) { Font.daftar(Reel.jaringan.vps("/api/fonts/hapus", JSONObject().put("berkas", f.berkas))) }
    }
}

private fun ribuan(teks: String) = teks.toIntOrNull()?.let { String.format(Locale.forLanguageTag("id"), "%,d", it) } ?: teks

private fun ringkasan(p: Preset) = "CRF ${p.crf} · maks ${ribuan(p.mbr)} kbps · kecepatan ${p.kecepatan} · ${p.tinggi}p"

private fun ukuranFont(v: Int) = if (v == 0) "Bawaan" else "$v"

private fun garis(v: Int) = if (v < 0) "Bawaan" else "$v"

@Composable
fun HalamanPreset(m: ModelPengaturan) {
    val k = m.preset
    val tua = k.daftar.data == null && k.daftar.galat.mesinTua()
    LayarReel(
        "Preset FFmpeg", saatKembali = m::kembali,
        pesan = { if (tua) PesanMuatan(m.profil.daftar, m.profil.info) { m.profil.info = null } else PesanMuatan(k.daftar, k.info) { k.info = null } },
    ) { sela ->
        if (tua) {
            IsiMuatan(m.profil.daftar, sela, m.profil::muat) {
                Spanduk("Mesin VPS perlu diperbarui untuk preset lengkap. Sekarang baru CRF dan bitrate yang bisa diubah.")
                EditorProfil(m.profil)
            }
        } else IsiMuatan(k.daftar, sela, k::muat) { data ->
            val (bawaan, buatan) = data.preset.partition { it.bawaan }
            @Composable
            fun susun(daftar: List<Preset>) = SusunanKartu {
                daftar.forEachIndexed { i, p ->
                    BarisKartu(if (p.diubah) "${p.nama} (diubah)" else p.nama, i, daftar.size, keterangan = ringkasan(p), ikon = R.drawable.lucide_clapperboard) {
                        k.dilihat = p.id
                        m.ke(Dalam.PRESET_LIHAT)
                    }
                }
            }
            JudulBagian("Bawaan")
            susun(bawaan)
            JudulBagian("Buatan kamu")
            if (buatan.isEmpty()) Keterangan("Belum ada. Buka preset bawaan lalu salin jadi preset baru.") else susun(buatan)
            TombolCli(CLI_PRESET, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun HalamanPresetLihat(m: ModelPengaturan) {
    val k = m.preset
    val p = k.cari(k.dilihat)
    LayarReel(p?.nama ?: "Preset", saatKembali = m::kembali, pesan = { PesanMuatan(k.daftar, k.info) { k.info = null } }) { sela ->
        IsiMuatan(k.daftar, sela, k::muat) { data ->
            if (p == null) {
                Keterangan("Preset ini sudah tidak ada.")
                return@IsiMuatan
            }
            val baris = listOf(
                "Codec" to "SVT-AV1 10-bit",
                "CRF" to p.crf,
                "Bitrate maksimum" to "${ribuan(p.mbr)} kbps",
                "Preset kecepatan" to "${p.kecepatan}",
                "Resolusi maksimum" to "${p.tinggi}p",
                "Jarak keyframe" to "${p.keyframe} detik",
                "Audio" to "Salin bila AAC, MP3, atau Opus; selain itu AAC ${p.audio} kbps",
                "Hardsub" to if (p.hardsub) "Nyala bila ada subtitle" else "Mati",
                "Font SRT" to p.font,
                "Ukuran huruf SRT" to ukuranFont(p.ukuranFont),
                "Garis tepi SRT" to garis(p.garisTepi),
            )
            Kartu {
                baris.forEach { (nama, nilai) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(nama, Modifier.weight(2f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(nilai, Modifier.weight(3f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            peringatanKecepatan(p.kecepatan)?.let { Spanduk(it, bahaya = true) }
            Button(onClick = { k.draf = p.salinan(data.preset.map { it.nama }); m.ke(Dalam.PRESET_UBAH) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Salin jadi preset baru")
            }
            FlowTombol {
                FilledTonalButton(onClick = { k.draf = p; m.ke(Dalam.PRESET_UBAH) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Ubah") }
                if (p.bawaan && p.diubah) OutlinedButton(onClick = { k.kembalikan(p) }, enabled = !k.daftar.sibuk, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Kembalikan bawaan")
                }
                if (!p.bawaan) TextButton(onClick = { k.hapus = p }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            }
            BagianUji(k, p)
        }
    }
    k.hapus?.let { h ->
        DialogYakin("Hapus preset ${h.nama}?", "Job yang sudah dibuat tidak berubah.", "Hapus", bahaya = true, saatTutup = { k.hapus = null }) {
            k.hapus = null
            k.buang(h) { m.tutup(Dalam.PRESET_LIHAT) }
        }
    }
}

/** Tombol dan hasil uji 10 detik. Kemajuan ditanya tiap 2 detik selama halaman tampil. */
@Composable
private fun BagianUji(k: KeadaanPreset, p: Preset) {
    val sibuk = k.daftar.data?.sibuk == true
    val pemilik = LocalLifecycleOwner.current
    val jalan = k.hasil is HasilUji.Jalan
    LaunchedEffect(k.ujiId, jalan, pemilik) {
        if (k.ujiId == null || !jalan) return@LaunchedEffect
        pemilik.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (k.hasil is HasilUji.Jalan) {
                delay(2000)
                k.tanyaUji()
            }
        }
    }
    val sah = periksaPreset(p, k.namaLain(p)).isEmpty()
    Kartu {
        Text("Coba pengaturan ini", style = MaterialTheme.typography.titleMedium)
        Keterangan("Memproses potongan pendek dari video yang sudah ada dengan pengaturan ini.")
        FilledTonalButton(onClick = { k.mulaiUji(p) }, enabled = !sibuk && !k.sedangUji && sah, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (k.sedangUji) "Sedang diuji…" else "Uji 10 detik")
        }
        if (sibuk) Keterangan("Ada job berjalan. Uji bisa dipakai setelah job itu selesai.")
        k.galatUji?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        val h = k.hasil ?: return@Kartu
        if (h !is HasilUji.Jalan && p.sahDanBeda(k)) Keterangan("Pengaturan sudah berbeda dari yang diuji di bawah ini.")
        when (h) {
            is HasilUji.Jalan -> {
                LinearProgressIndicator(progress = { h.persen / 100f }, modifier = Modifier.fillMaxWidth())
                Keterangan("${h.persen}%")
            }
            is HasilUji.Gagal -> Text("Gagal: ${h.pesan}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            is HasilUji.Selesai -> {
                val id = Locale.forLanguageTag("id")
                Text("Ukuran ${teksUkuran(h.ukuran)} untuk ${String.format(id, "%.1f", h.detik)} detik", style = MaterialTheme.typography.bodyMedium)
                Text("Kecepatan ${String.format(id, "%.2f", h.kali)}× (${String.format(id, "%.1f", h.fps)} fps, ${String.format(id, "%.0f", h.lama)} detik kerja)", style = MaterialTheme.typography.bodyMedium)
                Text("Bitrate ${ribuan(h.kbps.toString())} kbps", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun Preset.sahDanBeda(k: KeadaanPreset) = periksaPreset(this, k.namaLain(this)).isEmpty() && badan().toString() != k.diuji

/** RequestBody yang membaca berkas pilihan pemakai saat dikirim. */
private fun badanDari(konteks: Context, uri: Uri, ukuran: Long) = object : RequestBody() {
    override fun contentType() = "application/octet-stream".toMediaType()
    override fun contentLength() = ukuran
    override fun writeTo(sink: BufferedSink) {
        konteks.contentResolver.openInputStream(uri)!!.source().use { sink.writeAll(it) }
    }
}

private fun namaDanUkuran(konteks: Context, uri: Uri): Pair<String, Long> =
    konteks.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (!c.moveToFirst()) null else c.getString(0).orEmpty() to (if (c.isNull(1)) -1L else c.getLong(1))
    } ?: (uri.lastPathSegment.orEmpty() to -1L)

@Composable
fun HalamanPresetUbah(m: ModelPengaturan) {
    val k = m.preset
    val konteks = LocalContext.current
    var pilihFont by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val pilihBerkas = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (nama, ukuran) = namaDanUkuran(konteks, uri)
            k.unggahFont(nama, ukuran, badanDari(konteks, uri, ukuran))
        }
    }
    val p = k.draf
    LayarReel(
        if (p?.id == null) "Preset baru" else "Ubah ${p.nama}", saatKembali = m::kembali,
        pesan = { if (k.font.galat != null) PesanBawah(k.font.galat?.pesanPemakai(), bahaya = true) { k.font.galat = null } else PesanMuatan(k.daftar, k.info) { k.info = null } },
    ) { sela ->
        if (p == null) return@LayarReel
        val salah = periksaPreset(p, k.namaLain(p))
        KolomGulir(sela) {
            if (p.bawaan) Keterangan("Preset bawaan bisa diubah dan dikembalikan, tetapi namanya tetap.")
            else Isian(p.nama, { k.draf = p.copy(nama = it) }, "Nama preset", galat = salah["nama"])
            Keterangan("Codec tetap SVT-AV1 10-bit.")
            Isian(p.crf, { k.draf = p.copy(crf = it) }, "CRF", angka = true, galat = salah["crf"], bantuan = "20 sampai 50; makin kecil makin tajam dan besar")
            Isian(p.mbr, { k.draf = p.copy(mbr = it) }, "Bitrate maksimum (kbps)", angka = true, galat = salah["mbr"], bantuan = "1000 sampai 12000")
            JudulBagian("Preset kecepatan")
            Chip(BATAS_KECEPATAN.toList(), p.kecepatan, { "$it" }) { k.draf = p.copy(kecepatan = it) }
            peringatanKecepatan(p.kecepatan)?.let { Spanduk(it, bahaya = true) }
            JudulBagian("Resolusi maksimum")
            Chip(PILIHAN_TINGGI, p.tinggi, { "${it}p" }) { k.draf = p.copy(tinggi = it) }
            Isian(p.keyframe, { k.draf = p.copy(keyframe = it) }, "Jarak keyframe (detik)", angka = true, galat = salah["keyframe"], bantuan = "2 sampai 10")
            Isian(p.audio, { k.draf = p.copy(audio = it) }, "Audio AAC (kbps)", angka = true, galat = salah["audio"], bantuan = "96 sampai 256; AAC, MP3, dan Opus disalin apa adanya")
            JudulBagian("Subtitle")
            SusunanKartu {
                BarisSaklar("Hardsub", p.hardsub, 0, 2, "Tulis subtitle ke gambar bila ada", R.drawable.lucide_captions) { k.draf = p.copy(hardsub = it) }
                BarisKartu("Font SRT", 1, 2, keterangan = p.font, ikon = R.drawable.lucide_type) { pilihFont = true }
            }
            Keterangan("Font, ukuran, dan garis tepi hanya untuk SRT. Subtitle ASS tetap memakai gaya dan font aslinya.")
            Keterangan("Ukuran huruf")
            Chip((PILIHAN_UKURAN_FONT + p.ukuranFont).distinct().sorted(), p.ukuranFont, ::ukuranFont) { k.draf = p.copy(ukuranFont = it) }
            Keterangan("Garis tepi")
            Chip(PILIHAN_GARIS, p.garisTepi, ::garis) { k.draf = p.copy(garisTepi = it) }
            Button(onClick = {
                // Kembali ke daftar: halaman lihat tidak berlaku lagi untuk salinan baru.
                k.simpan {
                    m.tutup(Dalam.PRESET_UBAH)
                    if (p.id == null) m.tutup(Dalam.PRESET_LIHAT)
                }
            }, enabled = salah.isEmpty() && !k.daftar.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (k.daftar.sibuk) "Menyimpan…" else "Simpan preset")
            }
            BagianUji(k, p)
        }
    }
    if (pilihFont && p != null) LembarFont(k, p, saatTutup = { pilihFont = false }) { pilihBerkas.launch(arrayOf("*/*")) }
}

@Composable
private fun LembarFont(k: KeadaanPreset, p: Preset, saatTutup: () -> Unit, saatUnggah: () -> Unit) {
    var hapus by remember { mutableStateOf<Font?>(null) }
    LaunchedEffect(Unit) { k.muatFont() }
    Lembar("Font SRT", saatTutup) {
        val daftar = k.font.data
        if (k.font.sibuk) LinearProgressIndicator(Modifier.fillMaxWidth())
        k.font.galat?.let { Text(it.pesanPemakai(), Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error) }
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(daftar.orEmpty(), key = { it.berkas ?: "sistem:${it.nama}" }) { f ->
                Row(
                    Modifier.fillMaxWidth().selectable(f.nama == p.font, role = Role.RadioButton) { k.draf = p.copy(font = f.nama); saatTutup() }
                        .heightIn(min = 48.dp).padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(f.nama == p.font, onClick = null, Modifier.padding(horizontal = 8.dp))
                    Text(f.nama, Modifier.weight(1f))
                    if (f.berkas != null) TombolIkon(R.drawable.lucide_trash_2, "Hapus font ${f.nama}") { hapus = f }
                }
            }
        }
        FilledTonalButton(onClick = saatUnggah, enabled = !k.font.sibuk, modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp)) {
            Text("Unggah .ttf atau .otf (maks 20 MB)")
        }
        k.info?.let { Text(it, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall) }
    }
    hapus?.let { f ->
        DialogYakin("Hapus font ${f.nama}?", "Preset yang memakai font ini perlu diganti fontnya.", "Hapus", bahaya = true, saatTutup = { hapus = null }) {
            hapus = null
            k.hapusFont(f)
        }
    }
}
