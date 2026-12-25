package io.github.cafeisekai.reelmaster.pembaruan

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.BuildConfig
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Pembaruan aplikasi: satu alur untuk seluruh aplikasi. */
object Pembaruan {
    const val MANIFES = "https://github.com/cafeisekai/reel-master/releases/latest/download/latest.json"

    private var milik: Pair<Context, AlurPembaruan>? = null
    private var unduhan: Job? = null

    internal val alur: AlurPembaruan
        @Synchronized get() = milik?.takeIf { it.first === Reel.app }?.second ?: buat(Reel.app).also { milik = Reel.app to it }

    /** Untuk uji: ganti alurnya dengan yang memakai server dan pemasang tiruan. */
    @Synchronized
    internal fun ganti(alur: AlurPembaruan?) {
        unduhan?.cancel()
        milik = alur?.let { Reel.app to it }
    }

    private fun buat(k: Context): AlurPembaruan {
        val sp = k.getSharedPreferences("reel_pembaruan", Context.MODE_PRIVATE)
        val simpanan = object : Simpanan {
            override var isi: String?
                get() = sp.getString("isi", null)
                set(v) = sp.edit { putString("isi", v) }
        }
        return AlurPembaruan(Reel.jaringan.klien, Reel.setelan.alamatRilis.nilai.takeIf { BuildConfig.DEBUG && it.isNotEmpty() } ?: MANIFES, File(k.filesDir, "pembaruan"), PemasangAndroid(k), simpanan,
            alamatSah = { it.startsWith("https://") || (BuildConfig.DEBUG && it.startsWith("http://localhost:")) })
    }

    val tampilan: StateFlow<Tampilan> get() = alur.tampilan

    private fun latar(kerja: suspend AlurPembaruan.() -> Unit) = Reel.lingkup.launch(Dispatchers.IO) { alur.kerja() }

    /** Dipanggil kerangka saat aplikasi dibuka. */
    fun cekOtomatis() {
        latar {
            if (rapikan()) beriTahu(Reel.app)
            cekOtomatis()
        }
    }

    fun cekSekarang() {
        latar { cekSekarang() }
    }

    @Synchronized
    fun unduh() {
        if (unduhan?.isActive == true) return
        unduhan = latar { unduh() }
    }

    @Synchronized
    fun jeda() {
        unduhan?.cancel()
    }

    fun pasang() {
        latar { pasang() }
    }

    fun pasangSistem() {
        latar { pasangSistem() }
    }

    fun izinkan() {
        alur.mintaIzin()
    }

    fun lanjutkanSetelahIzin() {
        latar { lanjutkanSetelahIzin() }
    }

    fun nanti() = alur.nanti()

    internal fun beriTahu(k: Context) {
        val nm = k.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("pembaruan", "Pembaruan aplikasi", NotificationManager.IMPORTANCE_DEFAULT))
        val buka = k.packageManager.getLaunchIntentForPackage(k.packageName)
        val n = NotificationCompat.Builder(k, "pembaruan")
            .setSmallIcon(R.drawable.lucide_package_check)
            .setContentTitle("Reel Master sudah diperbarui")
            .setContentText("Ketuk untuk membukanya.")
            .setAutoCancel(true)
        if (buka != null) n.setContentIntent(PendingIntent.getActivity(k, 0, buka, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        // Tanpa izin notifikasi, sistem mengabaikannya.
        runCatching { nm.notify(ID_NOTIFIKASI, n.build()) }
    }

    private const val ID_NOTIFIKASI = 7302 // 7301 dipakai kiriman file
}

/** Menerima MY_PACKAGE_REPLACED setelah pembaruan terpasang. */
class SudahDiperbarui : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val tunda = goAsync()
        Reel.lingkup.launch(Dispatchers.IO) {
            try {
                if (Pembaruan.alur.rapikan()) Pembaruan.beriTahu(context.applicationContext)
            } finally {
                tunda?.finish()
            }
        }
    }
}
