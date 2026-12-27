package io.github.cafeisekai.reelmaster.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.DialogTeks
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksDurasi
import io.github.cafeisekai.reelmaster.ui.teksTanggal
import io.github.cafeisekai.reelmaster.ui.teksUkuran

/** Semua dialog dan lembar Media. */
@Composable
fun JendelaMedia(vm: MediaVm) {
    val db = vm.db
    val galat = vm.galat
    fun akhiran() = galat?.let { "\n\n$it" }.orEmpty()
    when (val j = vm.jendela) {
        null -> {}
        Jendela.Saringan -> LembarSaringan(vm)
        Jendela.FolderBaru -> DialogTeks(
            "Folder baru", tombol = "Buat", galat = galat, sibuk = vm.sibuk, periksa = ::periksaNama, saatTutup = vm::tutup,
        ) { vm.folderBaru(it) }
        is Jendela.NamaSatu -> db.media[j.id]?.let { m ->
            val ext = ekstensiNama(m)
            DialogTeks(
                "Ganti nama", awal = m.nama.removeSuffix(ext), label = if (ext.isEmpty()) "Nama" else "Nama ($ext tetap)",
                galat = galat, sibuk = vm.sibuk, periksa = { bentrokNama(db, m.id, it.trim() + ext) }, saatTutup = vm::tutup,
            ) { vm.gantiNama(m.id, it + ext) }
        }
        is Jendela.NamaBanyak -> LembarNama(vm, j.ids)
        is Jendela.LabelMedia -> LembarLabel(vm, j.ids)
        is Jendela.MenuPlaylist -> LembarMenuPlaylist(vm, j.ids)
        is Jendela.PilihPlaylist -> LembarPilihPlaylist(vm, j.ids)
        is Jendela.TambahPlaylist -> LembarTambahPlaylist(vm, j)
        is Jendela.KeluarPlaylist -> DialogYakin(
            "Keluarkan ${j.ids.size} media dari playlist?",
            "Namanya tidak berubah dan medianya tetap ada. Nomor part lain tidak diubah." + akhiran(),
            "Keluarkan", sibuk = vm.sibuk, saatTutup = vm::tutup,
        ) { vm.keluarkanPlaylist(j.ids) }
        Jendela.DaftarPlaylist -> LembarPlaylist(vm, "Urutkan playlist") { vm.urutkan(it) }
        Jendela.TempelKe -> vm.potongan?.let { p -> LembarTujuan(vm, p) }
        is Jendela.Hapus -> DialogYakin(
            "Hapus ${j.ids.size} media?",
            "Media hilang dari ReelOFF dan tidak bisa dikembalikan dari aplikasi. File di Internet Archive tidak ikut terhapus." + akhiran(),
            "Hapus", bahaya = true, sibuk = vm.sibuk, saatTutup = vm::tutup,
        ) { vm.hapus(j.ids) }
        is Jendela.Info -> db.media[j.id]?.let { LembarInfo(vm, it) }
        is Jendela.MenuFolder -> db.folder[j.id]?.let { LembarFolder(vm, it) }
        is Jendela.NamaFolder -> db.folder[j.id]?.let { f ->
            DialogTeks(
                "Ganti nama folder", awal = f.nama, galat = galat, sibuk = vm.sibuk, periksa = ::periksaNama, saatTutup = vm::tutup,
            ) { vm.gantiNamaFolder(f.id, it) }
        }
        is Jendela.HapusFolder -> db.folder[j.id]?.let { f ->
            DialogYakin(
                "Hapus folder?", "Folder \"${f.nama}\" dihapus." + akhiran(), "Hapus", bahaya = true, sibuk = vm.sibuk, saatTutup = vm::tutup,
            ) { vm.hapusFolder(f.id) }
        }
        else -> JendelaKreator(vm, j)
    }
}

/** Galat lalu tombol utama di dasar lembar. */
@Composable
private fun KakiLembar(vm: MediaVm, tombol: String, aktif: Boolean, peringatan: String? = null, saatKlik: () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        (vm.galat ?: peringatan)?.let {
            Text(it, Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = saatKlik, enabled = aktif && !vm.sibuk, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (vm.sibuk) "Tunggu…" else tombol)
        }
    }

@Composable
private fun <T> Pilihan(isi: List<Pair<T, String>>, dipilih: (T) -> Boolean, saatKlik: (T) -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((nilai, teks) in isi) FilterChip(
            selected = dipilih(nilai), onClick = { saatKlik(nilai) }, label = { Text(teks) }, modifier = Modifier.heightIn(min = 40.dp),
            leadingIcon = if (dipilih(nilai)) ({ Ikon(R.drawable.lucide_check, null, Modifier.size(18.dp)) }) else null,
        )
    }

private fun <T> Set<T>.balik(x: T) = if (x in this) this - x else this + x

@Composable
private fun LembarSaringan(vm: MediaVm) = Lembar(null, vm::tutup) {
    val db = vm.db
    var cari by rememberSaveable { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Urutkan dan saring", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        TextButton(
            onClick = {
                vm.saring = Saring()
                vm.dariKreator = false
                vm.urut = Urut.NAMA
                vm.naik = true
                cari = ""
            },
            Modifier.heightIn(min = 48.dp),
        ) { Text("Atur ulang") }
    }
    LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
        item {
            JudulBagian("Urutan")
            Pilihan(Urut.entries.map { it to it.judul }, { it == vm.urut }) {
                if (vm.urut != it) {
                    vm.urut = it
                    vm.naik = it.naikBawaan
                }
            }
            JudulBagian("Arah")
            val arah = when (vm.urut) {
                Urut.NAMA -> "A ke Z" to "Z ke A"
                Urut.TANGGAL -> "Terlama dulu" to "Terbaru dulu"
                Urut.UKURAN -> "Terkecil dulu" to "Terbesar dulu"
                Urut.DURASI -> "Terpendek dulu" to "Terpanjang dulu"
            }
            Pilihan(listOf(true to arah.first, false to arah.second), { it == vm.naik }) { vm.naik = it }
            JudulBagian("Jenis")
            Pilihan(listOf("video" to "Video", "image" to "Gambar"), { it in vm.saring.jenis }) { vm.saring = vm.saring.copy(jenis = vm.saring.jenis.balik(it)) }
            JudulBagian("Dimensi")
            Pilihan(listOf("2D", "3D", "Real").map { it to it }, { it in vm.saring.dim }) { vm.saring = vm.saring.copy(dim = vm.saring.dim.balik(it)) }
            JudulBagian("Tampilan")
            Pilihan(listOf(false to "Daftar", true to "Kisi"), { it == vm.kisi }) { vm.gantiKisi(it) }
            JudulBagian("Label")
            Text(
                "Media harus punya semua label yang dipilih. Dicari di semua folder.", Modifier.padding(start = 4.dp, bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            KotakCari(cari, "Cari label", Modifier) { cari = it }
        }
        val dicari = kunciNama(cari)
        for ((jenis, judul) in JENIS_LABEL) {
            val label = db.label.values.filter { it.jenis == jenis && dicari in kunciNama(it.nama) }.sortedWith { a, b -> bandingAlami(a.nama, b.nama) }
            if (label.isNotEmpty()) item(jenis) {
                JudulBagian(judul)
                Pilihan(label.map { it.id to it.nama }, { it in vm.saring.label }) { vm.saring = vm.saring.copy(label = vm.saring.label.balik(it)) }
            }
        }
    }
}

@Composable
private fun LembarNama(vm: MediaVm, ids: List<String>) = Lembar("Ganti nama ${ids.size} media", vm::tutup) {
    var judul by rememberSaveable { mutableStateOf("") }
    var gaya by rememberSaveable { mutableStateOf(GayaNama.PART) }
    val baris = remember(vm.db, ids, judul, gaya) { pratinjauNama(vm.db, ids, judul, gaya) }
    val terpakai = baris.count { it.terpakai }
    val isi = judul.isNotBlank()
    val salah = when {
        ids.size > MAKS_ID -> "Sekali ganti paling banyak 1.000 media. Kurangi pilihan."
        !isi -> null
        terpakai > 0 -> "$terpakai nama sudah digunakan. Ganti judulnya."
        else -> baris.firstNotNullOfOrNull { periksaNama(it.ke) }
    }
    Column(Modifier.padding(horizontal = 20.dp)) {
        OutlinedTextField(judul, { judul = it }, Modifier.fillMaxWidth(), label = { Text("Judul playlist") }, singleLine = true)
        Pilihan(GayaNama.entries.map { it to "Judul${it.contoh}" }, { it == gaya }) { gaya = it }
        KetTampil(remember(vm.db, ids) { ids.mapNotNull { vm.db.media[it] } })
    }
    LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
        itemsIndexed(baris, key = { _, b -> b.id }) { _, b ->
            BarisNamaBaru(b.dari, if (isi) b.ke else null, isi && b.terpakai)
        }
    }
    KakiLembar(vm, "Ganti nama", isi && salah == null, salah) { vm.gantiNamaBanyak(ids, judul, gaya) }
}

/** Hasil akhirnya di ReelOFF: album atau Daftar Putar. */
@Composable
private fun KetTampil(media: List<Media>, modifier: Modifier = Modifier) = Row(modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Ikon(ikonPlaylist(tampilAlbum(media)), null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    Text(teksTampil(media), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

fun ikonPlaylist(album: Boolean) = if (album) R.drawable.lucide_images else R.drawable.lucide_list

@Composable
private fun LembarMenuPlaylist(vm: MediaVm, ids: List<String>) = Lembar("Playlist", vm::tutup) {
    val anggota = ids.filter { vm.db.media[it]?.dalamPlaylist == true }
    val seri = anggota.mapNotNull { vm.db.media[it]?.seri }.distinct()
    Menu(
        listOfNotNull(
            seri.singleOrNull()?.let { s -> Triple(R.drawable.lucide_layout_list, "Urutkan isi ${vm.playlist[s]?.judul.orEmpty()}") { vm.urutkan(s) } },
            Triple(R.drawable.lucide_list_plus, "Tambahkan ke playlist") { vm.buka(Jendela.PilihPlaylist(ids)) },
            Triple(R.drawable.lucide_circle_minus, "Keluarkan dari playlist (${anggota.size} media)") { vm.buka(Jendela.KeluarPlaylist(anggota)) },
        )
    )
}

@Composable
private fun LembarPilihPlaylist(vm: MediaVm, ids: List<String>) = LembarPlaylist(
    vm, "Tambahkan ${ids.size} media ke", if (ids.size > MAKS_ID) "Sekali tambah paling banyak 1.000 media. Kurangi pilihan." else null,
) { vm.siapTambahPlaylist(ids, it) }

@Composable
private fun LembarPlaylist(vm: MediaVm, judul: String, salah: String? = null, saatPilih: (String) -> Unit) = Lembar(judul, vm::tutup) {
    var cari by rememberSaveable { mutableStateOf("") }
    val semua = vm.playlist
    if (semua.isEmpty()) {
        Text(
            "Belum ada playlist. Untuk membuatnya, pilih beberapa media lalu tekan Ganti nama.",
            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        )
        return@Lembar
    }
    val tampil = remember(semua, cari) {
        val dicari = kunciNama(cari)
        semua.values.filter { dicari in kunciNama(it.judul) }.sortedWith { a, b -> bandingAlami(a.judul, b.judul) }
    }
    if (salah != null) Text(salah, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error)
    KotakCari(cari, "Cari playlist", Modifier.padding(horizontal = 20.dp)) { cari = it }
    LazyColumn(
        Modifier.weight(1f, fill = false), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(tampil, key = { _, p -> p.id }) { i, p ->
            BarisKartu(
                p.judul, i, tampil.size, keterangan = "${if (p.album) "Album" else "Daftar Putar"} · ${p.media.size} media",
                ikon = ikonPlaylist(p.album), aktif = salah == null,
            ) { saatPilih(p.id) }
        }
    }
}

@Composable
private fun LembarTambahPlaylist(vm: MediaVm, j: Jendela.TambahPlaylist) {
    val tujuan = vm.playlist[j.seri]
    Lembar("Tambahkan ke ${tujuan?.judul.orEmpty()}", vm::tutup) {
        val baru = j.ids.mapNotNull { vm.db.media[it] }
        val pindahan = baru.count { it.dalamPlaylist }
        val hasil = j.hasil
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (j.dilewati > 0) Text("${j.dilewati} media sudah ada di playlist ini, dilewati.", Modifier.padding(bottom = 4.dp))
            if (pindahan > 0) Text("$pindahan media dipindahkan dari playlist lain.", Modifier.padding(bottom = 4.dp))
            if (baru.isNotEmpty()) KetTampil(tujuan?.media.orEmpty() + baru)
        }
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            if (hasil == null && vm.galat == null && baru.isNotEmpty()) item { Text("Menyiapkan pratinjau nama…", Modifier.padding(vertical = 6.dp)) }
            itemsIndexed(hasil?.baris.orEmpty(), key = { _, b -> b.first }) { _, (id, nama) -> BarisNamaBaru(vm.db.media[id]?.nama.orEmpty(), nama, kunciNama(nama) in hasil!!.bentrok) }
        }
        val bentrok = hasil?.baris.orEmpty().count { kunciNama(it.second) in hasil!!.bentrok }
        KakiLembar(
            vm, "Tambahkan ${j.ids.size} media", hasil != null && bentrok == 0,
            if (bentrok > 0) "$bentrok nama sudah digunakan media lain. Ganti nama media itu dulu." else null,
        ) { vm.tambahPlaylist(j.ids, j.seri) }
    }
}

@Composable
private fun BarisNamaBaru(dari: String, ke: String?, terpakai: Boolean) = Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    Text(
        dari, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    Text(
        if (ke == null) "→ …" else "→ $ke" + if (terpakai) " (sudah dipakai)" else "",
        color = if (terpakai) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun LembarLabel(vm: MediaVm, ids: List<String>) = Lembar("Label ${ids.size} media", vm::tutup) {
    // Keadaan awal dibekukan saat lembar dibuka, supaya sinkron di belakang tidak mengubah centang.
    val awal = remember(ids) { barisLabel(vm.db, ids) }
    val baru = remember(ids) { mutableStateMapOf<String, BarisLabel>() }
    val dipilih = remember(ids) { mutableStateMapOf<String, Keadaan>() }
    var cari by rememberSaveable { mutableStateOf("") }
    val semua = awal + baru.values
    val ubah = perubahanLabel(semua, dipilih)

    KotakCari(cari, "Cari label", Modifier.padding(horizontal = 20.dp)) { cari = it }
    LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
        for ((jenis, judul) in JENIS_LABEL) item(jenis) {
            var draf by rememberSaveable { mutableStateOf("") }
            fun tambah() {
                if (periksaNama(draf) != null) return
                val kunci = kunciLabel(jenis, draf)
                if (semua.none { it.kunci == kunci }) baru[kunci] = BarisLabel(jenis, draf.trim(), Keadaan.TIDAK)
                dipilih[kunci] = Keadaan.SEMUA
                draf = ""
                cari = ""
            }
            JudulBagian(judul)
            OutlinedTextField(
                draf, { draf = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true,
                label = { Text("Cari atau tambah ${judul.lowercase()}") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { tambah() }),
                trailingIcon = { TombolIkon(R.drawable.lucide_plus, "Tambah ${judul.lowercase()}", aktif = draf.isNotBlank()) { tambah() } },
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (b in semua.filter { it.jenis == jenis && cocokLabel(it.nama, cari) && cocokLabel(it.nama, draf) }) {
                    val k = dipilih[b.kunci] ?: b.awal
                    FilterChip(
                        selected = k == Keadaan.SEMUA, onClick = { dipilih[b.kunci] = keadaanBerikut(k, b.awal) },
                        modifier = Modifier.heightIn(min = 40.dp),
                        label = { Text(if (k == Keadaan.SEBAGIAN) "${b.nama} · sebagian" else b.nama) },
                        leadingIcon = {
                            Ikon(
                                when (k) {
                                    Keadaan.SEMUA -> R.drawable.lucide_square_check
                                    Keadaan.SEBAGIAN -> R.drawable.lucide_square_minus
                                    Keadaan.TIDAK -> R.drawable.lucide_square
                                },
                                when (k) {
                                    Keadaan.SEMUA -> "Semua media"
                                    Keadaan.SEBAGIAN -> "Sebagian media"
                                    Keadaan.TIDAK -> "Tidak dipakai"
                                },
                                Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
        }
    }
    KakiLembar(vm, if (ubah.jumlah == 0) "Belum ada perubahan" else "Simpan ${ubah.jumlah} perubahan", ubah.jumlah > 0) { vm.ubahLabel(ids, ubah) }
}

@Composable
private fun LembarTujuan(vm: MediaVm, p: Guntingan) = Lembar("Tempel ${p.teks} ke", vm::tutup) {
    val tujuan = remember(vm.db, p) { pohonFolder(vm.db, p.folder.toSet()) }
    vm.galat?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error) }
    LazyColumn(
        Modifier.weight(1f, fill = false), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(tujuan, key = { _, t -> "t:${t.id}" }) { i, t ->
            BarisKartu(
                t.nama, i, tujuan.size, aktif = !vm.sibuk && periksaTempel(vm.db, p, t.id) == null, keterangan = periksaTempel(vm.db, p, t.id),
                depan = {
                    Row {
                        // Menjorok sesuai kedalaman, paling banyak lima tingkat.
                        Spacer(Modifier.width((minOf(t.dalam, 5) * 16).dp))
                        Ikon(if (t.id.isEmpty()) R.drawable.lucide_house else R.drawable.lucide_folder, null)
                    }
                },
            ) { vm.tempel(t.id) }
        }
    }
}

@Composable
private fun ColumnScope.Menu(isi: List<Triple<Int, String, () -> Unit>>) = SusunanKartu(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
    isi.forEachIndexed { i, (ikon, teks, aksi) -> BarisKartu(teks, i, isi.size, depan = { Ikon(ikon, null) }, saatKlik = aksi) }
}

@Composable
private fun LembarFolder(vm: MediaVm, f: Folder) = Lembar(f.nama, vm::tutup) {
    val berisi = vm.db.media.values.any { it.folder == f.id } || vm.db.folder.values.any { it.induk == f.id }
    Menu(
        listOf(
            Triple(R.drawable.lucide_check_check, "Pilih semua isinya") {
                vm.tutup()
                vm.bukaFolder(f.id)
                vm.pilih = mediaDalam(vm.db, f.id).toSet()
            },
            Triple(R.drawable.lucide_pencil, "Ganti nama") { vm.buka(Jendela.NamaFolder(f.id)) },
            Triple(R.drawable.lucide_scissors, "Potong") { vm.potong(emptyList(), listOf(f.id)) },
            Triple(R.drawable.lucide_trash_2, if (berisi) "Hapus (kosongkan dulu)" else "Hapus") {
                if (berisi) {
                    vm.tutup()
                    vm.tampilkan("Folder belum kosong. Pindahkan atau hapus isinya dulu.")
                } else vm.buka(Jendela.HapusFolder(f.id))
            },
        )
    )
}

@Composable
private fun LembarInfo(vm: MediaVm, m: Media) = Lembar(m.nama, vm::tutup) {
    val db = vm.db
    val baris = buildList {
        add("Jenis" to (if (m.video) "Video" else "Gambar") + " ${m.dim}")
        if (m.lebar > 0) add("Resolusi" to "${m.lebar}×${m.tinggi}")
        if (m.video && m.durasiMs > 0) add("Durasi" to teksDurasi(m.durasiMs))
        if (m.ukuran > 0) add("Ukuran" to teksUkuran(m.ukuran))
        if (m.dibuat > 0) add("Ditambahkan" to teksTanggal(m.dibuat))
        teksPart(m, vm.playlist)?.let { add("Playlist" to it) }
        add("Folder" to (db.folder[m.folder]?.nama ?: "Media ReelOFF"))
        for ((jenis, judul) in JENIS_LABEL) {
            val nama = db.labelDari(m).filter { it.jenis == jenis }.joinToString { it.nama }
            if (nama.isNotEmpty()) add(judul to nama)
        }
    }
    LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
        itemsIndexed(baris) { _, (judul, nilai) ->
            Box(Modifier.padding(vertical = 6.dp)) {
                Column {
                    Text(judul, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(nilai)
                }
            }
        }
    }
}
