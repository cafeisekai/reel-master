package io.github.cafeisekai.reelmaster.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.remoter.GulirSaatMenyeret
import io.github.cafeisekai.reelmaster.remoter.Pegangan
import io.github.cafeisekai.reelmaster.remoter.Penyeret
import io.github.cafeisekai.reelmaster.remoter.barisSeret
import io.github.cafeisekai.reelmaster.remoter.pindahkan
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.LayarReel

/** Mengubah urutan isi playlist yang sudah ada di Media. Nama dan nomor barunya dihitung server. */
@Composable
internal fun UrutPlaylist(vm: MediaVm, seri: String) {
    val p = vm.playlist[seri]
    if (p == null) { // dihapus atau dikosongkan dari tempat lain
        LaunchedEffect(Unit) { vm.tempat = Tempat.Daftar }
        return
    }
    val asli = p.media.map { it.id }
    var urutan by rememberSaveable(asli) { mutableStateOf(asli) }
    var nomorUntuk by remember { mutableStateOf<String?>(null) }
    var yakin by remember { mutableStateOf(false) }
    val berubah = urutan != asli
    val terlaluBanyak = asli.size > MAKS_ID
    fun keluar() { if (berubah) yakin = true else vm.tempat = Tempat.Daftar }
    BackHandler { keluar() }

    val gulir = rememberLazyListState()
    val penyeret = remember(asli) {
        Penyeret(gulir, { _, ke -> ke.startsWith("u:") }, { a, b -> urutan = pindahkan(urutan, a.removePrefix("u:"), b.removePrefix("u:")) }, {})
    }
    GulirSaatMenyeret(penyeret, with(LocalDensity.current) { 72.dp.toPx() })

    LayarReel(
        "Urutkan playlist", keterangan = "${p.judul} · ${asli.size} media", saatKembali = ::keluar,
        aksi = { TextButton({ vm.urutkanPlaylist(seri, urutan) }, enabled = berubah && !vm.sibuk && !terlaluBanyak) { Text(if (vm.sibuk) "Menyimpan…" else "Simpan") } },
        bawahJudul = { Box(Modifier.fillMaxWidth().heightIn(min = 4.dp).padding(horizontal = 32.dp)) { if (vm.sibuk) LinearProgressIndicator(Modifier.fillMaxWidth()) } },
    ) { sela ->
        LazyColumn(Modifier.fillMaxSize(), gulir, PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = sela.calculateBottomPadding() + 88.dp)) {
            item("atas") {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Text(
                        if (terlaluBanyak) "Playlist lebih dari 1.000 media belum bisa diurutkan dari sini."
                        else "Seret pegangannya, atau ketuk baris untuk memindahkannya ke nomor tertentu. Nomor di namanya ikut menyesuaikan.",
                        Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip({ urutan = p.media.sortedWith(urutNamaMedia).map { it.id } }, { Text("Nama A ke Z") })
                        AssistChip({ urutan = p.media.sortedBy { it.dibuat }.map { it.id } }, { Text("Terlama dulu") })
                        AssistChip({ urutan = urutan.reversed() }, { Text("Balik") })
                        if (berubah) AssistChip({ urutan = asli }, { Text("Kembalikan") })
                    }
                }
            }
            itemsIndexed(urutan, key = { _, id -> "u:$id" }) { i, id ->
                val m = vm.db.media[id] ?: return@itemsIndexed
                Row(barisSeret(penyeret, "u:$id").fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { nomorUntuk = id }.padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("${i + 1}", Modifier.widthIn(min = 28.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))) {
                            GambarKecil(vm.db.alamatKecil(m), if (m.video) R.drawable.lucide_film else R.drawable.lucide_image, Modifier.fillMaxSize())
                        }
                        Text(m.nama, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                    }
                    Pegangan(penyeret, "u:$id", "Seret ${m.nama}")
                }
            }
        }
    }

    nomorUntuk?.let { id ->
        DialogTeks(
            "Pindah ke nomor berapa?", awal = "${urutan.indexOf(id) + 1}", label = "Nomor 1 sampai ${urutan.size}", tombol = "Pindahkan",
            periksa = { if (it.trim().toIntOrNull() in 1..urutan.size) null else "Isi angka 1 sampai ${urutan.size}" }, saatTutup = { nomorUntuk = null },
        ) {
            urutan = pindahkan(urutan, id, urutan[it.trim().toInt() - 1])
            nomorUntuk = null
        }
    }
    if (yakin) DialogYakin("Buang urutan baru?", "Urutan yang kamu ubah belum disimpan.", "Buang", bahaya = true, saatTutup = { yakin = false }) {
        yakin = false
        vm.tempat = Tempat.Daftar
    }
}
