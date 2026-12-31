package io.github.cafeisekai.reelmaster.browser

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.remoter.Keterangan
import io.github.cafeisekai.reelmaster.remoter.LayarPenuh
import io.github.cafeisekai.reelmaster.remoter.TombolKunci
import io.github.cafeisekai.reelmaster.ui.BarisKartu
import io.github.cafeisekai.reelmaster.ui.BarisSaklar
import io.github.cafeisekai.reelmaster.ui.DialogYakin
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.IkonBulat
import io.github.cafeisekai.reelmaster.ui.JudulBagian
import io.github.cafeisekai.reelmaster.ui.Kartu
import io.github.cafeisekai.reelmaster.ui.KolomGulir
import io.github.cafeisekai.reelmaster.ui.Kosong
import io.github.cafeisekai.reelmaster.ui.Lembar
import io.github.cafeisekai.reelmaster.ui.SusunanKartu
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import kotlinx.coroutines.delay

/** Browser di dalam Remoter. [saatTutup] = kembali ke antrean; tab tetap terbuka. */
@Composable
internal fun LayarBrowser(saatTutup: () -> Unit) {
    val k = KeadaanBrowser
    LayarPenuh()
    LaunchedEffect(Unit) { k.mulai() }
    if (k.manajerSandi) return LayarManajerSandi { k.manajerSandi = false }
    val tab = k.aktif ?: return
    LifecycleStartEffect(tab) {
        k.mesin.tampilkan(tab)
        onStopOrDispose { k.mesin.tampilkan(null) }
    }
    BackHandler { if (!k.mundur()) saatTutup() }
    BilahSistem(k.layarPenuh)

    val penuh = k.layarPenuh
    val lingkup = rememberCoroutineScope()
    val g = remember { GeserTab(lingkup) }
    var tinggiAlamat by remember { mutableIntStateOf(0) }
    val sela = with(LocalDensity.current) { 12.dp.toPx() }
    // Surface, bukan sekadar latar: warna ikon dan teks mengikuti temanya.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) { Column(if (penuh) Modifier else Modifier.statusBarsPadding().imePadding()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { g.langkah = it.width + sela }
                .geserPindahTab(g) { it.y < tinggiAlamat && !k.mengetik && !k.layarPenuh },
        ) {
            // Bilah alamat ikut bergerak bersama halamannya, seperti Firefox.
            Column(Modifier.graphicsLayer { translationX = g.geser }) {
                if (!penuh) Box(Modifier.onSizeChanged { tinggiAlamat = it.height }) { BilahAlamat(tab, saatTutup) }
                Box(Modifier.weight(1f).fillMaxWidth().then(if (penuh) Modifier else Modifier.clip(SUDUT))) {
                    IsiTab(tab, hidup = true)
                    if (g.pakaiPotret && tab.punyaHalaman) Pratinjau(tab)
                    if (k.sampul === tab && tab.punyaHalaman) Sampul(tab)
                    if (!penuh && tab.progres < 100) LinearProgressIndicator({ tab.progres / 100f }, Modifier.fillMaxWidth().align(Alignment.TopCenter), drawStopIndicator = {})
                }
            }
            g.sebelah?.let { t ->
                Column(Modifier.graphicsLayer { translationX = g.geser + if (g.geser < 0) g.langkah else -g.langkah }.clearAndSetSemantics { }) {
                    BilahAlamat(t) {}
                    Box(Modifier.weight(1f).fillMaxWidth().clip(SUDUT)) { IsiTab(t, hidup = false) }
                }
            }
            SnackbarHost(k.pesan, Modifier.align(Alignment.BottomCenter))
        }
        if (!penuh) {
            k.pilihanSandi?.takeIf { it.tab === tab }?.let { BilahSandi(it) }
            if (k.terkumpul.isNotEmpty()) BilahTerkumpul()
            BilahBawah(tab, Modifier.geserPindahTab(g))
        }
    } }

    k.tawaranSandi?.let { LembarTawaranSandi(it) }
    k.tangkapan?.let { LembarTangkapan(it) }
    k.tekanan?.let { LembarTekanan(it) }
    if (k.lihatTerkumpul) LembarTerkumpul()
    if (k.daftarTab) LembarTab()
    if (k.perisai) Lembar("uBlock Origin", { k.perisai = false }) { k.mesin.Perisai(Modifier.fillMaxWidth().height(440.dp)) }
    k.tanya.firstOrNull()?.let { DialogTanya(it) }
}

private val SUDUT = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
private val TabWeb.punyaHalaman get() = url.isNotEmpty() && galat == null

/** Isi satu tab. Hanya satu tab yang [hidup]; tetangganya memakai gambar halaman terakhirnya. */
@Composable
private fun IsiTab(tab: TabWeb, hidup: Boolean) {
    val k = KeadaanBrowser
    val galat = tab.galat
    when {
        tab.url.isEmpty() && !tab.anak -> HalamanAwal()
        galat != null -> Surface(Modifier.fillMaxSize()) { Kosong(R.drawable.lucide_wifi_off, "Halaman tidak terbuka", galat, tombol = "Coba lagi") { k.mesin.muatUlang(tab) } }
        hidup -> k.mesin.Halaman(tab, Modifier.fillMaxSize())
        else -> Pratinjau(tab)
    }
}

@Composable
private fun Pratinjau(tab: TabWeb, modifier: Modifier = Modifier) {
    val gambar = tab.potret
    // Tab dari pemakaian sebelumnya belum punya gambar.
    if (gambar == null) Surface(modifier.fillMaxSize()) { Kosong(R.drawable.lucide_globe, tab.nama, situs(tab.url)) }
    else Image(gambar, null, modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth)
}

/** Menutupi halaman yang baru dipilih dengan gambarnya sampai Firefox selesai menggambar, lalu memudar. */
@Composable
private fun Sampul(tab: TabWeb) {
    val k = KeadaanBrowser
    val pudar = remember(tab) { Animatable(1f) }
    LaunchedEffect(tab) {
        withTimeoutOrNull(1500) { while (!k.mesin.potret(tab)) delay(80) }
        delay(60)
        pudar.animateTo(0f, tween(160))
        if (k.sampul === tab) k.sampul = null
    }
    Pratinjau(tab, Modifier.graphicsLayer { alpha = pudar.value })
}

/** Video layar penuh menyembunyikan bilah status dan navigasi. */
@Composable
private fun BilahSistem(sembunyi: Boolean) {
    var k = LocalContext.current
    while (k is ContextWrapper && k !is Activity) k = k.baseContext
    val jendela = (k as? Activity)?.window ?: return
    DisposableEffect(sembunyi) {
        val c = WindowCompat.getInsetsController(jendela, jendela.decorView)
        if (sembunyi) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (sembunyi) c.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun BilahAlamat(tab: TabWeb, saatTutup: () -> Unit) {
    val k = KeadaanBrowser
    val konteks = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var hapus by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TombolIkon(R.drawable.lucide_arrow_left, "Tutup browser", saatKlik = saatTutup)
        IsianAlamat(tab, Modifier.weight(1f))
        Box {
            TombolIkon(R.drawable.lucide_ellipsis_vertical, "Menu browser") { menu = true }
            DropdownMenu(menu, { menu = false }) {
                val web = tab.url.startsWith("http")
                fun pilih(aksi: () -> Unit): () -> Unit = { menu = false; aksi() }
                DropdownMenuItem({ Text("Kirim halaman ini ke Remoter") }, pilih { k.tangkap(tab.url, tab.nama, 0, false, tab) }, enabled = web, leadingIcon = { Ikon(R.drawable.lucide_send, null) })
                DropdownMenuItem({ Text(if (k.favoritkah(tab.url)) "Hapus dari favorit" else "Tambah ke favorit") }, pilih { k.ubahFavorit(tab.url, tab.judul) }, enabled = web, leadingIcon = { Ikon(R.drawable.lucide_star, null) })
                DropdownMenuItem({ Text("Salin alamat") }, pilih { salin(konteks, tab.url) }, enabled = web, leadingIcon = { Ikon(R.drawable.lucide_copy, null) })
                DropdownMenuItem(
                    { Text("Mode desktop") }, pilih { tab.desktop = !tab.desktop; k.mesin.modeDesktop(tab) }, leadingIcon = { Ikon(R.drawable.lucide_monitor, null) },
                    trailingIcon = { if (tab.desktop) Ikon(R.drawable.lucide_check, "Nyala") },
                )
                DropdownMenuItem({ Text("Manajer Sandi") }, pilih { k.manajerSandi = true }, leadingIcon = { Ikon(R.drawable.lucide_key_round, null) })
                DropdownMenuItem({ Text("Pengaturan uBlock Origin") }, pilih { k.mesin.setelanPerisai() }, enabled = k.perisaiSiap, leadingIcon = { Ikon(R.drawable.lucide_shield, null) })
                DropdownMenuItem({ Text("Hapus data browser") }, pilih { hapus = true }, leadingIcon = { Ikon(R.drawable.lucide_trash_2, null) })
            }
        }
    }
    if (hapus) DialogYakin(
        "Hapus data browser?", "Cookie, cache, dan semua tab dihapus, jadi kamu keluar dari semua situs. Favorit dan isi Manajer Sandi tetap ada.", "Hapus", bahaya = true, saatTutup = { hapus = false },
    ) { hapus = false; k.hapusData() }
}

@Composable
private fun IsianAlamat(tab: TabWeb, modifier: Modifier) {
    val fokus = LocalFocusManager.current
    var mengetik by remember(tab) { mutableStateOf(false) }
    var isi by remember(tab) { mutableStateOf(TextFieldValue()) }
    DisposableEffect(Unit) { onDispose { KeadaanBrowser.mengetik = false } }
    val gaya = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
    val ekstensi = tab.url.startsWith("moz-extension://")
    val tampil = if (ekstensi) "Setelan uBlock Origin" else tab.url.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
    LaunchedEffect(mengetik) {
        // Ketukan yang memberi fokus juga menaruh kursor sesudahnya, di teks yang tadinya tampil.
        // Alamat lama diblok lagi supaya ketikan menggantikannya.
        if (!mengetik) return@LaunchedEffect
        delay(100)
        if (isi.text == tab.url || isi.text == tampil) isi = TextFieldValue(tab.url, TextRange(0, tab.url.length))
    }
    BasicTextField(
        if (mengetik) isi else TextFieldValue(tampil), { isi = it },
        modifier.semantics { contentDescription = "Alamat" }.onFocusChanged {
            if (it.isFocused && !mengetik) isi = TextFieldValue(tab.url, TextRange(0, tab.url.length))
            KeadaanBrowser.mengetik = it.isFocused
            mengetik = it.isFocused
        },
        textStyle = gaya, singleLine = true, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onGo = {
            val t = isi.text
            fokus.clearFocus()
            KeadaanBrowser.buka(t)
        }),
        decorationBox = { dalam ->
            Row(
                Modifier.heightIn(min = 48.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (ekstensi && !mengetik) Ikon(R.drawable.lucide_shield, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                else if (!mengetik && tab.url.isNotEmpty()) Ikon(
                    if (tab.aman) R.drawable.lucide_lock else R.drawable.lucide_lock_open, if (tab.aman) "Sambungan aman" else "Sambungan tidak aman", Modifier.size(16.dp),
                    if (tab.aman) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
                Box(Modifier.weight(1f)) {
                    if ((if (mengetik) isi.text else tampil).isEmpty()) Text("Cari atau ketik alamat", style = gaya, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    dalam()
                }
                if (mengetik && isi.text.isNotEmpty()) Ikon(
                    R.drawable.lucide_x, "Kosongkan alamat", Modifier.size(20.dp).clip(CircleShape).clickable { isi = TextFieldValue() }, MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/** Sama dengan bilah utama Reel Master: ikon di atas nama. */
@Composable
private fun BilahBawah(tab: TabWeb, modifier: Modifier) = NavigationBar(modifier, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
    val k = KeadaanBrowser
    val memuat = tab.progres < 100
    Tindakan(R.drawable.lucide_arrow_left, "Mundur", aktif = tab.bisaMundur) { k.mesin.mundur(tab) }
    Tindakan(R.drawable.lucide_arrow_right, "Maju", aktif = tab.bisaMaju) { k.mesin.maju(tab) }
    Tindakan(if (memuat) R.drawable.lucide_x else R.drawable.lucide_rotate_cw, if (memuat) "Berhenti" else "Muat ulang", aktif = tab.url.isNotEmpty()) {
        if (memuat) k.mesin.berhenti(tab) else k.mesin.muatUlang(tab)
    }
    Tindakan(
        if (k.perisaiSiap) R.drawable.lucide_shield_check else R.drawable.lucide_shield, "uBlock", tab.diblokir,
        ket = if (k.perisaiSiap) "uBlock Origin aktif" else "uBlock Origin belum siap",
    ) { k.mesin.bukaPerisai(tab) }
    Tindakan(R.drawable.lucide_layout_grid, "Tab", if (k.tabs.size > 1) "${k.tabs.size}" else "", ket = "Daftar tab") { k.daftarTab = true }
}

@Composable
private fun RowScope.Tindakan(ikon: Int, nama: String, lencana: String = "", aktif: Boolean = true, ket: String? = null, saatKlik: () -> Unit) = NavigationBarItem(
    selected = false, onClick = saatKlik, enabled = aktif,
    modifier = if (ket == null) Modifier else Modifier.semantics { contentDescription = ket },
    icon = {
        BadgedBox({ if (lencana.isNotEmpty()) Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Text(lencana) } }) { Ikon(ikon, null) }
    },
    label = { Text(nama, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, letterSpacing = 0.sp) },
)

@Composable
private fun HalamanAwal() = Surface(Modifier.fillMaxSize()) {
    val k = KeadaanBrowser
    KolomGulir(PaddingValues()) {
        if (k.favorit.isNotEmpty()) {
            JudulBagian("Favorit")
            SusunanKartu {
                k.favorit.forEachIndexed { i, f ->
                    BarisKartu(
                        f.judul, i, k.favorit.size, keterangan = situs(f.url), ikon = R.drawable.lucide_star, barisJudul = 1,
                        belakang = { TombolIkon(R.drawable.lucide_x, "Hapus ${f.judul}") { k.ubahFavorit(f.url, f.judul) } },
                    ) { k.buka(f.url) }
                }
            }
        }
        JudulBagian("Cara mengambil file")
        Kartu {
            Langkah(R.drawable.lucide_globe, "Buka situsnya", "Ketik alamat atau kata pencarian di atas.")
            Langkah(R.drawable.lucide_download, "Ketuk tombol download", "Filenya tidak diunduh ke HP, hanya linknya yang diambil. Bisa juga tekan lama link, gambar, atau video.")
            Langkah(R.drawable.lucide_send, "Kirim ke VPS", "VPS yang mengunduh, lalu job masuk antrean seperti biasa.")
        }
        val galat = k.galatPerisai
        Kartu {
            Langkah(
                if (k.perisaiSiap) R.drawable.lucide_shield_check else R.drawable.lucide_shield, if (k.perisaiSiap) "uBlock Origin aktif" else if (galat == null) "Menyiapkan uBlock Origin…" else "uBlock Origin tidak aktif",
                galat ?: "Iklan dan jendela yang muncul sendiri diblokir.",
            )
        }
    }
}

@Composable
private fun Langkah(ikon: Int, judul: String, teks: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    IkonBulat(ikon)
    Column(Modifier.weight(1f)) {
        Text(judul, style = MaterialTheme.typography.titleMedium)
        Keterangan(teks)
    }
}

// ---------- mengirim ke Remoter ----------

@Composable
private fun LembarTangkapan(t: Tangkapan) {
    val k = KeadaanBrowser
    val layanan = t.layanan
    Lembar(if (t.berkas) "File siap diunduh" else if (layanan != null) "Link $layanan" else "Kirim link ke Remoter", { if (!k.mengirim) k.tangkapan = null }) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val ada = t.kuki.isNotEmpty()
            SusunanKartu {
                BarisKartu(
                    t.nama, 0, if (ada) 2 else 1, ikon = ikonBerkas(t), barisJudul = 3,
                    keterangan = listOfNotNull(teksUkuran(t.ukuran).takeIf { t.ukuran > 0 }, situs(t.link)).joinToString(" · "),
                ) {}
                if (ada) BarisSaklar(
                    "Sertakan cookie", k.sertakanKuki, 1, 2, ikon = R.drawable.lucide_cookie,
                    keterangan = "Perlu untuk situs yang butuh masuk akun. Dipakai VPS-mu untuk link ini saja, lalu dihapus setelah diunduh.",
                ) { k.sertakanKuki = it }
            }
            val akun = AKUN.firstOrNull { it.nama == layanan && perluAkun(it.nama) }
            if (layanan != null) Keterangan(
                "VPS mengunduh sendiri dari $layanan." + if (akun == null) "" else when (k.statusAkun) {
                    StatusAkun.DARI_BROWSER -> " Akun yang masuk di browser ini sudah tersambung ke VPS."
                    StatusAkun.TERSIMPAN -> " Cookie akunmu sudah tersimpan di Config sumber."
                    StatusAkun.BELUM -> " $layanan butuh akun: masuk sekali di browser ini, cookienya disalin sendiri ke VPS-mu."
                    null -> " $layanan butuh akun."
                },
            )
            if (akun != null && k.statusAkun == StatusAkun.BELUM) FilledTonalButton({ k.masukAkun(t, akun) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !k.mengirim) { Text("Masuk ke $layanan") }
            k.galatKirim?.let { Keterangan(it, salah = true) }
            TombolKunci(k.galatKirim)
            Button({ k.kirim(listOf(t)) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !k.mengirim) { Text(if (k.mengirim) "Mengirim…" else "Kirim ke Remoter") }
            OutlinedButton({ k.kirimKeCloud(listOf(t)) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !k.mengirim) { Text("Kirim ke Cloud") }
            OutlinedButton({ k.kumpulkan(t) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !k.mengirim) { Text("Kumpulkan dulu") }
            Keterangan("Kumpulkan beberapa link kalau ingin semuanya jadi satu job.")
            if (layanan != null && k.aktif?.halaman != t.link) TextButton({ k.bukaHalaman(t) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !k.mengirim) { Text("Buka halamannya") }
        }
    }
}

private fun ikonBerkas(t: Tangkapan) = when (t.nama.substringAfterLast('.').lowercase()) {
    "mp4", "mkv", "webm", "mov", "avi", "m4v", "ts" -> R.drawable.lucide_file_video
    "jpg", "jpeg", "png", "webp", "gif", "avif" -> R.drawable.lucide_file_image
    "zip", "rar", "7z" -> R.drawable.lucide_file_archive
    else -> if (t.berkas) R.drawable.lucide_file else R.drawable.lucide_link
}

@Composable
private fun BilahTerkumpul() {
    val k = KeadaanBrowser
    Surface(
        { k.galatKirim = null; k.lihatTerkumpul = true }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(Modifier.padding(horizontal = 18.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Ikon(R.drawable.lucide_list_checks, null, Modifier.size(20.dp))
            Text("${k.terkumpul.size} link terkumpul", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text("Lihat dan kirim", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun LembarTerkumpul() {
    val k = KeadaanBrowser
    if (k.terkumpul.isEmpty()) {
        k.lihatTerkumpul = false
        return
    }
    Lembar("${k.terkumpul.size} link terkumpul", { if (!k.mengirim) k.lihatTerkumpul = false }) {
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            items(k.terkumpul.toList(), key = { it.link }) { t ->
                BarisKartu(
                    t.nama, k.terkumpul.indexOf(t), k.terkumpul.size, barisJudul = 1, ikon = ikonBerkas(t),
                    keterangan = listOfNotNull(teksUkuran(t.ukuran).takeIf { t.ukuran > 0 }, situs(t.link), "dengan cookie".takeIf { t.kuki.isNotEmpty() }).joinToString(" · "),
                    belakang = { TombolIkon(R.drawable.lucide_x, "Buang ${t.nama}", aktif = !k.mengirim) { k.terkumpul.remove(t) } },
                ) {}
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            k.galatKirim?.let { Keterangan(it, salah = true) }
            TombolKunci(k.galatKirim)
            Button({ k.sertakanKuki = true; k.kirim(k.terkumpul.toList()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !k.mengirim) {
                Text(if (k.mengirim) "Mengirim…" else "Kirim jadi satu job")
            }
            OutlinedButton({ k.sertakanKuki = true; k.kirimKeCloud(k.terkumpul.toList()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !k.mengirim) { Text("Kirim ke Cloud") }
        }
    }
}

@Composable
private fun LembarTekanan(t: Tekanan) {
    val k = KeadaanBrowser
    val konteks = LocalContext.current
    val tutup = { k.tekanan = null }
    val aksi = buildList<Triple<Int, String, () -> Unit>> {
        t.media?.let { m -> add(Triple(R.drawable.lucide_send, "Kirim gambar atau video ini", { k.tangkap(m, namaBerkas(m, null), 0, true, k.aktif) })) }
        t.link?.let { l ->
            add(Triple(R.drawable.lucide_link, "Kirim link ini", { k.tangkap(l, t.judul.ifBlank { namaBerkas(l, null) }, 0, false, k.aktif) }))
            add(Triple(R.drawable.lucide_plus, "Buka di tab baru", { val asal = k.aktif; k.tabBaru(l).induk = asal }))
            add(Triple(R.drawable.lucide_copy, "Salin link", { salin(konteks, l) }))
        }
    }
    Lembar(null, tutup) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            Text(t.link ?: t.media.orEmpty(), Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            aksi.forEachIndexed { i, (ikon, teks, lakukan) -> BarisKartu(teks, i, aksi.size, ikon = ikon) { tutup(); lakukan() } }
        }
    }
}

private fun salin(konteks: Context, teks: String) {
    konteks.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("alamat", teks))
    KeadaanBrowser.beriTahu("Alamat disalin")
}

// ---------- tab ----------

@Composable
private fun LembarTab() {
    val k = KeadaanBrowser
    Lembar("Tab", { k.daftarTab = false }) {
        if (k.tabs.size > 1) Keterangan("Geser bilah alamat atau bilah bawah ke samping untuk pindah tab.", modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp))
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            items(k.tabs.size, key = { k.tabs[it].id }) { i ->
                val t = k.tabs[i]
                BarisKartu(
                    t.nama, i, k.tabs.size, ikon = R.drawable.lucide_globe, keterangan = if (t.url.isEmpty()) null else situs(t.url), terpilih = t === k.aktif, barisJudul = 1,
                    belakang = { TombolIkon(R.drawable.lucide_x, "Tutup ${t.nama}") { k.tutup(t) } },
                ) { k.pilih(t) }
            }
        }
        Button({ k.tabBaru() }, Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp)) { Text("Tab baru") }
    }
}

// ---------- pertanyaan dari halaman ----------

@Composable
private fun DialogTanya(q: Pertanyaan) {
    var teks by remember(q) { mutableStateOf(q.awal) }
    var sandi by remember(q) { mutableStateOf("") }
    var dipilih by remember(q) { mutableStateOf(q.pilihan.filter { it.terpilih }.map { it.id }.toSet()) }
    val pilihan = q.jenis == Pertanyaan.Jenis.SATU || q.jenis == Pertanyaan.Jenis.BANYAK
    AlertDialog(
        onDismissRequest = q.batal,
        title = if (q.judul.isBlank()) null else ({ Text(q.judul, maxLines = 2, overflow = TextOverflow.Ellipsis) }),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (q.teks.isNotBlank()) Text(q.teks)
                if (q.jenis == Pertanyaan.Jenis.TEKS) OutlinedTextField(teks, { teks = it }, Modifier.fillMaxWidth())
                if (q.jenis == Pertanyaan.Jenis.MASUK) {
                    if (!q.hanyaSandi) OutlinedTextField(teks, { teks = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nama pengguna") })
                    OutlinedTextField(
                        sandi, { sandi = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Sandi") },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                }
                if (pilihan) LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(q.pilihan) { o ->
                        if (o.judul) JudulBagian(o.teks) else {
                            val ya = o.id in dipilih
                            val dasar = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                            Row(
                                if (q.jenis == Pertanyaan.Jenis.SATU) dasar.selectable(ya, !o.mati, Role.RadioButton) { q.jawab(listOf(o.id)) }
                                else dasar.toggleable(ya, !o.mati, Role.Checkbox) { dipilih = if (it) dipilih + o.id else dipilih - o.id },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (q.jenis == Pertanyaan.Jenis.SATU) RadioButton(ya, null, enabled = !o.mati) else Checkbox(ya, null, enabled = !o.mati)
                                Text(o.teks, color = if (o.mati) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (q.jenis != Pertanyaan.Jenis.SATU) Button({
                q.jawab(
                    when (q.jenis) {
                        Pertanyaan.Jenis.TEKS -> listOf(teks)
                        Pertanyaan.Jenis.MASUK -> listOf(teks, sandi)
                        Pertanyaan.Jenis.BANYAK -> q.pilihan.map { it.id }.filter { it in dipilih }
                        else -> emptyList()
                    },
                )
            }) { Text(if (q.jenis == Pertanyaan.Jenis.MASUK) "Masuk" else "Oke") }
        },
        dismissButton = if (q.jenis == Pertanyaan.Jenis.PESAN) null else ({ TextButton(q.batal) { Text("Batal") } }),
    )
}
