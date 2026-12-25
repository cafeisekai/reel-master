package io.github.cafeisekai.reelmaster.termux

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.TombolIkon

/** Ketuk = perintah diketikkan ke sesi aktif, tanpa Enter. */
@Composable
fun LembarPerintahCepat(p: PengelolaSesi, saatTutup: () -> Unit) {
    val daftar = p.perintahCepat
    // -1 = tambah baru, null = dialog tertutup.
    var ubah by remember { mutableStateOf<Int?>(null) }
    // Lembar disembunyikan selama dialog terbuka, supaya tidak ada dua jendela bertumpuk.
    if (ubah == null) Lembar("Perintah cepat", saatTutup) {
        Text(
            "Perintah hanya diketikkan. Tekan Enter untuk menjalankannya.", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            itemsIndexed(daftar, key = { i, c -> "$i ${c.nama}" }) { i, c ->
                var menu by remember { mutableStateOf(false) }
                BarisKartu(
                    c.nama, i, daftar.size, keterangan = c.perintah,
                    belakang = {
                        Box {
                            TombolIkon(R.drawable.lucide_ellipsis_vertical, "Atur ${c.nama}") { menu = true }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Ubah") }, { menu = false; ubah = i })
                                DropdownMenuItem({ Text("Naikkan") }, { menu = false; p.aturPerintah(daftar.geser(i, -1)) }, enabled = i > 0)
                                DropdownMenuItem({ Text("Turunkan") }, { menu = false; p.aturPerintah(daftar.geser(i, 1)) }, enabled = i < daftar.lastIndex)
                                DropdownMenuItem({ Text("Hapus") }, { menu = false; p.aturPerintah(daftar.filterIndexed { n, _ -> n != i }) })
                            }
                        }
                    },
                ) {
                    p.ketik(c.perintah)
                    saatTutup()
                }
            }
        }
        FilledTonalButton({ ubah = -1 }, Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp)) { Text("Tambah perintah") }
    }
    ubah?.let { i ->
        DialogPerintah(daftar.getOrNull(i), saatTutup = { ubah = null }) { baru ->
            p.aturPerintah(if (i < 0) daftar + baru else daftar.mapIndexed { n, c -> if (n == i) baru else c })
            ubah = null
        }
    }
}

@Composable
private fun DialogPerintah(lama: PerintahCepat?, saatTutup: () -> Unit, saatSimpan: (PerintahCepat) -> Unit) {
    var nama by remember { mutableStateOf(lama?.nama.orEmpty()) }
    var perintah by remember { mutableStateOf(lama?.perintah.orEmpty()) }
    AlertDialog(
        onDismissRequest = saatTutup,
        title = { Text(if (lama == null) "Tambah perintah" else "Ubah perintah") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nama, { nama = it }, Modifier.fillMaxWidth(), label = { Text("Nama") }, singleLine = true)
                OutlinedTextField(
                    perintah, { perintah = it }, Modifier.fillMaxWidth(), label = { Text("Perintah") }, maxLines = 4,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                )
            }
        },
        confirmButton = {
            Button(
                { saatSimpan(PerintahCepat(nama.trim(), tanpaKendali(perintah).trim())) },
                enabled = nama.isNotBlank() && perintah.isNotBlank(),
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(saatTutup) { Text("Batal") } },
    )
}

@Composable
fun LembarTombol(p: PengelolaSesi, saatTutup: () -> Unit) {
    val urutan = p.tombol
    Lembar("Atur baris tombol", saatTutup) {
        LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            itemsIndexed(urutan, key = { _, t -> t.name }) { i, t ->
                BarisKartu(
                    if (t.label == t.ket) t.label else "${t.label}  ${t.ket}", i, urutan.size,
                    keterangan = "Baris ${i / 6 + 1}, ke-${i % 6 + 1}",
                    belakang = {
                        Row {
                            TombolIkon(R.drawable.lucide_arrow_up, "Majukan ${t.ket}", aktif = i > 0) { p.aturTombol(urutan.geser(i, -1)) }
                            TombolIkon(R.drawable.lucide_arrow_down, "Mundurkan ${t.ket}", aktif = i < urutan.lastIndex) { p.aturTombol(urutan.geser(i, 1)) }
                        }
                    },
                ) {}
            }
        }
        TextButton({ p.aturTombol(TombolTambahan.entries) }, Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp)) { Text("Kembalikan urutan bawaan") }
    }
}
