package io.github.cafeisekai.reelmaster.media

import android.graphics.Bitmap
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import io.github.cafeisekai.reelmaster.pengaturan.Halaman
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Jendela atau lembar yang sedang terbuka. Disimpan di ViewModel supaya bertahan saat layar diputar. */
sealed interface Jendela {
    data object Saringan : Jendela
    data object FolderBaru : Jendela
    data class NamaSatu(val id: String) : Jendela
    data class NamaBanyak(val ids: List<String>) : Jendela
    data class LabelMedia(val ids: List<String>) : Jendela
    data class MenuPlaylist(val ids: List<String>) : Jendela
    data class PilihPlaylist(val ids: List<String>) : Jendela
    /** [hasil] null = pratinjau masih dihitung server. [dilewati] = media yang memang sudah di playlist itu. */
    data class TambahPlaylist(val ids: List<String>, val seri: String, val dilewati: Int, val hasil: PratinjauTambah? = null) : Jendela
    data class KeluarPlaylist(val ids: List<String>) : Jendela
    /** Semua playlist, untuk memilih yang mau diurutkan. */
    data object DaftarPlaylist : Jendela
    /** Pohon folder untuk menempel yang dipotong. */
    data object TempelKe : Jendela
    data class Hapus(val ids: List<String>) : Jendela
    data class Info(val id: String) : Jendela
    data class MenuFolder(val id: String) : Jendela
    data class NamaFolder(val id: String) : Jendela
    data class HapusFolder(val id: String) : Jendela
    data class NamaKreator(val id: Int) : Jendela
    data class PilihGabung(val id: Int) : Jendela
    /** [media] null = masih dihitung server. */
    data class Gabung(val id: Int, val ke: Int, val media: Int? = null) : Jendela
    data class HapusKreator(val ids: List<Int>, val media: Int? = null) : Jendela
    data class HapusFoto(val id: Int) : Jendela
    data object BuangIsian : Jendela
}

/** Jawaban `dry` dari /v1/playlist: (id, nama baru) urut nomor part. */
data class PratinjauTambah(val baris: List<Pair<String, String>>, val bentrok: Set<String>)

/** Media dan folder yang dipotong dan belum ditempel. */
data class Guntingan(val media: List<String>, val folder: List<String>) {
    val teks get() = listOfNotNull(
        folder.size.takeIf { it > 0 }?.let { "$it folder" }, media.size.takeIf { it > 0 }?.let { "$it media" },
    ).joinToString(" dan ")
}

sealed interface Tempat {
    data object Daftar : Tempat
    data object Kreator : Tempat
    data object Pemeran : Tempat
    /** Tag Manager: tag dan negara. */
    data object Tag : Tempat
    data class UrutPlaylist(val seri: String) : Tempat
    data object Rincian : Tempat
    data class UbahPemeran(val isian: IsianPemeran) : Tempat
    /** [kembali] = layar sebelum dan sesudah memotong. */
    data class Potong(val id: Int, val gambar: Bitmap, val kembali: Tempat = Kreator) : Tempat
}

private const val SERVER_LAMA = "Server perlu diperbarui supaya kreator bisa diubah."
private const val SERVER_LAMA_TAG = "Server perlu diperbarui supaya label ini bisa diubah."
private const val SERVER_LAMA_PEMERAN = "Server perlu diperbarui supaya bio dan foto bisa disimpan."
private const val SERVER_LAMA_PLAYLIST = "Server perlu diperbarui supaya playlist bisa diubah."

/** Seluruh keadaan Media ReelOFF. Hidup selama Activity, jadi tidak hilang saat pindah tab. */
class MediaVm : ViewModel() {
    private val berkas = File(Reel.app.filesDir, "media_katalog.json")
    private val kisiSimpanan = Reel.setelan.saklar("media_kisi", true)

    var db by mutableStateOf(Db()); private set
    val playlist by derivedStateOf { daftarPlaylist(db) }
    var dimuat by mutableStateOf(false); private set
    var menyegarkan by mutableStateOf(false); private set
    var galatSinkron by mutableStateOf<String?>(null); private set
    var adaKunci by mutableStateOf(Reel.jaringan.kunci() != null); private set

    var folder by mutableStateOf("")
    var cari by mutableStateOf("")
    var saring by mutableStateOf(Saring())
    var urut by mutableStateOf(Urut.NAMA)
    var naik by mutableStateOf(true)
    var kisi by mutableStateOf(kisiSimpanan.nilai); private set
    var pilih by mutableStateOf(emptySet<String>())
    var pilihFolder by mutableStateOf(emptySet<String>())
    val memilih get() = pilih.isNotEmpty() || pilihFolder.isNotEmpty()
    var potongan by mutableStateOf<Guntingan?>(null); private set
    var tonton by mutableStateOf<String?>(null)

    var tempat by mutableStateOf<Tempat>(Tempat.Daftar)
    val rincian = KeadaanRincian(viewModelScope)
    /** Daftar media dibuka dari Kreator Manager: tombol kembali ke sana. */
    var dariKreator by mutableStateOf(false)
    /** Layar yang dituju tombol kembali itu. */
    private var pengelola: Tempat = Tempat.Kreator
    /** Jenis label yang tampil di Tag Manager. */
    var jenisTag by mutableStateOf("tag")
    var cariKreator by mutableStateOf("")
    var urutJumlah by mutableStateOf(false)
    var pilihKreator by mutableStateOf(emptySet<Int>())
    var fotoUntuk: Int? = null

    var jendela by mutableStateOf<Jendela?>(null); private set
    var sibuk by mutableStateOf(false); private set
    var galat by mutableStateOf<String?>(null); private set
    val pesan = SnackbarHostState()

    private val antreSinkron = Mutex()
    private var tugasHitung: Job? = null

    init {
        viewModelScope.launch {
            db = withContext(Dispatchers.IO) { muatDb(berkas) }
            dimuat = true
            if (adaKunci) sinkron()
        }
    }

    /**
     * Dipanggil tiap layar tampil lagi: kunci mungkin baru diisi atau dihapus, dan media mungkin bertambah
     * (job selesai di Remoter).
     */
    fun tampilLagi() {
        adaKunci = Reel.jaringan.kunci() != null
        if (adaKunci && dimuat && !menyegarkan) segarkan()
    }

    fun segarkan() {
        viewModelScope.launch { sinkron() }
    }

    private suspend fun sinkron() = antreSinkron.withLock {
        menyegarkan = true
        galatSinkron = null
        try {
            val awal = db
            val baru = withContext(Dispatchers.Default) {
                sinkronDb(awal, { rev, id -> Reel.jaringan.worker("/v1/sync?rev=$rev&id=${java.net.URLEncoder.encode(id, "UTF-8")}") }) {
                    // Unduhan pertama: isi tampil sambil berjalan.
                    if (awal.kosong) viewModelScope.launch { if (menyegarkan) db = it }
                }
            }
            pasang(baru)
            if (baru != awal) withContext(Dispatchers.IO) { simpanDb(berkas, baru) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            galatSinkron = e.pesanPemakai()
        } finally {
            menyegarkan = false
        }
    }

    /** Buang penunjuk ke hal yang sudah tidak ada. */
    private fun pasang(baru: Db) {
        db = baru
        if (folder.isNotEmpty() && folder !in baru.folder) folder = ""
        pilih = pilih.filterTo(HashSet()) { it in baru.media }
        pilihFolder = pilihFolder.filterTo(HashSet()) { it in baru.folder }
        potongan = potongan?.let { p -> Guntingan(p.media.filter { it in baru.media }, p.folder.filter { it in baru.folder }) }?.takeIf { it.teks.isNotEmpty() }
        pilihKreator = pilihKreator.filterTo(HashSet()) { it in baru.label }
        if (saring.label.any { it !in baru.label }) saring = saring.copy(label = saring.label.filterTo(HashSet()) { it in baru.label })
    }

    fun gantiKisi(nilai: Boolean) {
        kisi = nilai
        kisiSimpanan.atur(nilai)
    }

    fun buka(j: Jendela) {
        galat = null
        jendela = j
    }

    fun tutup() {
        if (sibuk) return
        tugasHitung?.cancel()
        galat = null
        jendela = null
    }

    fun bukaFolder(id: String) {
        folder = id
        cari = ""
    }

    /** Buka satu media di foldernya. */
    fun lihat(m: Media) {
        saring = Saring()
        dariKreator = false
        bukaFolder(m.folder)
        tempat = Tempat.Daftar
        tonton = m.id
    }

    fun tekanPilihFolder(id: String) {
        pilihFolder = if (id in pilihFolder) pilihFolder - id else pilihFolder + id
    }

    fun tekanPilih(id: String) {
        pilih = if (id in pilih) pilih - id else pilih + id
    }

    fun tampilkan(teks: String) {
        viewModelScope.launch {
            pesan.currentSnackbarData?.dismiss()
            pesan.showSnackbar(teks, withDismissAction = false, duration = SnackbarDuration.Short)
        }
    }

    /** Pesan dengan satu tombol lanjutan; tetap di layar lebih lama. */
    private fun tawarkan(teks: String, tombol: String, saatKlik: () -> Unit) {
        viewModelScope.launch {
            pesan.currentSnackbarData?.dismiss()
            if (pesan.showSnackbar(teks, tombol, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) saatKlik()
        }
    }

    private fun kunciDitolak(teks: String) {
        jendela = null
        viewModelScope.launch {
            pesan.currentSnackbarData?.dismiss()
            if (pesan.showSnackbar(teks, "Pengaturan", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                Reel.kemudi.bukaPengaturan(Halaman.KUNCI_ADMIN)
            }
        }
    }

    private fun tangani(e: Exception) {
        val teks = e.pesanPemakai()
        when {
            e is GalatServer && e.kunciSalah -> kunciDitolak(teks)
            jendela != null -> galat = teks
            else -> tampilkan(teks)
        }
    }

    /**
     * Mengirim perubahan (bisa beberapa permintaan), lalu sinkron ulang: server sumber kebenaran.
     * [gagal] mengembalikan true bila kesalahannya sudah ditangani sendiri.
     */
    private fun kirim(
        jalur: String, badan: List<JSONObject>, sukses: String, gagal: (Exception) -> Boolean = { false },
        lanjutan: Pair<String, () -> Unit>? = null, selesai: () -> Unit = {},
    ) = kirimSemua(badan.map { jalur to it }, sukses, gagal, lanjutan, selesai)

    private fun kirimSemua(
        isi: List<Pair<String, JSONObject>>, sukses: String, gagal: (Exception) -> Boolean = { false },
        lanjutan: Pair<String, () -> Unit>? = null, selesai: () -> Unit = {},
    ) {
        if (sibuk) return
        sibuk = true
        galat = null
        viewModelScope.launch {
            var terkirim = 0
            try {
                for ((jalur, b) in isi) {
                    Reel.jaringan.worker(jalur, b)
                    terkirim++
                }
                jendela = null
                selesai()
                sinkron()
                if (lanjutan == null) tampilkan(sukses) else tawarkan(sukses, lanjutan.first, lanjutan.second)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Ditolak server bisa berarti daftar di HP sudah basi.
                if (terkirim > 0 || (e is GalatServer && !e.kunciSalah)) sinkron()
                if (!gagal(e)) tangani(e)
            } finally {
                sibuk = false
            }
        }
    }

    private fun badan(vararg isi: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in isi) put(k, v ?: JSONObject.NULL) }

    private fun perBagian(ids: List<String>, buat: (JSONArray) -> JSONObject) = ids.chunked(MAKS_ID).map { buat(JSONArray(it)) }

    fun selesaiPilih() {
        pilih = emptySet()
        pilihFolder = emptySet()
    }

    fun folderBaru(nama: String) = kirim("/v1/folders", listOf(badan("action" to "create", "name" to nama, "parent_id" to folder)), "Folder dibuat")

    fun gantiNamaFolder(id: String, nama: String) =
        kirim("/v1/folders", listOf(badan("action" to "update", "id" to id, "name" to nama)), "Nama folder diganti")

    fun hapusFolder(id: String) = kirim("/v1/folders", listOf(badan("action" to "delete", "id" to id)), "Folder dihapus")

    fun gantiNama(id: String, nama: String) = kirim(
        "/v1/rename", listOf(badan("items" to JSONArray().put(badan("id" to id, "name" to nama)))), "Nama diganti", selesai = ::selesaiPilih,
    )

    /** Satu playlist, jadi tidak dipecah; layarnya membatasi [MAKS_ID]. */
    fun gantiNamaBanyak(ids: List<String>, judul: String, gaya: GayaNama) = kirim(
        "/v1/rename", listOf(badan("playlist" to badan("title" to judul.trim(), "style" to gaya.kunci), "ids" to JSONArray(ids))),
        "${ids.size} nama diganti", selesai = ::selesaiPilih,
    )

    // ---- Playlist ----

    /** Pratinjau dihitung server, jadi nama dan nomornya pasti sama dengan yang nanti disimpan. */
    fun siapTambahPlaylist(ids: List<String>, seri: String) {
        val baru = ids.filter { db.media[it]?.seri != seri }
        val awal = Jendela.TambahPlaylist(baru, seri, ids.size - baru.size)
        tugasHitung?.cancel()
        buka(awal)
        if (baru.isEmpty()) return
        tugasHitung = viewModelScope.launch {
            try {
                val r = Reel.jaringan.worker("/v1/playlist", badan("action" to "add", "dry" to true, "series_id" to seri, "ids" to JSONArray(baru)))
                val isi = r.getJSONArray("items")
                val bentrok = r.getJSONArray("conflicts")
                val hasil = PratinjauTambah(
                    (0 until isi.length()).map { isi.getJSONObject(it) }.map { it.getString("id") to it.getString("name") },
                    (0 until bentrok.length()).mapTo(HashSet()) { kunciNama(bentrok.getString(it)) },
                )
                if (jendela == awal) jendela = awal.copy(hasil = hasil)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!serverLama(e, SERVER_LAMA_PLAYLIST)) tangani(e)
            }
        }
    }

    fun tambahPlaylist(ids: List<String>, seri: String) = kirim(
        "/v1/playlist", listOf(badan("action" to "add", "series_id" to seri, "ids" to JSONArray(ids))),
        "${ids.size} media ditambahkan ke playlist", gagal = { serverLama(it, SERVER_LAMA_PLAYLIST) }, selesai = ::selesaiPilih,
    )

    /** [ids] = seluruh isi playlist dalam urutan baru. */
    fun urutkanPlaylist(seri: String, ids: List<String>) = kirim(
        "/v1/playlist", listOf(badan("action" to "order", "series_id" to seri, "ids" to JSONArray(ids))), "Urutan playlist disimpan",
        gagal = { serverLama(it, SERVER_LAMA_PLAYLIST) }, selesai = { tempat = Tempat.Daftar; selesaiPilih() },
    )

    fun keluarkanPlaylist(ids: List<String>) = kirim(
        "/v1/playlist", perBagian(ids) { badan("action" to "remove", "ids" to it) }, "${ids.size} media dikeluarkan dari playlist",
        gagal = { serverLama(it, SERVER_LAMA_PLAYLIST) },
        lanjutan = "Ganti nama" to {
            val ada = ids.filter { it in db.media }
            if (ada.isNotEmpty()) buka(if (ada.size == 1) Jendela.NamaSatu(ada[0]) else Jendela.NamaBanyak(ada))
        },
        selesai = ::selesaiPilih,
    )

    fun ubahLabel(ids: List<String>, ubah: Perubahan) {
        fun daftar(l: List<BarisLabel>) = JSONArray(l.map { badan("type" to it.jenis, "name" to it.nama) })
        val bagian = maxOf(ubah.tambah.size, ubah.buang.size).let { (it + MAKS_LABEL - 1) / MAKS_LABEL }
        val semua = (0 until bagian).flatMap { n ->
            val tambah = ubah.tambah.drop(n * MAKS_LABEL).take(MAKS_LABEL)
            val buang = ubah.buang.drop(n * MAKS_LABEL).take(MAKS_LABEL)
            perBagian(ids) { badan("ids" to it, "add" to daftar(tambah), "remove" to daftar(buang)) }
        }
        kirim("/v1/label", semua, "Label disimpan", selesai = ::selesaiPilih)
    }

    fun urutkan(seri: String) {
        tutup()
        tempat = Tempat.UrutPlaylist(seri)
    }

    // ---- Potong dan tempel ----

    fun potong(media: Collection<String>, folder: Collection<String> = emptyList()) {
        potongan = Guntingan(media.toList(), folder.toList())
        selesaiPilih()
        tonton = null
        tutup()
    }

    fun batalPotong() {
        potongan = null
    }

    /** Folder dulu, lalu medianya. Yang memang sudah di [ke] dilewati, jadi aman diulang bila terputus di tengah. */
    fun tempel(ke: String) {
        val p = potongan ?: return
        if (periksaTempel(db, p, ke) != null) return
        val folder = p.folder.filter { db.folder[it]?.induk != ke }.map { "/v1/folders" to badan("action" to "update", "id" to it, "parent_id" to ke) }
        val media = perBagian(p.media.filter { db.media[it]?.folder != ke }) { badan("ids" to it, "folder_id" to ke) }.map { "/v1/move" to it }
        kirimSemua(folder + media, "${p.teks} dipindahkan ke ${db.folder[ke]?.nama ?: "Media ReelOFF"}", selesai = ::batalPotong)
    }

    fun hapus(ids: List<String>) =
        kirim("/v1/delete", perBagian(ids) { badan("ids" to it) }, "${ids.size} media dihapus", selesai = ::selesaiPilih)

    // ---- Kreator ----

    private fun serverLama(e: Exception, teks: String = SERVER_LAMA): Boolean {
        if (e !is GalatServer || e.kode != 404 || e.data.optString("error") != "Alamat tidak ada") return false
        if (jendela != null) galat = teks else tampilkan(teks)
        return true
    }

    fun bukaPengelola(t: Tempat) {
        if (t != pengelola) { cariKreator = ""; pilihKreator = emptySet() }
        pengelola = t
        dariKreator = false
        tempat = t
    }

    fun kembaliKePengelola() {
        saring = Saring()
        dariKreator = false
        tempat = pengelola
    }

    private fun jenisDari(id: Int?) = db.label[id]?.jenis ?: "actor"
    private fun lamaUntuk(jenis: String) = if (jenis == "actor") SERVER_LAMA else SERVER_LAMA_TAG

    /** Kreator tetap memakai alamat lamanya, jadi server lama pun bisa. */
    private fun alamatLabel(jenis: String) = if (jenis == "actor") "/v1/creator" else "/v1/labels"
    private fun JSONObject.untuk(jenis: String) = apply { if (jenis != "actor") put("type", jenis) }

    fun gantiNamaKreator(id: Int, nama: String) {
        val jenis = jenisDari(id)
        kirim(
            alamatLabel(jenis), listOf(badan("action" to "rename", "id" to id, "name" to nama).untuk(jenis)), "Nama ${sebutan(jenis)} diganti",
            gagal = { e ->
                val lain = (e as? GalatServer)?.takeIf { it.kode == 409 }?.data?.optInt("id") ?: 0
                if (lain > 0 && lain in db.label) {
                    // Nama kembar: tawarkan gabung ke pemilik nama itu.
                    siapGabung(id, lain)
                    true
                } else serverLama(e, lamaUntuk(jenis))
            },
        )
    }

    /** Buka konfirmasi gabung, lalu minta server menghitung media yang pindah. */
    fun siapGabung(id: Int, ke: Int) = hitung(jenisDari(id), Jendela.Gabung(id, ke), listOf(badan("action" to "merge", "id" to id, "into" to ke, "dry" to true))) {
        Jendela.Gabung(id, ke, it)
    }

    fun siapHapusKreator(ids: List<Int>) = hitung(
        jenisDari(ids.firstOrNull()), Jendela.HapusKreator(ids),
        ids.chunked(MAKS_LABEL).map { badan("action" to "delete", "ids" to JSONArray(it), "dry" to true) },
        // Lebih dari satu bagian: jumlah dari server bisa terhitung ganda, pakai hitungan sendiri.
    ) { Jendela.HapusKreator(ids, if (ids.size > MAKS_LABEL) mediaTerdampak(db, ids.toSet()) else it) }

    private fun hitung(jenis: String, awal: Jendela, badan: List<JSONObject>, hasil: (Int) -> Jendela) {
        tugasHitung?.cancel()
        buka(awal)
        tugasHitung = viewModelScope.launch {
            try {
                var n = 0
                for (b in badan) n += Reel.jaringan.worker(alamatLabel(jenis), b.untuk(jenis)).getInt("media")
                if (jendela == awal) jendela = hasil(n)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!serverLama(e, lamaUntuk(jenis))) tangani(e)
            }
        }
    }

    fun gabung(id: Int, ke: Int) {
        val jenis = jenisDari(id)
        kirim(
            alamatLabel(jenis), listOf(badan("action" to "merge", "id" to id, "into" to ke).untuk(jenis)),
            "${sebutan(jenis).replaceFirstChar(Char::uppercase)} digabung", gagal = { serverLama(it, lamaUntuk(jenis)) },
        ) { pilihKreator = emptySet() }
    }

    fun hapusKreator(ids: List<Int>) {
        val jenis = jenisDari(ids.firstOrNull())
        val sebut = sebutan(jenis)
        kirim(
            alamatLabel(jenis), ids.chunked(MAKS_LABEL).map { badan("action" to "delete", "ids" to JSONArray(it)).untuk(jenis) },
            if (ids.size == 1) "${sebut.replaceFirstChar(Char::uppercase)} dihapus" else "${ids.size} $sebut dihapus", gagal = { serverLama(it, lamaUntuk(jenis)) },
        ) { pilihKreator = emptySet() }
    }

    // ---- Pemeran ----

    fun ubahPemeran(id: Int) {
        val l = db.label[id] ?: return
        viewModelScope.launch(Dispatchers.IO) { File(Reel.app.cacheDir, "pemeran").deleteRecursively() } // sisa isian sebelumnya
        tempat = Tempat.UbahPemeran(IsianPemeran(id, l.nama, l.orang, l.jenis))
    }

    /** Foto yang baru dipilih disiapkan di HP: asli apa adanya, ditambah dua versi ringan. */
    fun tambahFoto(isian: IsianPemeran, uri: android.net.Uri) {
        if (isian.kerja != null) return
        isian.kerja = "Menyiapkan foto…"
        viewModelScope.launch {
            try {
                val siap = withContext(Dispatchers.IO) { siapkanFoto(Reel.app, uri) }
                isian.siap[siap.foto.id] = siap
                isian.foto = (isian.foto + siap.foto).take(MAKS_FOTO_ORANG)
            } catch (e: CancellationException) {
                throw e
            } catch (e: FotoDitolak) {
                tampilkan(e.message!!)
            } catch (_: Exception) {
                tampilkan("Gambar tidak bisa dibuka. Pilih gambar lain.")
            } catch (_: OutOfMemoryError) {
                tampilkan("Gambar terlalu besar untuk HP ini. Pilih gambar lain.")
            } finally {
                isian.kerja = null
            }
        }
    }

    /** Foto utama ukuran sedang: dari HP bila baru dipilih, selain itu dari server. */
    private suspend fun gambarUtama(isian: IsianPemeran, foto: FotoOrang): Bitmap = withContext(Dispatchers.IO) {
        val berkas = isian.siap[foto.id]?.berkas?.get("sedang")
        val isi = berkas?.readBytes() ?: Reel.jaringan.unduhWorker(jalurFoto(foto.id, "sedang"))
        checkNotNull(android.graphics.BitmapFactory.decodeByteArray(isi, 0, isi.size)) { "Foto tidak bisa dibuka" }
    }

    /** Buka pemotong foto bulat dari foto utama. */
    fun aturBulat(isian: IsianPemeran) {
        val utama = isian.foto.firstOrNull() ?: return
        if (isian.kerja != null) return
        isian.kerja = "Membuka foto…"
        viewModelScope.launch {
            try {
                tempat = Tempat.Potong(isian.id, gambarUtama(isian, utama), Tempat.UbahPemeran(isian))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tangani(e)
            } finally {
                isian.kerja = null
            }
        }
    }

    /** Unggah foto baru, simpan datanya, lalu perbarui foto bulat bila foto utamanya berganti. */
    fun simpanPemeran(isian: IsianPemeran) {
        if (sibuk || isian.kerja != null) return
        sibuk = true
        viewModelScope.launch {
            try {
                val baru = isian.foto.mapNotNull { isian.siap[it.id] }
                baru.forEachIndexed { i, s ->
                    isian.kerja = "Mengunggah foto ${i + 1} dari ${baru.size}…"
                    for ((ukuran, berkas) in s.berkas) if (s.terkirim.add(ukuran)) try {
                        val jenis = if (ukuran == "asli") s.jenis else "image/webp"
                        Reel.jaringan.workerMentah("PUT", jalurFoto(s.foto.id, ukuran), berkas.asRequestBody(jenis.toMediaType()))
                    } catch (e: Throwable) {
                        s.terkirim -= ukuran
                        throw e
                    }
                }
                isian.kerja = "Menyimpan…"
                val foto = JSONArray(isian.foto.map { badan("id" to it.id, "w" to it.lebar, "h" to it.tinggi) })
                Reel.jaringan.worker("/v1/person", badan("id" to isian.id, "bio" to isian.bio.trim(), "alias" to JSONArray(isian.alias), "photos" to foto))
                val utama = isian.foto.firstOrNull()
                // Foto bulat yang sudah ada sebelum foto pertama dipasang sendiri, jadi tidak ditimpa.
                val avatar = db.label[isian.id]?.avatar
                if (utama == null) {
                    if (avatar != null && isian.awal.foto.isNotEmpty()) Reel.jaringan.worker("/v1/avatar", badan("label_id" to isian.id, "data" to null))
                } else if (isian.bulatDari != utama.id && (avatar == null || isian.awal.foto.firstOrNull().let { it != null && it.id != utama.id })) {
                    val g = gambarUtama(isian, utama)
                    val bulat = withContext(Dispatchers.Default) { fotoBulat(g, kotakBulat(g.width, g.height), g.hasAlpha()) }
                    Reel.jaringan.worker("/v1/avatar", badan("label_id" to isian.id, "data" to java.util.Base64.getEncoder().encodeToString(bulat)))
                }
                if ((tempat as? Tempat.UbahPemeran)?.isian === isian) tempat = isian.asal
                sinkron()
                tampilkan("${sebutan(isian.jenis).replaceFirstChar(Char::uppercase)} disimpan")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is GalatServer && e.kode == 409) isian.siap.values.forEach { it.terkirim.clear() }
                // Isian tetap terbuka, jadi tinggal tekan Simpan lagi; foto yang sudah terkirim tidak diulang.
                if (!serverLama(e, SERVER_LAMA_PEMERAN)) tangani(e)
            } finally {
                isian.kerja = null
                sibuk = false
            }
        }
    }

    /** [jpeg] null = hapus foto. */
    fun kirimFoto(id: Int, jpeg: ByteArray?) = kirim(
        "/v1/avatar", listOf(badan("label_id" to id, "data" to jpeg?.let { java.util.Base64.getEncoder().encodeToString(it) })),
        if (jpeg == null) "Foto dihapus" else "Foto disimpan",
    ) {
        (tempat as? Tempat.Potong)?.let {
            (it.kembali as? Tempat.UbahPemeran)?.isian?.let { i -> i.bulatDari = i.foto.firstOrNull()?.id }
            tempat = it.kembali
        }
    }

    fun lihatKreator(id: Int) {
        saring = Saring(label = setOf(id))
        cari = ""
        folder = ""
        dariKreator = true
        tempat = Tempat.Daftar
    }
}
