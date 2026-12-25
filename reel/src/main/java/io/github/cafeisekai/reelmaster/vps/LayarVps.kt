package io.github.cafeisekai.reelmaster.vps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Keterangan
import io.github.cafeisekai.reelmaster.pengaturan.PENJELASAN_MESIN_LAMA
import io.github.cafeisekai.reelmaster.pengaturan.PerluKunci
import io.github.cafeisekai.reelmaster.pengaturan.Spanduk
import io.github.cafeisekai.reelmaster.pengaturan.kunciDitolak
import io.github.cafeisekai.reelmaster.pengaturan.mesinTua
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.teksLama
import io.github.cafeisekai.reelmaster.ui.teksTanggal
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

private const val SELANG_MS = 3000L

class ModelVps : ViewModel() {
    var data by mutableStateOf<Pantauan?>(null)
        private set
    var galat by mutableStateOf<Throwable?>(null)
        private set
    var halamanRuang by mutableStateOf(false)
    private var asal: Pair<String?, String>? = null
    val ruang = KeadaanRuang(viewModelScope)

    /** Satu kali baca. Data lama dipertahankan bila gagal. */
    suspend fun ambil() {
        try {
            data = Pantauan.dari(Reel.jaringan.vps("/api/vps"))
            galat = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            galat = e
        }
    }

    /** Data dari kunci atau alamat lama tidak ditampilkan lagi. */
    fun pakai(baru: Pair<String?, String>) {
        if (asal != null && asal != baru) lupakan()
        asal = baru
    }

    private fun lupakan() {
        data = null
        galat = null
        ruang.lupakan()
    }
}

private fun bukaTerminalVps() = Reel.kemudi.bukaTerminal("ssh vps", sesiBaru = true, jalankan = true, nama = "VPS")

@Composable
fun LayarVps() {
    val m: ModelVps = viewModel()
    val nomor by Reel.brankas.perubahan.collectAsState()
    val kunci = remember(nomor) { Reel.jaringan.kunci() }
    val asal = kunci to Reel.jaringan.vps
    LaunchedEffect(asal) { m.pakai(asal) }

    if (m.halamanRuang && kunci != null) {
        LayarRuang(m)
        return
    }

    // Memantau hanya selama layar ini tampak dan aplikasi di depan.
    val pemilik = LocalLifecycleOwner.current
    LaunchedEffect(pemilik, asal) {
        if (kunci == null) return@LaunchedEffect
        pemilik.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                m.ambil()
                // Kunci salah tidak dicoba terus: server membatasi percobaan salah.
                if (m.galat.kunciDitolak()) break
                delay(if (m.galat.mesinTua()) 10 * SELANG_MS else SELANG_MS)
            }
        }
    }

    LayarReel("VPS") { sela ->
        val d = m.data
        val galat = m.galat
        when {
            kunci == null -> DenganTerminal { PerluKunci(salah = false, it) }
            galat.kunciDitolak() -> DenganTerminal { PerluKunci(salah = true, it) }
            galat.mesinTua() -> DenganTerminal { Kosong(R.drawable.lucide_server_cog, "Mesin VPS perlu diperbarui", PENJELASAN_MESIN_LAMA, it) }
            d == null && galat != null -> DenganTerminal { Kosong(R.drawable.lucide_server_off, "VPS tidak terjangkau", "${galat.pesanPemakai()} Dicoba lagi otomatis.", it) }
            d == null -> Memuat()
            else -> KolomGulir(sela) {
                if (galat != null) Spanduk("Gagal memperbarui: ${galat.pesanPemakai().trimEnd('.')}. Angka di bawah dari ${teksTanggal(d.waktu)}.", bahaya = true)
                KartuCpu(d)
                KartuMemori(d)
                KartuDisk(d) { m.halamanRuang = true }
                KartuJaringan(d)
                KartuLayanan(d)
                TombolTerminal()
            }
        }
    }
}

/** Keadaan kosong dengan tombol terminal tetap ada di bawahnya. */
@Composable
private fun DenganTerminal(isi: @Composable (Modifier) -> Unit) = Column(Modifier.padding(bottom = 16.dp)) {
    isi(Modifier.weight(1f))
    TombolTerminal(Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun TombolTerminal(modifier: Modifier = Modifier) = Button(::bukaTerminalVps, modifier.fillMaxWidth().heightIn(min = 48.dp)) {
    Ikon(R.drawable.lucide_terminal, null, Modifier.padding(end = 8.dp).size(18.dp))
    Text("Terminal VPS")
}

private val KUNING_GELAP = Color(0xFFFFC857)
private val KUNING_TERANG = Color(0xFF7A5900)

@Composable
private fun warna(t: Tingkat): Color = when (t) {
    Tingkat.AMAN -> MaterialTheme.colorScheme.primary
    Tingkat.WASPADA -> if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) KUNING_GELAP else KUNING_TERANG
    Tingkat.BAHAYA -> MaterialTheme.colorScheme.error
}

/** Judul kartu dengan status berupa ikon dan teks, supaya tidak hanya dibedakan warna. */
@Composable
private fun Kepala(judul: String, ikon: Int, tingkat: Tingkat, status: String?) = Row(
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    Ikon(ikon, null, Modifier.size(20.dp))
    Text(judul, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    if (status != null) {
        val w = warna(tingkat)
        Ikon(
            when (tingkat) {
                Tingkat.AMAN -> R.drawable.lucide_circle_check
                Tingkat.WASPADA -> R.drawable.lucide_triangle_alert
                Tingkat.BAHAYA -> R.drawable.lucide_circle_alert
            },
            null, Modifier.size(18.dp), w,
        )
        Text(status, style = MaterialTheme.typography.labelLarge, color = w)
    }
}

private fun persen(v: Double) = "${Math.round(v)}%"

@Composable
private fun Batang(nilai: Float, tingkat: Tingkat) = LinearProgressIndicator(
    progress = { nilai }, modifier = Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics {}, color = warna(tingkat),
    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {},
)

@Composable
private fun KartuCpu(d: Pantauan) = Kartu {
    val t = tingkatCpu(d.rata6jam)
    Kepala("CPU", R.drawable.lucide_cpu, t, when (t) { Tingkat.AMAN -> "Aman"; Tingkat.WASPADA -> "Tinggi"; Tingkat.BAHAYA -> "Lewat batas" })
    Text(persen(d.cpu), style = MaterialTheme.typography.displaySmall)
    d.inti.forEachIndexed { i, v ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Inti ${i + 1}", Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Column(Modifier.weight(1f)) { Batang((v / 100).toFloat(), Tingkat.AMAN) }
            Text(persen(v), Modifier.width(40.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
    val satuJam = d.riwayat.takeLast(60)
    if (satuJam.size >= 2) {
        Keterangan("1 jam terakhir. Garis putus-putus: batas 85%.")
        Grafik(satuJam.map { it.persen })
    } else Keterangan("Grafik muncul setelah mesin mengumpulkan beberapa menit data.")
    val rata = d.rata6jam
    Text(
        if (rata == null) "Rata-rata 6 jam belum ada" else "Rata-rata 6 jam: ${persen(rata)}" + if (d.cakupan < 21600) " (baru ${teksLama(d.cakupan)})" else "",
        style = MaterialTheme.typography.titleSmall, color = if (t == Tingkat.AMAN) MaterialTheme.colorScheme.onSurface else warna(t),
    )
    Keterangan("Penyedia VPS membatasi rata-rata CPU 85% selama 6 jam. Kuning mulai 75%.")
}

@Composable
private fun Grafik(nilai: List<Double>) {
    val garis = MaterialTheme.colorScheme.primary
    val batas = MaterialTheme.colorScheme.error
    val alas = MaterialTheme.colorScheme.outlineVariant
    val ket = "Grafik CPU 1 jam, terendah ${persen(nilai.min())}, tertinggi ${persen(nilai.max())}"
    Canvas(Modifier.fillMaxWidth().height(96.dp).padding(vertical = 2.dp).semantics { contentDescription = ket }) {
        fun y(v: Double) = size.height * (1f - (v.toFloat() / 100f).coerceIn(0f, 1f))
        for (v in listOf(0.0, 50.0, 100.0)) drawLine(alas, Offset(0f, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
        drawLine(batas, Offset(0f, y(85.0)), Offset(size.width, y(85.0)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        // Titik terbaru selalu di tepi kanan; satu titik mewakili satu menit.
        val langkah = size.width / 59f
        val jalur = Path()
        nilai.forEachIndexed { i, v ->
            val x = size.width - (nilai.size - 1 - i) * langkah
            if (i == 0) jalur.moveTo(x, y(v)) else jalur.lineTo(x, y(v))
        }
        drawPath(jalur, garis, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun KartuMemori(d: Pantauan) = Kartu {
    val ram = tingkatMemori(d.ramPakai, d.ramTotal)
    val swap = tingkatMemori(d.swapPakai, d.swapTotal)
    val t = maxOf(ram, swap)
    Kepala("RAM dan swap", R.drawable.lucide_memory_stick, t, if (t == Tingkat.AMAN) "Aman" else "Hampir penuh")
    Text("RAM ${teksUkuran(d.ramPakai)} dari ${teksUkuran(d.ramTotal)} (${persen(bagian(d.ramPakai, d.ramTotal) * 100.0)})", style = MaterialTheme.typography.bodyMedium)
    Batang(bagian(d.ramPakai, d.ramTotal), ram)
    if (d.swapTotal > 0) {
        Text("Swap ${teksUkuran(d.swapPakai)} dari ${teksUkuran(d.swapTotal)}", style = MaterialTheme.typography.bodyMedium)
        Batang(bagian(d.swapPakai, d.swapTotal), swap)
    } else Keterangan("Tidak ada swap.")
}

@Composable
private fun KartuDisk(d: Pantauan, saatBersihkan: () -> Unit) = Kartu {
    val t = tingkatDisk(d.diskSisa, d.diskTotal)
    Kepala("Disk", R.drawable.lucide_hard_drive, t, if (t == Tingkat.AMAN) "Aman" else "Hampir penuh")
    Text("Terpakai ${ukuranDisk(d.diskPakai)} dari ${ukuranDisk(d.diskTotal)}", style = MaterialTheme.typography.bodyMedium)
    Batang(bagian(d.diskPakai, d.diskTotal), t)
    Text("Sisa ${ukuranDisk(d.diskSisa)}", style = MaterialTheme.typography.bodyMedium)
    Text("Ruang kerja Remoter ${ukuranDisk(d.kerja)} dari jatah ${ukuranDisk(d.jatah)}", style = MaterialTheme.typography.bodyMedium)
    Batang(bagian(d.kerja, d.jatah), Tingkat.AMAN)
    androidx.compose.material3.FilledTonalButton(onClick = saatBersihkan, modifier = Modifier.heightIn(min = 48.dp)) {
        Ikon(R.drawable.lucide_brush_cleaning, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text("Bersihkan ruang")
    }
}

private fun kecepatan(byte: Long) = "${teksUkuran(byte)}/dtk"

@Composable
private fun KartuJaringan(d: Pantauan) = Kartu {
    Kepala("Jaringan", R.drawable.lucide_network, Tingkat.AMAN, null)
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        for ((nama, ikon, v) in listOf(Triple("Unduh", R.drawable.lucide_arrow_down, d.unduh), Triple("Unggah", R.drawable.lucide_arrow_up, d.unggah))) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ikon(ikon, null, Modifier.padding(end = 4.dp).size(16.dp))
                    Text(nama, style = MaterialTheme.typography.labelMedium)
                }
                Text(kecepatan(v), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun KartuLayanan(d: Pantauan) = Kartu {
    val t = tingkatMesin(d.mesin)
    Kepala("Layanan", R.drawable.lucide_activity, t, when (t) { Tingkat.AMAN -> "Antrean hidup"; Tingkat.WASPADA -> "Tidak terbaca"; Tingkat.BAHAYA -> "Antrean mati" })
    if (t == Tingkat.BAHAYA) Text("Layanan antrean tidak berjalan (${d.mesin}). Cek lewat Terminal VPS.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    Text("Versi mesin: ${d.versi.ifEmpty { "tidak terbaca" }}", style = MaterialTheme.typography.bodyMedium)
    Text("Menyala ${teksLama(d.menyala)}", style = MaterialTheme.typography.bodyMedium)
    if (d.job.isEmpty()) Keterangan("Tidak ada job berjalan.")
    d.job.forEach { Text("Job #${it.id} · ${namaTahap(it.tahap)}${it.batch?.let { b -> " · $b" }.orEmpty()}", style = MaterialTheme.typography.bodyMedium) }
}
