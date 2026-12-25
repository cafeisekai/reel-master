package io.github.cafeisekai.reelmaster.kerangka

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ambilLink
import io.github.cafeisekai.reelmaster.kunci.AturanKunci
import io.github.cafeisekai.reelmaster.kunci.PenutupRecents
import io.github.cafeisekai.reelmaster.remoter.Notifikasi
import io.github.cafeisekai.reelmaster.remoter.PemantauJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Tahu kapan seluruh aplikasi ke latar (bukan sekadar pindah antarlayar milik sendiri). */
class PantauLatar(private val kunci: AturanKunci) : Application.ActivityLifecycleCallbacks {
    private var tampil = 0

    fun pasang(app: Application) {
        app.registerActivityLifecycleCallbacks(this)
        val penutup = PenutupRecents { Reel.setelan.buramRecents.nilai }
        app.registerActivityLifecycleCallbacks(penutup)
        Reel.lingkup.launch(Dispatchers.Main) { Reel.setelan.buramRecents.aliran.collect { penutup.segarkan() } }
    }

    override fun onActivityStarted(activity: Activity) {
        if (tampil++ == 0) {
            kunci.keDepan()
            PemantauJob.mulai()
        }
    }

    override fun onActivityStopped(activity: Activity) {
        if (--tampil == 0 && !activity.isChangingConfigurations) {
            kunci.keLatar()
            PemantauJob.berhenti()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/** Link dari menu Bagikan dan ketukan notifikasi job. True = maksudnya sudah ditangani. */
fun terimaMaksud(i: Intent?): Boolean {
    if (i == null || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false
    val job = i.getIntExtra(Notifikasi.EXTRA_BUKA_JOB, 0)
    if (job > 0) {
        i.removeExtra(Notifikasi.EXTRA_BUKA_JOB)
        Reel.kemudi.bukaJob(job)
        return true
    }
    if (i.action != Intent.ACTION_SEND) return false
    val teks = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    i.action = null
    i.removeExtra(Intent.EXTRA_TEXT)
    Reel.kemudi.tambahJob(ambilLink(teks))
    return true
}
