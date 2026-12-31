package io.github.cafeisekai.reelmaster.remoter

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Memuat
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksUkuran

private val TINGGI = Modifier.heightIn(min = 48.dp)

@Composable
internal fun LayarTransfer(antrean: Antrean) {
    LayarPenuh()
    val kembali = { KeadaanRemoter.tampil = Tampil.Daftar }
    var menu by remember { mutableStateOf(false) }
    var batal by remember { mutableStateOf<Job?>(null) }
    BackHandler(onBack = kembali)
    val isi = antrean.transfer
    val kelompok = kelompokkanTransfer(isi.orEmpty())
    val selesai = kelompok[KelompokTransfer.SELESAI].orEmpty().map { it.id }
    LayarReel(
        "Cloud Transfer", saatKembali = kembali, pesan = { SnackbarHost(KeadaanRemoter.pesan) },
        aksi = {
            Box {
                TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu Cloud Transfer") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        { Text("Bersihkan yang selesai" + if (selesai.isEmpty()) "" else " (${selesai.size})") },
                        { menu = false; KeadaanRemoter.sembunyikan(selesai, "transfer") }, enabled = selesai.isNotEmpty(),
                    )
                    DropdownMenuItem({ Text("Akun rclone") }, { menu = false; Reel.kemudi.bukaPengaturan(Halaman.REMOTER) })
                }
            }
        },
        tombolApung = {
            if (!isi.isNullOrEmpty()) FloatingActionButton({ KeadaanRemoter.tampil = Tampil.TambahTransfer }) { Ikon(R.drawable.lucide_plus, "Tambah transfer") }
        },
    ) { sela ->
        when {
            antrean.sambungan == Sambungan.TANPA_KUNCI || antrean.sambungan == Sambungan.KUNCI_SALAH -> Kosong(
                R.drawable.lucide_key_round, "Kunci Admin belum cocok", "Cloud Transfer berjalan di VPS dan butuh kunci Admin.", Modifier.padding(sela), "Periksa kunci Admin",
            ) { Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN) }
            antrean.jobs == null -> if (antrean.sambungan == Sambungan.TERPUTUS) Kosong(
                R.drawable.lucide_wifi_off, "Terputus, menyambung lagi", "VPS belum terjangkau. Periksa internet; dicoba lagi otomatis.", Modifier.padding(sela),
            ) else Memuat()
            isi == null -> Kosong(R.drawable.lucide_server_off, "Mesin VPS perlu diperbarui", "Cloud Transfer butuh mesin terbaru. Jalankan reelctl update di VPS, lalu buka lagi layar ini.", Modifier.padding(sela))
            isi.isEmpty() -> Kosong(
                R.drawable.lucide_cloud_upload, "Belum ada transfer", "Tempel link, pilih akun cloud, dan VPS mengirim filenya apa adanya. Job ReelOFF tidak terganggu.",
                Modifier.padding(sela), "Mulai transfer",
            ) { KeadaanRemoter.tampil = Tampil.TambahTransfer }
            else -> LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp + sela.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (antrean.sambungan != Sambungan.TERSAMBUNG) item("sambungan") { PitaSambungan("Menyambung lagi ke VPS…") }
                for (k in KelompokTransfer.entries) {
                    val baris = kelompok[k] ?: continue
                    item(k.name) { JudulBagian("${k.judul} (${baris.size})") }
                    items(baris, key = { it.id }) { j -> KartuTransfer(j, antrean.laju[j.id]) { batal = j } }
                }
            }
        }
    }
    DialogSandi(isi)
    batal?.let { j ->
        DialogYakin(
            "Batalkan transfer #${j.id}?", "Unduhannya di VPS dibuang. File yang sudah sampai di cloud tidak ikut terhapus.", "Batalkan transfer", bahaya = true, saatTutup = { batal = null },
        ) {
            batal = null
            KeadaanRemoter.perintah("/api/jobs/${j.id}/batal")
        }
    }
}

@Composable
private fun KartuTransfer(job: Job, laju: Long?, saatBatal: () -> Unit) = Bingkai {
    val u = uraikan(job)
    val selesai = job.stage == "selesai"
    val bagian = if (selesai) null else kemajuan(job)
    Text("#${job.id} ${namaTransfer(job)}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(
        u.keadaan, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        color = if (job.status == "gagal") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
    if (bagian != null) {
        LinearProgressIndicator(progress = { bagian }, modifier = Modifier.fillMaxWidth())
        val kecepatan = lajuCatatan(job) ?: laju?.let { "${teksUkuran(it)}/dtk" }
        Text(listOfNotNull("${Math.round(bagian * 100)}%", kecepatan).joinToString(" · "), style = MaterialTheme.typography.labelMedium)
    }
    if (u.catatan.isNotEmpty()) Redup(u.catatan, 6)
    if (!selesai) Redup("Ke ${teksTujuan(job.tujuan.orEmpty())}" + if (job.ekstrak) ", arsip diekstrak" else "", 2)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (u.aksi == Aksi.SANDI) Button({ KeadaanRemoter.buka(job) }, TINGGI) { Text("Isi sandi") }
        for (t in tombolJob(job)) when {
            t.aksi != "batal" -> OutlinedButton({ KeadaanRemoter.perintah("/api/jobs/${job.id}/${t.aksi}") }, TINGGI) { Text(t.label) }
            selesai -> TextButton({ KeadaanRemoter.perintah("/api/jobs/${job.id}/batal") }, TINGGI) { Text("Hapus dari daftar") }
            else -> TextButton(saatBatal, TINGGI) { Text(t.label, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun LayarTambahTransfer(k: KeadaanTransfer) {
    LayarPenuh()
    val izin = mintaIzinNotifikasi()
    BackHandler(onBack = k::tutup)
    val link = uraikanLink(k.sumber.teks)
    LayarReel("Transfer baru", saatKembali = k::tutup, pesan = { SnackbarHost(KeadaanRemoter.pesan) }) { sela ->
        KolomGulir(sela) {
            OutlinedTextField(
                k.sumber.teks, { k.sumber.teks = it; k.galat = null }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 10, label = { Text("Link, satu per baris") },
                supportingText = { Text(if (link.isEmpty()) "Belum ada link" else "${link.size} link") },
            )
            val kuki = k.dariBrowser.count { it.link in link && it.kuki.isNotEmpty() }
            if (kuki > 0) Keterangan("Cookie dari browser ikut dipakai untuk $kuki link, lalu dihapus setelah diunduh.")
            OutlinedButton({ KeadaanRemoter.tampil = Tampil.SumberCloud }, Modifier.fillMaxWidth().then(TINGGI)) { Text("Ambil dari cloud lain") }

            JudulBagian("Kirim ke")
            BarisKartu(
                k.tujuan?.let(::teksTujuan) ?: "Pilih akun dan folder", 0, 1, keterangan = if (k.tujuan == null) "Akun yang tersimpan di Config rclone" else "Ketuk untuk mengganti",
                ikon = R.drawable.lucide_folder_input, barisJudul = 3,
            ) { KeadaanRemoter.tampil = Tampil.TujuanTransfer }

            JudulBagian("Arsip")
            BarisSaklar("Ekstrak sebelum dikirim", k.ekstrak, 0, 1, keterangan = "Untuk RAR, ZIP, dan 7z") { k.ekstrak = it }
            if (k.ekstrak) {
                OutlinedTextField(
                    k.sandi, { k.sandi = it; k.galat = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Sandi arsip (kosongkan bila tidak ada)") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Keterangan("Isi tiap arsip masuk ke folder bernama arsipnya, dan arsipnya sendiri tidak dikirim. Arsip di dalam arsip tetap utuh. Butuh ruang VPS sekitar 2 kali ukuran arsip atau lebih.")
            }
            Keterangan(if (k.ekstrak) "Nama file tetap dan tanpa encode. Salinan di VPS dihapus setelah hasilnya cocok." else "File dikirim apa adanya: nama tetap, arsip tidak dibuka, dan tanpa encode. Salinan di VPS dihapus setelah hasilnya cocok.")

            k.galat?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TombolKunci(k.galat)
            Button({ izin(); k.kirim() }, Modifier.fillMaxWidth().then(TINGGI), enabled = !k.sibuk && link.isNotEmpty() && k.tujuan != null) {
                Text(if (k.sibuk) "Mengirim…" else "Mulai transfer")
            }
        }
    }
}

/** Akun, lalu folder di dalamnya. */
@Composable
internal fun LayarTujuan(t: KeadaanTransfer) {
    LayarPenuh()
    val k = t.telusur
    val selesai = { KeadaanRemoter.tampil = Tampil.TambahTransfer }
    val kembali = { if (!k.naik()) selesai() }
    var folderBaru by remember { mutableStateOf(false) }
    BackHandler(onBack = kembali)
    LaunchedEffect(k.cobaRclone) { if (k.remotes == null || k.cobaRclone > 0) k.muatRemote() }
    LaunchedEffect(k.remote, k.jalur, k.cobaRclone) { k.telusuri() }
    val remote = k.remote
    LayarReel(
        remote ?: "Pilih akun cloud", saatKembali = kembali, keterangan = if (remote == null) null else "/" + k.jalur,
        aksi = { if (remote != null) TombolIkon(R.drawable.lucide_folder_plus, "Folder baru") { folderBaru = true } },
    ) { sela ->
        Column(Modifier.fillMaxSize().padding(sela)) {
            val galat = k.galatRclone
            val remotes = k.remotes
            val isi = k.isi
            TombolKunci(galat)
            when {
                galat != null -> Kosong(R.drawable.lucide_triangle_alert, "Gagal memuat", galat, Modifier.weight(1f), "Coba lagi") { k.cobaRclone++ }
                if (remote == null) remotes == null else isi == null -> Memuat(Modifier.weight(1f))
                remote == null && (!k.rcloneAda || remotes!!.isEmpty()) -> Kosong(
                    R.drawable.lucide_server_off, if (k.rcloneAda) "Belum ada akun cloud" else "rclone belum terpasang di VPS",
                    "Tambahkan akunnya di Konfigurasi Remoter, lalu kembali ke sini.", Modifier.weight(1f), "Buka konfigurasi",
                ) { Reel.kemudi.bukaPengaturan(Halaman.REMOTER) }
                else -> LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    if (remote == null) items(remotes!!.size, key = { remotes[it].first }) { i ->
                        BarisKartu(remotes[i].first, i, remotes.size, keterangan = remotes[i].second, ikon = R.drawable.lucide_cloud) { k.masuk(remotes[i].first) }
                    } else {
                        val folder = isi!!.filter { it.folder }
                        items(folder.size, key = { folder[it].nama }) { i -> BarisKartu(folder[i].nama, i, folder.size, ikon = R.drawable.lucide_folder) { k.masukFolder(folder[i].nama) } }
                        item {
                            val berkas = isi.size - folder.size
                            Keterangan(
                                if (isi.isEmpty()) "Folder ini masih kosong." else if (berkas > 0) "$berkas file di folder ini tidak ditampilkan." else "",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }
            if (remote != null) Button({ t.pilihTujuan(k.linkRclone(null)); selesai() }, Modifier.fillMaxWidth().padding(12.dp).then(TINGGI), enabled = galat == null && isi != null) {
                Text(if (k.jalur.isEmpty()) "Kirim ke folder utama" else "Kirim ke ${k.jalur.substringAfterLast('/')}")
            }
        }
    }
    if (folderBaru) DialogTeks(
        "Folder baru", label = "Nama folder", tombol = "Buat", saatTutup = { folderBaru = false },
        periksa = { if ('/' in it || it.trim() in listOf(".", "..")) "Nama folder tidak boleh memuat /" else null },
    ) { nama ->
        folderBaru = false
        k.folderBaru(nama.trim())
    }
}
