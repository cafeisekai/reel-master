package io.github.cafeisekai.reelmaster

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Tab { FILE, REMOTER, TERMUX, VPS, PENGATURAN }

/** Permintaan membuka terminal. [jalankan] false = perintah hanya diketikkan, pemakai yang menekan Enter. */
data class MintaTerminal(val perintah: String?, val sesiBaru: Boolean = false, val jalankan: Boolean = false, val nama: String? = null)

/**
 * Perpindahan antarbagian. Layar tujuan membaca permintaannya, menanganinya, lalu mengosongkannya (set null).
 * Semua disentuh hanya dari thread utama.
 */
class Kemudi {
    var tab by mutableStateOf(Tab.FILE)
        private set

    /** Layar menyembunyikan bilah bawah: memilih banyak, layar penuh, papan ketik terminal. */
    var sembunyikanBilah by mutableStateOf(false)

    /** Titik penanda di Remoter: ada job yang menunggu tindakan. */
    var remoterMenunggu by mutableStateOf(false)

    var mintaTambahJob by mutableStateOf<List<String>?>(null)
    var mintaKirimFile by mutableStateOf<List<Uri>?>(null)
    var mintaBukaJob by mutableStateOf<Int?>(null)
    var mintaTerminal by mutableStateOf<MintaTerminal?>(null)

    /** Nama halaman di dalam Pengaturan, lihat [io.github.cafeisekai.reelmaster.pengaturan.Halaman]. */
    var mintaPengaturan by mutableStateOf<String?>(null)

    fun ke(tujuan: Tab) {
        if (tab != tujuan) sembunyikanBilah = false
        tab = tujuan
    }

    fun tambahJob(link: List<String>) {
        mintaTambahJob = link
        ke(Tab.REMOTER)
    }

    fun kirimFile(uri: List<Uri>) {
        mintaKirimFile = uri
        ke(Tab.REMOTER)
    }

    fun bukaJob(id: Int) {
        mintaBukaJob = id
        ke(Tab.REMOTER)
    }

    fun bukaTerminal(perintah: String?, sesiBaru: Boolean = false, jalankan: Boolean = false, nama: String? = null) {
        mintaTerminal = MintaTerminal(perintah, sesiBaru, jalankan, nama)
        ke(Tab.TERMUX)
    }

    fun bukaPengaturan(halaman: String? = null) {
        mintaPengaturan = halaman
        ke(Tab.PENGATURAN)
    }
}

/** Semua link http(s) di dalam teks, tanpa tanda baca penutup dan tanpa kembaran. */
fun ambilLink(teks: String): List<String> = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE).findAll(teks)
    .map { m ->
        var u = m.value.trimEnd('.', ',', ';', ':', '!', '?')
        while (u.endsWith(')') && u.count { it == ')' } > u.count { it == '(' }) u = u.dropLast(1)
        u
    }.distinct().toList()
