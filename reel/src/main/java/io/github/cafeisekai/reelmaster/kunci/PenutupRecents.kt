package io.github.cafeisekai.reelmaster.kunci

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.inspector.WindowInspector
import android.widget.FrameLayout
import android.widget.ImageView
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val TANDA = "reel-penutup"
private const val KECIL = 32
private const val JEDA_FOKUS_MS = 80L

/**
 * Lapisan buram di atas seluruh isi layar saat aplikasi ditinggalkan, supaya pratinjau di recent apps tidak
 * memperlihatkan isinya. Bukan FLAG_SECURE: tangkapan layar tetap bisa.
 *
 * Caranya sama dengan RecentsCover.kt di ReelOFF 3.0.1. Dengan gestur, sistem memotret layar sebelum onPause.
 * Karena itu lapisan juga dipasang begitu tidak ada lagi window aplikasi ini yang memegang fokus (Android 10 ke atas).
 * Bedanya, gambarnya diambil dari layar itu sendiri yang diperkecil lalu dihaluskan.
 */
class PenutupRecents(private val nyala: () -> Boolean) : Application.ActivityLifecycleCallbacks {
    private val utama = Handler(Looper.getMainLooper())
    private val latar by lazy { Handler(HandlerThread("reel-penutup").apply { start() }.looper) }
    private val lapisan = mutableListOf<View>()
    private var layar: Activity? = null
    private var tampil = false
    private val diawasi = WeakHashMap<View, ViewTreeObserver.OnWindowFocusChangeListener>()
    private val cekFokus = object : Runnable {
        override fun run() {
            utama.removeCallbacks(this)
            if (!tampil || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
            val jendela = WindowInspector.getGlobalWindowViews()
            jendela.forEach(::awasi)
            if (jendela.any { it.hasWindowFocus() }) {
                lepas()
            } else {
                pasang(layar)
                // Dialog milik sendiri bisa mendapat fokus belakangan; periksa sampai fokusnya kembali.
                utama.postDelayed(this, JEDA_FOKUS_MS)
            }
        }
    }

    val terpasang: Boolean get() = lapisan.isNotEmpty()

    /** Dipanggil saat pengaturannya diubah. */
    fun segarkan() {
        if (!nyala()) lepas()
    }

    private fun pasang(a: Activity?) {
        if (!nyala() || a == null) return
        val akar = mutableListOf<View>(a.window.decorView)
        // Dialog dan lembar bawah adalah window terpisah di atas window utama.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WindowInspector.getGlobalWindowViews().forEach { if (it !in akar) akar += it }
        for (r in akar) {
            if (r !is ViewGroup) continue
            runCatching {
                val tutup = r.findViewWithTag<View>(TANDA) ?: buat(r, a.window.takeIf { r === a.window.decorView }).also {
                    r.addView(it, ViewGroup.LayoutParams(-1, -1))
                    lapisan += it
                }
                tutup.bringToFront()
            } // window yang menolak anak baru dilewati
        }
    }

    private fun lepas() {
        lapisan.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        lapisan.clear()
    }

    private fun awasi(akar: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || diawasi.containsKey(akar)) return
        val d = ViewTreeObserver.OnWindowFocusChangeListener { fokus ->
            utama.removeCallbacks(cekFokus)
            // Beri waktu sebentar: bisa jadi fokusnya pindah ke lembar atau dialog aplikasi ini.
            if (fokus) cekFokus.run() else utama.postDelayed(cekFokus, JEDA_FOKUS_MS)
        }
        akar.viewTreeObserver.addOnWindowFocusChangeListener(d)
        diawasi[akar] = d
    }

    private fun buat(akar: ViewGroup, jendela: Window?): View = FrameLayout(akar.context).apply {
        tag = TANDA
        elevation = 10000f
        outlineProvider = null
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        setBackgroundColor(Color.DKGRAY)
        val gambar = ImageView(context)
        gambar.scaleType = ImageView.ScaleType.FIT_XY
        gambar.setImageBitmap(potret(akar, jendela))
        addView(gambar, FrameLayout.LayoutParams(-1, -1))
    }

    /** Layar diperkecil ke 32 px lalu dihaluskan. Gagal = warna polos, tetap kedap. */
    private fun potret(v: View, jendela: Window?): Bitmap? = try {
        if (v.width <= 0 || v.height <= 0) null else {
            val t = (KECIL * v.height / v.width).coerceIn(1, KECIL * 3)
            val b = Bitmap.createBitmap(KECIL, t, Bitmap.Config.ARGB_8888)
            if (jendela == null || !salinPiksel(jendela, b)) {
                val c = Canvas(b)
                c.drawColor(Color.DKGRAY)
                c.scale(KECIL / v.width.toFloat(), t / v.height.toFloat())
                v.draw(c)
            }
            Bitmap.createScaledBitmap(halus(halus(b)), KECIL * 8, t * 8, true)
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** Menyalin gambar terakhir di layar. Perlu karena gambar media (bitmap perangkat keras) tidak bisa digambar ke Canvas biasa. */
    private fun salinPiksel(jendela: Window, b: Bitmap): Boolean {
        val selesai = CountDownLatch(1)
        var hasil = -1
        PixelCopy.request(jendela, b, { hasil = it; selesai.countDown() }, latar)
        return selesai.await(80, TimeUnit.MILLISECONDS) && hasil == PixelCopy.SUCCESS
    }

    private fun halus(asal: Bitmap): Bitmap {
        val w = asal.width
        val h = asal.height
        val masuk = IntArray(w * h).also { asal.getPixels(it, 0, w, 0, 0, w, h) }
        val keluar = IntArray(w * h) { i ->
            var r = 0; var g = 0; var b = 0
            for (dy in -2..2) for (dx in -2..2) {
                val p = masuk[(i / w + dy).coerceIn(0, h - 1) * w + (i % w + dx).coerceIn(0, w - 1)]
                r += Color.red(p); g += Color.green(p); b += Color.blue(p)
            }
            Color.rgb(r / 25, g / 25, b / 25)
        }
        return Bitmap.createBitmap(keluar, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun tinggalkan(a: Activity) {
        tampil = false
        utama.removeCallbacks(cekFokus)
        pasang(a)
    }

    override fun onActivityPrePaused(activity: Activity) = tinggalkan(activity)
    override fun onActivityPaused(activity: Activity) = tinggalkan(activity)
    override fun onActivityResumed(activity: Activity) {
        layar = activity
        tampil = true
        lepas()
        awasi(activity.window.decorView)
    }
    override fun onActivityDestroyed(activity: Activity) {
        if (layar === activity) {
            layar = null
            lepas()
        }
    }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}
