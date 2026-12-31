package io.github.cafeisekai.reelmaster.browser

import android.content.Context
import android.net.Uri
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.remoter.KeadaanRemoter
import io.github.cafeisekai.reelmaster.remoter.Tampil
import io.github.cafeisekai.reelmaster.jaringan.pesanPemakai
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Satu tab. Diubah hanya dari thread utama. [url] kosong = halaman awal. */
class TabWeb(val id: Int, url: String = "") {
    var url by mutableStateOf(url)
    var judul by mutableStateOf("")
    /** 0-100; 100 = selesai dimuat. */
    var progres by mutableIntStateOf(100)
    var bisaMundur by mutableStateOf(false)
    var bisaMaju by mutableStateOf(false)
    var aman by mutableStateOf(false)
    var desktop by mutableStateOf(false)
    /** Halaman gagal dibuka, dalam kata pemakai. */
    var galat by mutableStateOf<String?>(null)
    /** Jumlah yang diblokir uBlock Origin di halaman ini, menurut lencananya. */
    var diblokir by mutableStateOf("")
    /** Dibuka oleh halaman lain; Kembali di halaman pertamanya menutup tab ini. */
    var anak = false
    /** Tab yang membuka tab ini. */
    var induk: TabWeb? = null
    /** Halaman yang benar-benar tampil. Kosong = belum ada, misalnya karena alamatnya ternyata file. */
    var halaman = ""
    /** Dibuka situs dan belum jelas isinya halaman atau file, jadi belum diperlihatkan. */
    var menunggu = false
    /** Layanan berbagi yang halamannya memang mau dibuka di tab ini, jadi tidak ditawarkan ke Remoter lagi. */
    var dibuka: String? = null

    /** Gambar halaman terakhir terlihat, untuk peralihan antartab. Hanya di RAM. */
    var potret by mutableStateOf<ImageBitmap?>(null)

    val nama get() = judul.ifBlank { url.ifBlank { "Tab baru" } }
}

private const val TUNGGU_TAB = 2500L
private const val TUNGGU_AKUN = 1500L
/** Gambar halaman disimpan untuk tab sejauh ini dari yang aktif; satu gambar sekitar 6 MB. */
private const val JANGKAUAN_POTRET = 3

/** Mesin browser. Dipisah supaya layarnya bisa diuji tanpa Firefox. */
interface MesinWeb {
    fun buka(tab: TabWeb, url: String)
    fun muatUlang(tab: TabWeb)
    fun berhenti(tab: TabWeb)
    fun mundur(tab: TabWeb)
    fun maju(tab: TabWeb)
    fun tutup(tab: TabWeb)
    fun modeDesktop(tab: TabWeb)
    fun keluarLayarPenuh(tab: TabWeb)
    /** Tab yang sedang terlihat; null = layar browser ditutup. */
    fun tampilkan(tab: TabWeb?)
    /** Ambil gambar [tab] yang sedang terlihat ke [TabWeb.potret]. False = isinya belum tergambar. */
    suspend fun potret(tab: TabWeb): Boolean
    /** Jendela kecil uBlock Origin untuk tab ini. */
    fun bukaPerisai(tab: TabWeb)
    fun setelanPerisai()
    suspend fun kuki(url: String): String
    suspend fun ua(tab: TabWeb): String
    suspend fun hapusData()

    @Composable fun Halaman(tab: TabWeb, modifier: Modifier)
    @Composable fun Perisai(modifier: Modifier)
}

/** Link yang siap dikirim ke Remoter. [berkas] = browser sudah memastikan isinya file, bukan halaman. */
data class Tangkapan(
    val link: String, val nama: String, val ukuran: Long = 0, val berkas: Boolean = false,
    val kuki: String = "", val ua: String = "", val rujukan: String = "",
) {
    /** Mega, Gofile, dan sejenisnya: mesin mengunduh sendiri dari alamat halamannya. */
    val layanan get() = if (berkas) null else layananBerbagi(link)

    /** Isian `akses` di POST /api/jobs, atau null bila tidak ada yang perlu dibawa. */
    fun akses(sertakanKuki: Boolean): JSONObject? {
        val o = JSONObject()
        if (sertakanKuki && kuki.isNotEmpty()) o.put("kuki", kuki)
        if (ua.isNotEmpty()) o.put("ua", ua)
        if (rujukan.isNotEmpty()) o.put("rujukan", rujukan)
        return if (o.length() == 0) null else o.put("berkas", berkas)
    }

    /** Cookie tidak boleh ikut tercetak di log. */
    override fun toString() = "Tangkapan($nama)"
}

/** Link, gambar, atau video yang ditekan lama. */
data class Tekanan(val link: String?, val media: String?, val judul: String)

/** Pertanyaan dari halaman web (alert, pilihan, isian). Tepat satu dari [jawab] dan [batal] dipanggil. */
class Pertanyaan(
    val judul: String, val teks: String, val jenis: Jenis, val awal: String = "", val pilihan: List<Opsi> = emptyList(),
    val hanyaSandi: Boolean = false, val jawab: (List<String>) -> Unit, val batal: () -> Unit,
) {
    enum class Jenis { PESAN, YAKIN, TEKS, SATU, BANYAK, MASUK }
    data class Opsi(val id: String, val teks: String, val terpilih: Boolean = false, val mati: Boolean = false, val judul: Boolean = false)
}

data class Favorit(val url: String, val judul: String)

/** Isi ketikan di bilah alamat menjadi alamat. Yang bukan alamat dicari di Google. */
fun alamatDari(teks: String): String {
    val t = teks.trim()
    return when {
        t.isEmpty() -> ""
        Regex("(?i)https?://\\S+").matches(t) -> t
        Regex("(?i)(localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?(/\\S*)?").matches(t) -> "http://$t"
        Regex("(?i)[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)*\\.[\\p{L}]{2,}(:\\d+)?([/?#]\\S*)?").matches(t) -> "https://$t"
        else -> "https://www.google.com/search?q=" + URLEncoder.encode(t, "UTF-8")
    }
}

/** Nama file dari header Content-Disposition, atau dari ujung alamatnya. */
fun namaBerkas(url: String, disposisi: String?): String {
    val d = disposisi.orEmpty()
    val rapi = { s: String -> s.substringAfterLast('/').substringAfterLast('\\').trim() }
    Regex("(?i)filename\\*\\s*=\\s*[\\w-]*'[^']*'([^;]+)").find(d)?.let { m ->
        runCatching { URLDecoder.decode(m.groupValues[1].trim().trim('"').replace("+", "%2B"), "UTF-8") }.getOrNull()?.let(rapi)?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    Regex("(?i)filename\\s*=\\s*(\"((?:[^\"\\\\]|\\\\.)*)\"|[^;]+)").find(d)?.let { m ->
        rapi(m.groupValues[2].ifEmpty { m.groupValues[1] }.replace("\\\"", "\"").trim('"')).takeIf { it.isNotEmpty() }?.let { return it }
    }
    val ujung = url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfter("://").substringAfterLast('/', "")
    return runCatching { URLDecoder.decode(ujung.replace("+", "%2B"), "UTF-8") }.getOrDefault(ujung).ifEmpty { Uri.parse(url).host ?: url }
}

/** "situs.com" tanpa www, untuk judul dan keterangan. */
fun situs(url: String): String = Uri.parse(url).host?.removePrefix("www.") ?: url

/** Badan POST /api/jobs untuk semua [isi] dalam satu job. */
fun badanJob(isi: List<Tangkapan>, sertakanKuki: Boolean): JSONObject {
    val akses = JSONObject()
    isi.forEach { t -> t.akses(sertakanKuki)?.let { akses.put(t.link, it) } }
    return JSONObject().put("links", JSONArray(isi.map { it.link })).put("alat", "otomatis").apply { if (akses.length() > 0) put("akses", akses) }
}

/** Keadaan browser; bertahan saat pindah tab aplikasi dan putar layar. */
object KeadaanBrowser {
    var mesin: MesinWeb = MesinGecko
    val tabs = mutableStateListOf<TabWeb>()
    var aktif by mutableStateOf<TabWeb?>(null)
    var layarPenuh by mutableStateOf(false)
    var daftarTab by mutableStateOf(false)
    var perisai by mutableStateOf(false)
    var perisaiSiap by mutableStateOf(false)
    var galatPerisai by mutableStateOf<String?>(null)

    var tangkapan by mutableStateOf<Tangkapan?>(null)
    var sertakanKuki by mutableStateOf(true)
    val terkumpul = mutableStateListOf<Tangkapan>()
    var lihatTerkumpul by mutableStateOf(false)
    var mengirim by mutableStateOf(false)
    var galatKirim by mutableStateOf<String?>(null)
    var tekanan by mutableStateOf<Tekanan?>(null)
    /** Untuk link di [tangkapan] yang layanannya butuh akun; null = masih diperiksa atau tidak perlu. */
    var statusAkun by mutableStateOf<StatusAkun?>(null)
    /** Ditawarkan lagi begitu pemakai selesai masuk akun. */
    private var tungguAkun: Tangkapan? = null
    private var tugasAkun: Job? = null
    /** Tab yang masih ditutupi gambarnya sampai Firefox selesai menggambar halamannya. */
    var sampul by mutableStateOf<TabWeb?>(null)
    /** Bilah alamat sedang diisi. */
    var mengetik by mutableStateOf(false)
    var manajerSandi by mutableStateOf(false)
    var tawaranSandi by mutableStateOf<TawaranSandi?>(null)
    var pilihanSandi by mutableStateOf<PilihanSandi?>(null)
    val tanya = mutableStateListOf<Pertanyaan>()
    var favorit by mutableStateOf<List<Favorit>>(emptyList())
    var pesan = SnackbarHostState()
    private var nomor = 0
    private var dimuat = false

    private fun sp() = Reel.app.getSharedPreferences("reel_browser", Context.MODE_PRIVATE)

    /** Tab dari pemakaian sebelumnya dibuka lagi, tetapi baru dimuat saat dilihat. */
    fun mulai() {
        if (dimuat) return
        dimuat = true
        favorit = bacaFavorit(sp().getString("favorit", null))
        val lama = runCatching { JSONArray(sp().getString("tab", "[]")) }.getOrDefault(JSONArray())
        for (i in 0 until minOf(lama.length(), 20)) tabs += TabWeb(++nomor, lama.optString(i))
        aktif = tabs.getOrNull(sp().getInt("aktif", 0)) ?: tabs.lastOrNull() ?: tabBaru()
    }

    private fun bacaFavorit(teks: String?): List<Favorit> = runCatching {
        val a = JSONArray(teks ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Favorit(o.getString("url"), o.optString("judul")) } }
    }.getOrDefault(emptyList())

    fun ingatTab() = sp().edit {
        putString("tab", JSONArray(tabs.map { it.url }.filter { it.startsWith("http") }).toString())
        putInt("aktif", tabs.filter { it.url.startsWith("http") }.indexOf(aktif).coerceAtLeast(0))
    }

    fun tabBaru(url: String = "", anak: Boolean = false): TabWeb {
        val t = TabWeb(++nomor).also { it.anak = anak }
        tabs += t
        aktif = t
        daftarTab = false
        if (url.isNotEmpty()) buka(url)
        return t
    }

    /** Tab yang diminta situs. Baru diperlihatkan setelah isinya terbukti halaman, atau bila jawabannya lama. */
    fun tabAnak(induk: TabWeb): TabWeb {
        val t = TabWeb(++nomor)
        t.anak = true
        t.induk = induk
        t.menunggu = true
        tabs += t
        Reel.lingkup.launch(Dispatchers.Main) {
            delay(TUNGGU_TAB)
            perlihatkan(t)
        }
        return t
    }

    fun perlihatkan(t: TabWeb) {
        if (!t.menunggu || t !in tabs) return
        t.menunggu = false
        if (aktif === t.induk) aktif = t
    }

    /** Dipanggil mesin saat halaman di [t] berganti. */
    fun sampai(t: TabWeb, url: String) {
        if (t.halaman != url) t.potret = null
        t.url = url
        t.halaman = url
        t.galat = null
        if (layananBerbagi(url) != t.dibuka) t.dibuka = null
        perlihatkan(t)
        ingatTab()
        periksaAkun(t)
    }

    /** Pemakai mungkin baru masuk akun di halaman ini: cookie yang dibutuhkan VPS disalin sendiri. */
    fun periksaAkun(t: TabWeb) {
        val url = t.halaman
        val a = AKUN.firstOrNull { it.punya(url) } ?: return
        tugasAkun?.cancel()
        tugasAkun = Reel.lingkup.launch(Dispatchers.Main) {
            delay(TUNGGU_AKUN)
            val baru = try {
                SambunganAkun.sambungkan(a, url)
            } catch (_: IOException) {
                return@launch // dicoba lagi di halaman berikutnya, atau saat linknya dikirim
            }
            if (baru == true) beriTahu("Akun ${a.nama} tersambung ke VPS")
            val t2 = tungguAkun?.takeIf { it.layanan == a.nama && baru != null } ?: return@launch
            tungguAkun = null
            tawarkan(t2)
        }
    }

    /** Buka halaman masuk akun; link [t] ditawarkan lagi setelahnya. */
    fun masukAkun(t: Tangkapan, a: AkunLayanan) {
        val asal = aktif
        tangkapan = null
        tungguAkun = t
        tabBaru(a.masuk, anak = true).induk = asal
    }

    private fun tawarkan(t: Tangkapan) {
        galatKirim = null
        sertakanKuki = true
        statusAkun = null
        tangkapan = t
        val a = AKUN.firstOrNull { it.nama == t.layanan && perluAkun(it.nama) } ?: return
        Reel.lingkup.launch(Dispatchers.Main) {
            val s = try { SambunganAkun.status(a, t.link) } catch (_: IOException) { null }
            if (tangkapan === t) statusAkun = s
        }
    }

    /** Tab di kiri (-1) atau kanan (1) yang sedang tampil, atau null di ujung. */
    fun sebelah(arah: Int): TabWeb? = tabs.filter { !it.menunggu }.let { it.getOrNull(it.indexOf(aktif) + arah) }

    fun simpanPotret(t: TabWeb, gambar: ImageBitmap) {
        t.potret = gambar
        val i = tabs.indexOf(aktif)
        tabs.forEachIndexed { j, lain -> if (abs(j - i) > JANGKAUAN_POTRET) lain.potret = null }
    }

    /** [digeser] = halamannya sudah terlihat di samping, jadi ditutupi gambarnya sampai siap walau gambarnya belum ada. */
    fun pilih(t: TabWeb, digeser: Boolean = false) {
        if (t !== aktif) sampul = t.takeIf { digeser || it.potret != null }
        t.menunggu = false
        aktif = t
        daftarTab = false
        ingatTab()
    }

    fun tutup(t: TabWeb) {
        val i = tabs.indexOf(t)
        if (i < 0) return
        pilihanSandi?.takeIf { it.tab === t }?.batal?.invoke()
        mesin.tutup(t)
        tabs.removeAt(i)
        if (aktif === t) aktif = t.induk?.takeIf { it in tabs } ?: tabs.getOrNull(i - 1) ?: tabs.firstOrNull() ?: tabBaru()
        ingatTab()
    }

    fun buka(teks: String) {
        val url = alamatDari(teks)
        val t = aktif ?: return
        if (url.isEmpty()) return
        t.galat = null
        t.url = url
        mesin.buka(t, url)
    }

    /** Tombol Kembali: true bila sudah ditangani di dalam browser. */
    fun mundur(): Boolean {
        val t = aktif ?: return false
        when {
            layarPenuh -> mesin.keluarLayarPenuh(t)
            t.bisaMundur -> mesin.mundur(t)
            t.anak && tabs.size > 1 -> tutup(t)
            else -> return false
        }
        return true
    }

    // ---------- sandi ----------

    /** Firefox melihat pemakai masuk akun. */
    fun tawarkanSandi(s: SandiWeb) {
        SimpananSandi.tawaran(s)?.let { tawaranSandi = it }
    }

    // ---------- favorit ----------

    fun favoritkah(url: String) = favorit.any { it.url == url }

    fun ubahFavorit(url: String, judul: String) {
        favorit = if (favoritkah(url)) favorit.filter { it.url != url } else favorit + Favorit(url, judul.ifBlank { situs(url) })
        sp().edit { putString("favorit", JSONArray(favorit.map { JSONObject().put("url", it.url).put("judul", it.judul) }).toString()) }
    }

    // ---------- menangkap dan mengirim link ----------

    /**
     * Dipanggil sebelum [tab] membuka [url]. True = jangan dibuka: itu link berbagi yang dikenal mesin, jadi ditawarkan ke Remoter.
     * Yang diketik sendiri, dipilih lewat "Buka halamannya", dan perpindahan di dalam layanan yang sama tetap dibuka.
     */
    fun cegat(tab: TabWeb, url: String, langsung: Boolean): Boolean {
        val nama = layananBerbagi(url) ?: return false
        val asal = tab.halaman.ifEmpty { tab.induk?.halaman.orEmpty() }
        if (langsung || tab.dibuka == nama || layananBerbagi(asal) == nama || (asal.isNotEmpty() && situs(asal) == situs(url))) {
            tab.dibuka = nama
            return false
        }
        tab.progres = 100
        tangkap(url, url.substringAfter("://"), 0, false, tab, dicegat = true)
        return true
    }

    /** Halaman layanan dibuka di tab sendiri; Kembali menutupnya dan pulang ke halaman asal. */
    fun bukaHalaman(t: Tangkapan) {
        val asal = aktif
        tangkapan = null
        tabBaru(t.link, anak = true).induk = asal
    }

    /** Browser mendapat file: tawarkan ke Remoter. File yang hanya ada di dalam halaman tidak punya alamat untuk VPS. */
    fun tangkap(link: String, nama: String, ukuran: Long, berkas: Boolean, tab: TabWeb?, dicegat: Boolean = false) {
        val induk = tab?.induk?.takeIf { it in tabs }
        val tanpaHalaman = tab != null && tab.halaman.isEmpty()
        val asal = when {
            tab == null -> ""
            tanpaHalaman -> induk?.halaman.orEmpty()
            tab.url != tab.halaman -> "" // alamatnya diketik sendiri
            else -> tab.halaman
        }
        val rujukan = asal.takeIf { it.startsWith("http") && it != link }.orEmpty()
        // Tab yang ternyata cuma berisi file ditutup; tab lain kembali menunjukkan halaman yang memang tampil.
        val tutupTab = (berkas || dicegat) && tanpaHalaman && induk != null
        if ((berkas || dicegat) && tab != null && !tutupTab) tab.url = tab.halaman
        Reel.lingkup.launch(Dispatchers.Main) {
            if (tutupTab) tutup(tab)
            if (!link.startsWith("http")) {
                // Mega merakit filenya di dalam halaman, tetapi mesin bisa mengunduh dari alamat halamannya.
                if (layananBerbagi(asal) != null) tawarkan(Tangkapan(asal, nama))
                else beriTahu("File ini dibuat di dalam halaman, jadi tidak punya link untuk VPS")
                return@launch
            }
            // Mesin membuka layanan ini dengan caranya sendiri, jadi cookie browser tidak perlu ikut.
            val t = if (!berkas && layananBerbagi(link) != null) Tangkapan(link, nama) else Tangkapan(link, nama, ukuran, berkas, mesin.kuki(link), (if (tutupTab) induk else tab)?.let { mesin.ua(it) }.orEmpty(), rujukan)
            tawarkan(t)
        }
    }

    fun kumpulkan(t: Tangkapan) {
        terkumpul.removeAll { it.link == t.link }
        terkumpul += if (sertakanKuki) t else t.copy(kuki = "")
        tangkapan = null
    }

    /** Buka formulir Cloud Transfer berisi [isi]; setelah dikirim kembali ke sini. */
    fun kirimKeCloud(isi: List<Tangkapan>) {
        if (mengirim || isi.isEmpty()) return
        KeadaanRemoter.transfer.terima(isi, sertakanKuki)
        tangkapan = null
        lihatTerkumpul = false
        KeadaanRemoter.tampil = Tampil.TambahTransfer
    }

    /** Satu job berisi semua [isi]. */
    fun kirim(isi: List<Tangkapan>) {
        if (mengirim || isi.isEmpty()) return
        mengirim = true
        galatKirim = null
        val badan = badanJob(isi, sertakanKuki)
        val adaKuki = isi.any { it.kuki.isNotEmpty() } && sertakanKuki
        Reel.lingkup.launch {
            // Cookie akunnya harus sudah di VPS sebelum job mulai mengunduh.
            for (t in isi) AKUN.firstOrNull { it.nama == t.layanan }?.let { a -> try { withContext(Dispatchers.Main) { SambunganAkun.sambungkan(a, t.link) } } catch (_: IOException) { } }
            val hasil = try {
                Result.success(Reel.jaringan.vps("/api/jobs", badan))
            } catch (e: IOException) {
                Result.failure(e)
            }
            withContext(Dispatchers.Main) {
                mengirim = false
                hasil.onFailure { galatKirim = (it as IOException).pesanPemakai() }
                hasil.onSuccess { r ->
                    terkumpul.removeAll { t -> isi.any { it.link == t.link } }
                    tangkapan = null
                    lihatTerkumpul = false
                    val id = r.optInt("id")
                    beriTahu(
                        "Job #$id masuk antrean." + if (adaKuki && !r.optBoolean("akses")) " Cookie tidak ikut: mesin VPS perlu diperbarui." else "",
                        "Isi formulir",
                    ) { KeadaanRemoter.bukaFormulir(id, dariBrowser = true) }
                }
            }
        }
    }

    fun beriTahu(teks: String, tombol: String? = null, aksi: () -> Unit = {}) {
        Reel.lingkup.launch(Dispatchers.Main) {
            pesan.currentSnackbarData?.dismiss()
            if (pesan.showSnackbar(teks, tombol, duration = if (tombol == null) SnackbarDuration.Short else SnackbarDuration.Long) == SnackbarResult.ActionPerformed) aksi()
        }
    }

    /** Cookie, sandi yang tersimpan di situs, cache, dan tab. Favorit tetap ada. */
    fun hapusData() {
        Reel.lingkup.launch(Dispatchers.Main) {
            tabs.toList().forEach { mesin.tutup(it) }
            tabs.clear()
            terkumpul.clear()
            SambunganAkun.lupakan() // salinannya di VPS tetap ada sampai dihapus dari Config sumber
            tangkapan = null
            mesin.hapusData()
            tabBaru()
            ingatTab()
            beriTahu("Data browser dihapus")
        }
    }

    fun kosongkan() {
        tabs.clear()
        aktif = null
        layarPenuh = false
        daftarTab = false
        perisai = false
        perisaiSiap = false
        galatPerisai = null
        tangkapan = null
        terkumpul.clear()
        lihatTerkumpul = false
        mengirim = false
        galatKirim = null
        tekanan = null
        statusAkun = null
        tungguAkun = null
        tugasAkun?.cancel()
        sampul = null
        mengetik = false
        manajerSandi = false
        tawaranSandi = null
        pilihanSandi = null
        SimpananSandi.lupakanIngatan()
        tanya.clear()
        favorit = emptyList()
        pesan = SnackbarHostState()
        dimuat = false
    }
}
