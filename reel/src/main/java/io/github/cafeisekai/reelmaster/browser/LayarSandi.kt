package io.github.cafeisekai.reelmaster.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.pengaturan.PintuSidik
import io.github.cafeisekai.reelmaster.remoter.Keterangan
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.LayarReel
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import io.github.cafeisekai.reelmaster.ui.TombolIkon

private fun String.atauTanpaNama() = ifBlank { "Tanpa nama pengguna" }

/** Daftar sandi tersimpan. Isinya baru tampil setelah sidik jari atau sandi layar, bila HP punya. */
@Composable
internal fun LayarManajerSandi(saatTutup: () -> Unit) {
    val konteks = LocalContext.current
    val activity = LocalActivity.current
    var terbuka by remember { mutableStateOf(!PintuSidik.tersedia(konteks)) }
    var alasan by remember { mutableStateOf<String?>(null) }
    var ubah by remember { mutableStateOf<SandiWeb?>(null) }
    var cari by remember { mutableStateOf("") }
    fun minta() {
        alasan = null
        activity?.let { a -> PintuSidik.minta(a, "Buka Manajer Sandi") { gagal -> if (gagal == null) terbuka = true else alasan = gagal } }
    }
    BackHandler(onBack = saatTutup)
    LaunchedEffect(Unit) { if (!terbuka) minta() }
    val semua = SimpananSandi.semua
    LayarReel(
        "Manajer Sandi", saatKembali = saatTutup, keterangan = if (terbuka && semua.isNotEmpty()) "${semua.size} sandi" else null,
        aksi = { if (terbuka) TombolIkon(R.drawable.lucide_plus, "Tambah sandi") { ubah = SandiWeb("", KeadaanBrowser.aktif?.url?.let(::asalDari).orEmpty(), "", "") } },
    ) { sela ->
        if (!terbuka) {
            alasan?.let { Kosong(R.drawable.lucide_fingerprint, "Manajer Sandi terkunci", it.ifEmpty { "Buka dengan sidik jari atau sandi layar HP." }, Modifier.padding(sela), "Buka", ::minta) }
            return@LayarReel
        }
        if (semua.isEmpty() && SimpananSandi.jangan.isEmpty()) {
            Kosong(
                R.drawable.lucide_key_round, "Belum ada sandi", "Masuk ke sebuah situs di browser ini, lalu ketuk Simpan saat ditanya. Bisa juga ditambah sendiri.",
                Modifier.padding(sela), "Tambah sandi", { ubah = SandiWeb("", "", "", "") },
            )
            return@LayarReel
        }
        KolomGulir(sela) {
            if (semua.size > 6) OutlinedTextField(cari, { cari = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Cari situs atau nama pengguna") }, leadingIcon = { Ikon(R.drawable.lucide_search, null) })
            val tampil = semua.filter { cari.isBlank() || cari.trim().let { c -> it.asal.contains(c, true) || it.nama.contains(c, true) } }
            SusunanKartu {
                tampil.forEachIndexed { i, s -> BarisKartu(situs(s.asal), i, tampil.size, keterangan = s.nama.atauTanpaNama(), ikon = R.drawable.lucide_key_round, barisJudul = 1) { ubah = s } }
            }
            if (tampil.isEmpty() && semua.isNotEmpty()) Keterangan("Tidak ada yang cocok.")
            val jangan = SimpananSandi.jangan.sorted()
            if (jangan.isNotEmpty()) {
                JudulBagian("Tidak ditanya lagi")
                SusunanKartu {
                    jangan.forEachIndexed { i, a ->
                        BarisKartu(situs(a), i, jangan.size, ikon = R.drawable.lucide_globe, barisJudul = 1, belakang = { TombolIkon(R.drawable.lucide_x, "Tanya lagi di ${situs(a)}") { SimpananSandi.aturJangan(a, false) } }) {}
                    }
                }
            }
            Keterangan("Tersimpan terenkripsi di HP ini saja, tidak dikirim ke VPS. Ikut hilang bila aplikasi dihapus.")
        }
    }
    ubah?.let { LembarSandi(it) { ubah = null } }
}

@Composable
private fun LembarSandi(s: SandiWeb, saatTutup: () -> Unit) {
    val konteks = LocalContext.current
    var alamat by remember { mutableStateOf(s.asal) }
    var nama by remember { mutableStateOf(s.nama) }
    var sandi by remember { mutableStateOf(s.sandi) }
    var salah by remember { mutableStateOf(false) }
    var hapus by remember { mutableStateOf(false) }
    val baru = s.id.isEmpty()
    Lembar(if (baru) "Tambah sandi" else situs(s.asal), saatTutup) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                alamat, { alamat = it; salah = false }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Situs") }, placeholder = { Text("contoh.com") }, isError = salah,
                supportingText = if (salah) ({ Text("Tulis alamat situsnya, misalnya contoh.com") }) else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            )
            OutlinedTextField(
                nama, { nama = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nama pengguna atau email") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                trailingIcon = if (nama.isEmpty()) null else ({ TombolIkon(R.drawable.lucide_copy, "Salin nama pengguna") { salinRahasia(konteks, nama, false) } }),
            )
            IsianSandi(sandi, { sandi = it }, saatSalin = { salinRahasia(konteks, sandi, true) })
            TextButton({ sandi = sandiAcak() }) { Text("Buat sandi acak") }
            Button({
                val a = asalDari(alamat)
                if (a == null) salah = true else {
                    SimpananSandi.simpan(s.copy(asal = a, nama = nama.trim(), sandi = sandi, aksi = s.aksi.takeIf { a == s.asal }, realm = s.realm.takeIf { a == s.asal }))
                    saatTutup()
                }
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = sandi.isNotEmpty() && alamat.isNotBlank()) { Text("Simpan") }
            if (!baru) OutlinedButton({ hapus = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Hapus sandi ini") }
        }
    }
    if (hapus) DialogYakin("Hapus sandi ini?", "${situs(s.asal)}, ${s.nama.atauTanpaNama()}. Sandi yang dihapus tidak bisa dikembalikan. Akunmu di situsnya tidak berubah.", "Hapus", bahaya = true, saatTutup = { hapus = false }) {
        SimpananSandi.hapus(s.id)
        saatTutup()
    }
}

@Composable
private fun IsianSandi(sandi: String, saatUbah: (String) -> Unit, saatSalin: (() -> Unit)? = null) {
    var lihat by remember { mutableStateOf(false) }
    OutlinedTextField(
        sandi, saatUbah, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Sandi") },
        visualTransformation = if (lihat) VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            Row {
                TombolIkon(if (lihat) R.drawable.lucide_eye_off else R.drawable.lucide_eye, if (lihat) "Sembunyikan sandi" else "Lihat sandi") { lihat = !lihat }
                if (saatSalin != null) TombolIkon(R.drawable.lucide_copy, "Salin sandi", aktif = sandi.isNotEmpty(), saatKlik = saatSalin)
            }
        },
    )
}

/** Sandi ditandai rahasia, jadi Android tidak memperlihatkannya di pratinjau salinan. */
private fun salinRahasia(konteks: Context, teks: String, rahasia: Boolean) {
    val isi = ClipData.newPlainText(if (rahasia) "sandi" else "nama pengguna", teks)
    if (rahasia) isi.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    konteks.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(isi)
}

/** Setelah masuk akun: simpan atau perbarui. */
@Composable
internal fun LembarTawaranSandi(t: TawaranSandi) {
    val k = KeadaanBrowser
    var nama by remember(t) { mutableStateOf(t.baru.nama) }
    var sandi by remember(t) { mutableStateOf(t.baru.sandi) }
    val tutup = { k.tawaranSandi = null }
    Lembar(if (t.lama == null) "Simpan sandi untuk ${situs(t.baru.asal)}?" else "Perbarui sandi untuk ${situs(t.baru.asal)}?", tutup) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(nama, { nama = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nama pengguna atau email") })
            IsianSandi(sandi, { sandi = it })
            Button({
                SimpananSandi.simpan(t.baru.copy(nama = nama.trim(), sandi = sandi))
                tutup()
                k.beriTahu(if (t.lama == null) "Sandi disimpan" else "Sandi diperbarui")
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = sandi.isNotEmpty()) { Text(if (t.lama == null) "Simpan" else "Perbarui") }
            OutlinedButton(tutup, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Jangan sekarang") }
            if (t.lama == null) TextButton({ SimpananSandi.aturJangan(t.baru.asal, true); tutup() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Jangan tanya lagi di situs ini") }
        }
    }
}

/** Akun tersimpan untuk formulir yang sedang diisi; satu ketukan mengisinya. */
@Composable
internal fun BilahSandi(p: PilihanSandi) = Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(Modifier.padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Ikon(R.drawable.lucide_key_round, "Sandi tersimpan", warna = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(p.akun) { i, s -> AssistChip({ p.isikan(i) }, { Text(s.nama.atauTanpaNama(), maxLines = 1, overflow = TextOverflow.Ellipsis) }) }
        }
        TombolIkon(R.drawable.lucide_x, "Jangan isi sandi") { p.batal() }
    }
}
