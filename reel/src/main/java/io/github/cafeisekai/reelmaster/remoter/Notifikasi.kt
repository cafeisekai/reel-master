package io.github.cafeisekai.reelmaster.remoter

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.GalatServer
import java.util.concurrent.TimeUnit

/** Kejadian yang perlu diberitahukan untuk satu job, atau null. */
fun kejadian(job: Job): String? = when {
    job.stage == "selesai" -> "selesai"
    job.status == "gagal" -> "gagal"
    else -> when (uraikan(job).aksi) {
        Aksi.FORMULIR -> "formulir"
        Aksi.SANDI -> "sandi"
        null -> null
    }
}

object Notifikasi {
    const val EXTRA_BUKA_JOB = "io.github.cafeisekai.reelmaster.BUKA_JOB"
    const val KANAL_JOB = "reel_job"
    const val KANAL_KIRIM = "reel_kirim"
    private const val TAG = "job"

    fun siapkan(konteks: Context) {
        val m = konteks.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(KANAL_JOB, "Job Remoter", NotificationManager.IMPORTANCE_DEFAULT))
        m.createNotificationChannel(NotificationChannel(KANAL_KIRIM, "Kiriman file", NotificationManager.IMPORTANCE_LOW))
    }

    private fun judul(kejadian: String, transfer: Boolean) = if (transfer) (if (kejadian == "selesai") "Transfer selesai" else "Transfer gagal") else when (kejadian) {
        "selesai" -> "Job selesai"
        "gagal" -> "Job gagal"
        "formulir" -> "Job menunggu formulir"
        else -> "Job menunggu sandi arsip"
    }

    /** Intent ke activity utama; [job] null = buka aplikasi saja. */
    fun bukaAplikasi(konteks: Context, job: Int?): PendingIntent? {
        val niat = konteks.packageManager.getLaunchIntentForPackage(konteks.packageName) ?: return null
        niat.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (job != null) niat.putExtra(EXTRA_BUKA_JOB, job)
        return PendingIntent.getActivity(konteks, job ?: 0, niat, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Nama media hanya ada di versi pribadi; layar kunci memakai versi umum. */
    fun susun(konteks: Context, kanal: String, judul: String, teks: String, job: Int?): NotificationCompat.Builder {
        val umum = NotificationCompat.Builder(konteks, kanal).setSmallIcon(R.drawable.lucide_cloud_download).setContentTitle(judul).build()
        return NotificationCompat.Builder(konteks, kanal)
            .setSmallIcon(R.drawable.lucide_cloud_download)
            .setContentTitle(judul)
            .setContentText(teks)
            .setStyle(NotificationCompat.BigTextStyle().bigText(teks))
            .setContentIntent(bukaAplikasi(konteks, job))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(umum)
    }

    @SuppressLint("MissingPermission") // tanpa izin, areNotificationsEnabled() false
    fun tampilkan(konteks: Context, tag: String, id: Int, n: Notification) {
        val m = NotificationManagerCompat.from(konteks)
        if (m.areNotificationsEnabled()) m.notify(tag, id, n)
    }

    /**
     * Memberitahukan perubahan. Keadaan terakhir tiap job disimpan, jadi satu kejadian satu notifikasi,
     * juga setelah aplikasi mati. Job yang gagal lagi setelah diulang dihitung kejadian baru.
     */
    @Synchronized
    fun proses(konteks: Context, jobs: List<Job>) {
        val sp = konteks.getSharedPreferences("reel_notif", Context.MODE_PRIVATE)
        val pertama = !sp.getBoolean("awal", false)
        val lama = sp.all.keys.filter { it != "awal" }.toMutableSet()
        val boleh = Reel.setelan.notifikasiJob.nilai
        siapkan(konteks)
        sp.edit {
            putBoolean("awal", true)
            for (job in jobs) {
                val k = job.id.toString()
                val baru = kejadian(job) ?: continue
                val sudah = lama.remove(k) && sp.getString(k, null) == baru
                if (sudah) continue
                putString(k, baru)
                // Job yang sudah lama selesai tidak diumumkan saat pertama kali memantau.
                if (boleh && !(pertama && baru == "selesai")) {
                    tampilkan(konteks, TAG, job.id, susun(konteks, KANAL_JOB, judul(baru, job.tujuan != null), uraikan(job).judul, job.id).setAutoCancel(true).build())
                }
            }
            // Job yang kembali berjalan atau sudah hilang: notifikasinya tidak berlaku lagi.
            for (k in lama) {
                remove(k)
                NotificationManagerCompat.from(konteks).cancel(TAG, k.toInt())
            }
        }
    }

    /** Job sudah dilihat pemakai. */
    fun tutup(konteks: Context, job: Int) = NotificationManagerCompat.from(konteks).cancel(TAG, job)
}

/** Pemeriksaan di latar tiap 15 menit selama masih ada job aktif. */
class PekerjaJob(konteks: Context, params: WorkerParameters) : CoroutineWorker(konteks, params) {
    override suspend fun doWork(): Result {
        if (Reel.jaringan.kunci() == null || !Reel.setelan.notifikasiJob.nilai) {
            atur(applicationContext, false)
            return Result.success()
        }
        val jobs = try {
            bacaJobs(Reel.jaringan.vps("/api/jobs")) + try {
                bacaTransfer(Reel.jaringan.vps("/api/transfer")).orEmpty()
            } catch (e: GalatServer) {
                if (e.kode != 404) return Result.success() // mesin lama belum punya Cloud Transfer
                emptyList()
            }
        } catch (e: java.io.IOException) {
            return Result.success() // dicoba lagi pada putaran berikutnya
        }
        Notifikasi.proses(applicationContext, jobs)
        if (jobs.none(::aktif)) atur(applicationContext, false)
        return Result.success()
    }

    companion object {
        private const val NAMA = "reel_pantau_job"

        fun atur(konteks: Context, adaAktif: Boolean) {
            // WorkManager belum siap di uji JVM; di aplikasi selalu siap.
            val wm = runCatching { WorkManager.getInstance(konteks) }.getOrNull() ?: return
            if (!adaAktif || !Reel.setelan.notifikasiJob.nilai) {
                wm.cancelUniqueWork(NAMA)
                return
            }
            val kerja = PeriodicWorkRequestBuilder<PekerjaJob>(15, TimeUnit.MINUTES)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAMA, ExistingPeriodicWorkPolicy.KEEP, kerja)
        }
    }
}
