package io.github.cafeisekai.reelmaster.media

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.TombolIkon

/** Link file tiap media, satu baris satu link. */
fun linkMedia(db: Db, ids: List<String>): String =
    ids.mapNotNull { db.media[it] }.sortedWith(urutNamaMedia).joinToString("\n") { db.alamatFile(it) }

private fun salinLink(k: Context, vm: MediaVm, ids: List<String>) {
    val teks = linkMedia(vm.db, ids)
    val pesan = try {
        k.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Link media", teks))
        "${ids.size} link disalin"
    } catch (_: RuntimeException) {
        "Link terlalu banyak untuk disalin. Pilih lebih sedikit."
    }
    vm.tampilkan(pesan)
}

private fun bagikanLink(k: Context, vm: MediaVm, ids: List<String>) {
    try {
        val kirim = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, linkMedia(vm.db, ids))
        k.startActivity(Intent.createChooser(kirim, "Bagikan link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: RuntimeException) {
        vm.tampilkan("Tidak bisa membagikan. Pilih lebih sedikit media.")
    }
}

/** Aksi untuk media terpilih (atau yang sedang ditonton). [gelap] untuk penampil layar penuh. */
@Composable
fun BilahAksi(vm: MediaVm, ids: List<String>, modifier: Modifier = Modifier, gelap: Boolean = false) {
    val k = LocalContext.current
    Surface(
        modifier.fillMaxWidth(),
        color = if (gelap) Color.Black.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (gelap) Color.White else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TombolIkon(R.drawable.lucide_pencil, "Ganti nama") {
                vm.buka(if (ids.size == 1) Jendela.NamaSatu(ids[0]) else Jendela.NamaBanyak(ids))
            }
            TombolIkon(R.drawable.lucide_tag, "Atur label") { vm.buka(Jendela.LabelMedia(ids)) }
            TombolIkon(R.drawable.lucide_list_plus, "Playlist") {
                vm.buka(if (ids.any { vm.db.media[it]?.dalamPlaylist == true }) Jendela.MenuPlaylist(ids) else Jendela.PilihPlaylist(ids))
            }
            TombolIkon(R.drawable.lucide_folder_input, "Pindahkan") { vm.buka(Jendela.Pindah(ids)) }
            TombolIkon(R.drawable.lucide_link, "Salin link") { salinLink(k, vm, ids) }
            TombolIkon(R.drawable.lucide_share_2, "Bagikan") { bagikanLink(k, vm, ids) }
            TombolIkon(R.drawable.lucide_trash_2, "Hapus") { vm.buka(Jendela.Hapus(ids)) }
        }
    }
}
