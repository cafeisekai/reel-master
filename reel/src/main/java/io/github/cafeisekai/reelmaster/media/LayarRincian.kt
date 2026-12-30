package io.github.cafeisekai.reelmaster.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Chip
import io.github.cafeisekai.reelmaster.pengaturan.Keterangan
import io.github.cafeisekai.reelmaster.pengaturan.mesinTua
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksDurasi
import io.github.cafeisekai.reelmaster.ui.teksLama
import io.github.cafeisekai.reelmaster.ui.teksTanggal
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.util.Locale

private val WARNA_VIDEO = Color(0xFF4C8DEB)
private val WARNA_GAMBAR = Color(0xFFDE8435)
private val WARNA_TAMPILAN = Color(0xFF35A279)
private const val BARIS_AWAL = 8

/** Pemakaian penyimpanan semua media: per jenis, per akun Archive, dan menurut pilihan pemakai. */
@Composable
fun LayarRincian(vm: MediaVm) {
    val k = vm.rincian
    val db = vm.db
    val ia = k.ia.data?.takeIf { it.waktu != null }
    fun tutup() {
        vm.tempat = Tempat.Daftar
    }
    BackHandler { tutup() }
    LaunchedEffect(Unit) { k.muat() }
    val video = remember(db) { db.media.values.filter { it.video } }
    val gambar = remember(db) { db.media.values.filter { !it.video } }
    val pVideo = video.porsi()
    val pGambar = gambar.porsi()
    val poster = ia?.jumlah("poster")
    val thumbnail = ia?.jumlah("thumbnail")
    val total = pVideo.byte + pGambar.byte + (poster?.byte ?: 0) + (thumbnail?.byte ?: 0)

    LayarReel(
        "Rincian Storage", saatKembali = ::tutup, keterangan = ia?.waktu?.let { "Dihitung ${teksTanggal(it)}" },
        aksi = { TombolIkon(R.drawable.lucide_refresh_cw, "Hitung ulang", aktif = !k.ia.sibuk) { k.muat(hitungUlang = true) } },
    ) { sela ->
        KolomGulir(sela) {
            Kartu {
                Text(teksUkuran(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Keterangan("${db.media.size} media di ${db.media.values.mapTo(HashSet()) { it.item }.size} item Archive")
                Batang(listOf(WARNA_VIDEO to pVideo.byte, WARNA_GAMBAR to pGambar.byte, WARNA_TAMPILAN to (poster?.byte ?: 0) + (thumbnail?.byte ?: 0)), total, 12)
                BarisJenis("Video", WARNA_VIDEO, pVideo, total, "durasi ${teksLama(video.sumOf { it.durasiMs } / 1000)}")
                BarisJenis("Gambar", WARNA_GAMBAR, pGambar, total, gambar.count { it.bergerak }.takeIf { it > 0 }?.let { "$it di antaranya bergerak" })
                if (poster != null && thumbnail != null) {
                    BarisJenis("Poster", WARNA_TAMPILAN, poster, total, null)
                    BarisJenis("Thumbnail", WARNA_TAMPILAN, thumbnail, total, null)
                }
                val foto = db.label.values.flatMap { it.orang.foto }
                if (foto.isNotEmpty()) Keterangan("Di luar Archive: ${foto.size} foto pemeran dan kreator, ${teksUkuran(foto.sumOf { it.ukuran })} di Cloudflare.")
            }

            JudulBagian("Per akun Archive")
            PerAkun(vm, ia)

            JudulBagian("Dibagi menurut")
            Chip(Bagi.entries, k.bagi, { it.teks }) { k.bagi = it }
            val baris = remember(db, k.bagi) { bagi(db, k.bagi) }
            var semua by remember(k.bagi) { mutableStateOf(false) }
            Kartu {
                val terbesar = baris.maxOfOrNull { it.porsi.byte } ?: 0
                (if (semua) baris else baris.take(BARIS_AWAL)).forEach { BarisBatang(it, terbesar) }
                if (baris.isEmpty()) Keterangan("Belum ada media.")
                if (baris.size > BARIS_AWAL) TextButton({ semua = !semua }) { Text(if (semua) "Ringkas" else "Lihat semua (${baris.size})") }
                if (k.bagi == Bagi.KREATOR) Keterangan("Media dengan beberapa kreator dihitung di masing-masing.")
            }

            val besar = remember(db) { db.media.values.sortedByDescending { it.ukuran }.take(5) }
            if (besar.isNotEmpty()) {
                JudulBagian("Media terbesar")
                SusunanKartu {
                    besar.forEachIndexed { i, m ->
                        BarisKartu(
                            m.nama, i, besar.size,
                            keterangan = listOfNotNull(teksUkuran(m.ukuran), "${m.lebar}×${m.tinggi}", if (m.video) teksDurasi(m.durasiMs) else null).joinToString(" · "),
                            ikon = if (m.video) R.drawable.lucide_film else R.drawable.lucide_image,
                        ) { vm.lihat(m) }
                    }
                }
            }
            if (ia != null) DiLuarKatalog(ia)
        }
    }
}

@Composable
private fun PerAkun(vm: MediaVm, ia: RincianIa?) {
    val m = vm.rincian.ia
    val kini = m.data
    val galat = m.galat
    val pesan = when {
        galat.mesinTua() -> "Mesin VPS perlu diperbarui supaya poster, thumbnail, dan pembagian akun bisa dihitung."
        galat != null -> galat.pesanPemakai()
        kini?.berjalan == false -> kini.galat
        else -> null
    }
    if (pesan != null) Kartu(warna = MaterialTheme.colorScheme.secondaryContainer) {
        Text(pesan, style = MaterialTheme.typography.bodyMedium)
        TextButton({ vm.rincian.muat(hitungUlang = kini?.galat != null) }) { Text("Coba lagi") }
    }
    if (kini?.berjalan == true || (m.sibuk && kini == null)) Kartu {
        val total = kini?.total ?: 0
        Text(if (total > 0) "Membaca isi Archive: ${kini?.selesai} dari $total item" else "Membaca isi Archive…", style = MaterialTheme.typography.bodyMedium)
        if (total > 0) LinearProgressIndicator({ (kini?.selesai ?: 0) / total.toFloat() }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (ia == null) return
    val terbesar = ia.akun.maxOfOrNull { it.media.byte + it.tampilan.byte } ?: 0
    ia.akun.forEach { a ->
        Kartu {
            val isi = a.media.byte + a.tampilan.byte
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(a.nama, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(teksUkuran(isi), style = MaterialTheme.typography.titleMedium)
            }
            if (a.item == 0) Keterangan("Belum ada media di akun ini.") else {
                Batang(listOf(WARNA_VIDEO to a.video.byte, WARNA_GAMBAR to a.gambar.byte, WARNA_TAMPILAN to a.tampilan.byte), terbesar, 8)
                Keterangan("${a.media.n} media di ${a.item} item")
                Keterangan(listOfNotNull(
                    "${a.video.n} video ${teksUkuran(a.video.byte)}".takeIf { a.video.n > 0 }, "${a.gambar.n} gambar ${teksUkuran(a.gambar.byte)}".takeIf { a.gambar.n > 0 },
                    "poster dan thumbnail ${teksUkuran(a.tampilan.byte)}",
                ).joinToString(" · "))
            }
            if (a.urutan == null) Keterangan("Kunci akun ini tidak ada di Config, jadi hanya bisa dilihat.")
        }
    }
    if (ia.gagal > 0) Keterangan("${ia.gagal} item belum terbaca, angkanya bisa kurang. Ketuk hitung ulang nanti.")
}

@Composable
private fun DiLuarKatalog(ia: RincianIa) {
    val lepas = ia.jumlah("lepas")
    val sementara = ia.jumlah("sementara")
    if (lepas.n == 0 && sementara.n == 0) return
    JudulBagian("Tidak tampil di ReelOFF")
    Kartu {
        if (lepas.n > 0) {
            var buka by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { buka = !buka }.heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${lepas.n} file tanpa media", style = MaterialTheme.typography.titleSmall)
                    Keterangan("Ada di Archive tetapi tidak di ReelOFF: media yang sudah dihapus, atau job yang belum selesai.")
                }
                Text(teksUkuran(lepas.byte), style = MaterialTheme.typography.titleSmall)
            }
            if (buka) ia.lepas.take(20).forEach { Keterangan("${it.item}/${it.file} · ${teksUkuran(it.byte)}") }
            if (buka && lepas.n > 20) Keterangan("dan ${lepas.n - 20} file lain")
        }
        if (sementara.n > 0) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${sementara.n} potongan upload", style = MaterialTheme.typography.titleSmall)
                Keterangan("Berkas kerja Archive dari upload besar, bukan kiriman kita. Tidak mengganggu media.")
            }
            Text(teksUkuran(sementara.byte), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Batang terbagi. [penuh] = nilai yang memenuhi lebar layar. */
@Composable
private fun Batang(isi: List<Pair<Color, Long>>, penuh: Long, tebal: Int) {
    if (penuh <= 0) return
    val ada = isi.filter { it.second > 0 }
    Row(Modifier.fillMaxWidth().height(tebal.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        ada.forEach { (w, b) -> Box(Modifier.weight(maxOf(b.toFloat() / penuh, 0.004f)).fillMaxHeight().background(w)) }
        val sisa = 1f - ada.sumOf { it.second }.toFloat() / penuh
        if (sisa > 0.001f) Spacer(Modifier.weight(sisa))
    }
}

@Composable
private fun BarisJenis(nama: String, warna: Color, p: Porsi, total: Long, tambahan: String?) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(warna, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(nama, style = MaterialTheme.typography.titleSmall)
            Keterangan(listOfNotNull("${p.n} file", tambahan?.takeIf { p.n > 0 }).joinToString(" · "))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(teksUkuran(p.byte), style = MaterialTheme.typography.titleSmall)
            Keterangan(teksPersen(p.byte, total))
        }
    }

@Composable
private fun BarisBatang(b: BarisBagi, terbesar: Long) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(b.nama, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${b.porsi.n} media · ${teksUkuran(b.porsi.byte)}", style = MaterialTheme.typography.bodyMedium)
    }
    Batang(listOf(MaterialTheme.colorScheme.primary to b.porsi.byte), terbesar, 6)
}

fun teksPersen(byte: Long, total: Long): String {
    if (total <= 0 || byte <= 0) return "0%"
    val p = byte * 100.0 / total
    return if (p < 0.1) "kurang dari 0,1%" else String.format(Locale.forLanguageTag("id"), if (p < 10) "%.1f%%" else "%.0f%%", p)
}
