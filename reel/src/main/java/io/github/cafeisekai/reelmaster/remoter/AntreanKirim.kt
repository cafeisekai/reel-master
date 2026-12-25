package io.github.cafeisekai.reelmaster.remoter

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.teksUkuran
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException

/** Berkas dari file:// atau content://. */
class SumberAndroid(private val konteks: Context) : SumberBerkas {
    /** Nama, ukuran, dan waktu ubah. Melempar bila tidak bisa dibaca. */
    fun keterangan(uri: Uri): BerkasKirim {
        if (uri.scheme == "file") {
            val f = File(uri.path!!)
            if (!f.isFile) throw IOException("${f.name} tidak ada")
            return BerkasKirim(uri.toString(), f.name, f.length(), f.lastModified())
        }
        var nama = uri.lastPathSegment?.substringAfterLast('/') ?: "berkas"
        var ukuran = -1L
        var diubah = 0L
        (konteks.contentResolver.query(uri, null, null, null, null) ?: throw IOException("$nama tidak ada")).use { c ->
            if (!c.moveToFirst()) throw IOException("$nama tidak ada")
            fun kolom(k: String) = c.getColumnIndex(k).takeIf { it >= 0 && !c.isNull(it) }
            kolom(OpenableColumns.DISPLAY_NAME)?.let { nama = c.getString(it) }
            kolom(OpenableColumns.SIZE)?.let { ukuran = c.getLong(it) }
            kolom(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let { diubah = c.getLong(it) }
        }
        if (ukuran < 0) {
            ukuran = konteks.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }
        return BerkasKirim(uri.toString(), nama, ukuran, diubah)
    }

    override fun periksa(b: BerkasKirim): String? {
        val kini = try {
            keterangan(Uri.parse(b.uri))
        } catch (_: SecurityException) {
            return "Izin membaca ${b.nama} sudah hilang. Pilih lagi lewat tombol + di Remoter."
        } catch (_: Exception) {
            return "${b.nama} tidak ada lagi di HP."
        }
        val berubah = kini.ukuran != b.ukuran || (b.diubah != 0L && kini.diubah != 0L && kini.diubah != b.diubah)
        return if (berubah) "${b.nama} berubah sejak dipilih. Kirim ulang file yang baru." else null
    }

    override fun buka(b: BerkasKirim, posisi: Long): InputStream {
        val uri = Uri.parse(b.uri)
        val masuk = if (uri.scheme == "file") File(uri.path!!).inputStream() else konteks.contentResolver.openInputStream(uri)!!
        var sisa = posisi
        while (sisa > 0) {
            val n = masuk.skip(sisa)
            if (n <= 0) {
                if (masuk.read() < 0) break
                sisa--
            } else sisa -= n
        }
        return masuk
    }
}

private class MenungguWifi : IOException("Menunggu Wi-Fi")

/** Antrean kiriman file, tersimpan di HP. Satu kiriman berjalan pada satu waktu. */
object AntreanKirim {
    private const val KERJA = "reel_kirim"
    private val daftar = MutableStateFlow<List<Kiriman>>(emptyList())
    private var dimuat = false

    /** Pekerja lama bisa belum berhenti saat penggantinya mulai. */
    private val giliran = Mutex()

    /** Byte terkirim kiriman yang sedang berjalan: (kode, byte). */
    private val jalan = MutableStateFlow<Pair<String, Long>?>(null)
    val berjalan: StateFlow<Pair<String, Long>?> = jalan

    /** Job hasil kiriman yang baru selesai, untuk disorot di daftar. */
    val jobBaru = MutableStateFlow<Int?>(null)

    private fun sp() = Reel.app.getSharedPreferences("reel_kirim", Context.MODE_PRIVATE)

    @Synchronized
    fun aliran(): StateFlow<List<Kiriman>> {
        if (!dimuat) {
            dimuat = true
            daftar.value = runCatching { JSONArray(sp().getString("antrean", "[]")).objek().map(Kiriman::dari) }.getOrDefault(emptyList())
        }
        return daftar
    }

    private fun tulis(baru: List<Kiriman>) {
        sp().edit(commit = true) { putString("antrean", JSONArray(baru.map { it.keJson() }).toString()) }
        daftar.value = baru
    }

    /** Untuk uji: baca ulang dari simpanan seperti setelah proses mati. */
    @Synchronized
    internal fun lupakanIngatan() {
        dimuat = false
        daftar.value = emptyList()
        jalan.value = null
        jobBaru.value = null
    }

    @Synchronized
    fun tambah(berkas: List<BerkasKirim>, batch: String?, preset: String?, hardsub: Boolean?): Kiriman {
        val k = Kiriman(UUID.randomUUID().toString(), berkas, batch, preset, hardsub)
        tulis(aliran().value + k)
        jadwalkan()
        return k
    }

    @Synchronized
    fun simpan(k: Kiriman): Boolean {
        val kini = aliran().value
        if (kini.none { it.kode == k.kode }) return false
        tulis(kini.map { if (it.kode == k.kode) k else it })
        return true
    }

    @Synchronized
    private fun buang(kode: String): Kiriman? {
        val k = aliran().value.firstOrNull { it.kode == kode } ?: return null
        tulis(daftar.value - k)
        lepasIzin(k)
        return k
    }

    /** Izin baca yang disimpan dikembalikan bila tidak ada kiriman lain yang memakainya. */
    private fun lepasIzin(k: Kiriman) {
        val dipakai = daftar.value.flatMap { it.berkas }.map { it.uri }.toSet()
        for (b in k.berkas) if (b.uri.startsWith("content:") && b.uri !in dipakai) {
            runCatching { Reel.app.contentResolver.releasePersistableUriPermission(Uri.parse(b.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    /** Batal oleh pemakai: hilang dari antrean, pengirimannya dihentikan, sisa di server dibuang. */
    fun batal(kode: String) {
        val k = buang(kode) ?: return
        k.id?.let { id -> Reel.lingkup.launch { Pengirim.batalkanDiServer(id) } }
    }

    /** Coba lagi setelah berhenti karena galat. [tanpaBatch] bila ID batch-nya ditolak. */
    fun ulang(kode: String, tanpaBatch: Boolean = false) {
        val k = aliran().value.firstOrNull { it.kode == kode } ?: return
        simpan(k.copy(galat = null, batch = if (tanpaBatch) null else k.batch))
        jadwalkan(ganti = true)
    }

    fun jaringanBerbayar() = Reel.app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true

    /** [ganti] = syaratnya berubah (hanya Wi-Fi, coba lagi): mulai pekerja baru. */
    fun jadwalkan(ganti: Boolean = false) {
        if (aliran().value.none { it.galat == null }) return
        // WorkManager belum siap di uji JVM; di aplikasi selalu siap.
        val wm = runCatching { WorkManager.getInstance(Reel.app) }.getOrNull() ?: return
        val jaringan = if (Reel.setelan.hanyaWifi.nilai) NetworkType.UNMETERED else NetworkType.CONNECTED
        val kerja = OneTimeWorkRequestBuilder<PekerjaKirim>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(jaringan).build())
            .build()
        val aturan = when {
            !ganti && jalan.value != null -> ExistingWorkPolicy.APPEND_OR_REPLACE
            // Tidak ada yang berjalan: ganti juga pekerja yang sedang menunggu giliran coba lagi.
            else -> ExistingWorkPolicy.REPLACE
        }
        wm.enqueueUniqueWork(KERJA, aturan, kerja)
    }

    /**
     * Mengerjakan antrean sampai habis. false = jaringan belum memungkinkan, jadwalkan lagi.
     * [lapor] dipanggil untuk notifikasi kemajuan.
     */
    suspend fun jalankan(
        sumber: SumberBerkas,
        jeda: List<Long>? = null,
        lapor: suspend (Kiriman, Long) -> Unit = { _, _ -> },
    ): Boolean = giliran.withLock {
        while (true) {
            val k = aliran().value.firstOrNull { it.galat == null } ?: break
            try {
                val job = satu(k, sumber, jeda, lapor) ?: continue // dibatalkan
                buang(k.kode)
                jobBaru.value = job
                PekerjaJob.atur(Reel.app, true) // supaya kabar job ini sampai walau aplikasi tidak dibuka
                beriTahu("Kiriman sampai di VPS", "${ringkas(k)} menjadi job #$job", job)
            } catch (e: GalatKirim) {
                if (e.tamat) aliran().value.firstOrNull { it.kode == k.kode }?.id?.let { Pengirim.batalkanDiServer(it) }
                val kini = aliran().value.firstOrNull { it.kode == k.kode } ?: continue
                simpan(kini.copy(galat = e.message, tamat = e.tamat, id = if (e.tamat) null else kini.id))
                beriTahu("Kiriman berhenti", e.message!!, null)
            } catch (e: IOException) {
                return@withLock false
            } catch (e: JSONException) {
                simpan((aliran().value.firstOrNull { it.kode == k.kode } ?: continue).copy(galat = "Jawaban server tidak dikenali"))
            } finally {
                jalan.value = null
            }
        }
        true
    }

    /** Satu kiriman, berhenti seketika bila dihapus dari antrean. null = dibatalkan. */
    private suspend fun satu(k: Kiriman, sumber: SumberBerkas, jeda: List<Long>?, lapor: suspend (Kiriman, Long) -> Unit): Int? = coroutineScope {
        jalan.value = k.kode to 0L
        var laporTerakhir = 0L
        val kemajuan = { terkirim: Long, _: Long -> if (jalan.value?.first == k.kode) jalan.value = k.kode to terkirim }
        val bolehKirim = { if (Reel.setelan.hanyaWifi.nilai && jaringanBerbayar()) throw MenungguWifi() }
        val pengirim = if (jeda == null) Pengirim(sumber, ::simpan, kemajuan, bolehKirim)
        else Pengirim(sumber, ::simpan, kemajuan, bolehKirim, jeda)
        val kerja = async {
            try {
                pengirim.kirim(k)
            } catch (_: KirimanDibatalkan) {
                null
            }
        }
        val penjaga = launch {
            aliran().first { a -> a.none { it.kode == k.kode } }
            kerja.cancel()
        }
        val notif = launch {
            jalan.collect { v ->
                val kini = System.currentTimeMillis()
                if (v != null && kini - laporTerakhir >= 1000) {
                    laporTerakhir = kini
                    lapor(k, v.second)
                }
            }
        }
        try {
            kerja.join()
            if (kerja.isCancelled && aliran().value.none { it.kode == k.kode }) null else kerja.await()
        } finally {
            penjaga.cancel()
            notif.cancel()
        }
    }

    fun ringkas(k: Kiriman) = if (k.berkas.size == 1) k.berkas[0].nama else "${k.berkas.size} file"

    private fun beriTahu(judul: String, teks: String, job: Int?) {
        Notifikasi.siapkan(Reel.app)
        Notifikasi.tampilkan(Reel.app, "kirim", job ?: 0, Notifikasi.susun(Reel.app, Notifikasi.KANAL_KIRIM, judul, teks, job).setAutoCancel(true).build())
    }
}

/** Layanan depan (lewat WorkManager) yang mengerjakan [AntreanKirim]. */
class PekerjaKirim(konteks: Context, params: WorkerParameters) : CoroutineWorker(konteks, params) {
    private val aksiBatal = "${konteks.packageName}.BATAL_KIRIM.$id"

    private fun info(k: Kiriman?, terkirim: Long): ForegroundInfo {
        Notifikasi.siapkan(applicationContext)
        val total = k?.total ?: 0
        val persen = if (total > 0) (terkirim * 100 / total).toInt() else 0
        val teks = if (k == null) "Menyiapkan" else "${AntreanKirim.ringkas(k)} · ${teksUkuran(terkirim)} dari ${teksUkuran(total)}"
        val b: NotificationCompat.Builder = Notifikasi.susun(applicationContext, Notifikasi.KANAL_KIRIM, "Mengirim file $persen%", teks, null)
            .setOngoing(true).setOnlyAlertOnce(true).setProgress(100, persen, total == 0L)
        if (k != null) {
            val niat = Intent(aksiBatal).setPackage(applicationContext.packageName).putExtra("kode", k.kode)
            val tunda = android.app.PendingIntent.getBroadcast(
                applicationContext, k.kode.hashCode(), niat,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, "Batal", tunda)
        }
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(ID_NOTIF, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(ID_NOTIF, b.build())
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info(null, 0)

    /** Sistem bisa menolak layanan depan (mulai dari latar, jatah 6 jam habis): kirim tetap dicoba. */
    private suspend fun depan(i: ForegroundInfo) {
        if (!layananBoleh()) return
        try {
            setForeground(i)
        } catch (e: IllegalStateException) {
            android.util.Log.w("ReelKirim", "Layanan depan ditolak sistem")
        }
    }

    /** Tanpa tipe dataSync di manifest, startForeground menjatuhkan aplikasi. */
    private fun layananBoleh(): Boolean {
        if (Build.VERSION.SDK_INT < 29) return true
        val layanan = ComponentName(applicationContext, "androidx.work.impl.foreground.SystemForegroundService")
        return runCatching {
            applicationContext.packageManager.getServiceInfo(layanan, 0).foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC != 0
        }.getOrDefault(false)
    }

    override suspend fun doWork(): Result {
        val penerima = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                intent.getStringExtra("kode")?.let(AntreanKirim::batal)
            }
        }
        ContextCompat.registerReceiver(applicationContext, penerima, IntentFilter(aksiBatal), ContextCompat.RECEIVER_NOT_EXPORTED)
        return try {
            depan(info(AntreanKirim.aliran().value.firstOrNull { it.galat == null }, 0))
            val tuntas = AntreanKirim.jalankan(SumberAndroid(applicationContext)) { k, n -> depan(info(k, n)) }
            if (tuntas) Result.success() else Result.retry()
        } finally {
            applicationContext.unregisterReceiver(penerima)
        }
    }

    private companion object {
        const val ID_NOTIF = 7301
    }
}
