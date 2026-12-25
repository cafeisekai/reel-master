package io.github.cafeisekai.reelmaster.pembaruan

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/** Memasang lewat PackageInstaller. Berkas APK tidak pernah dihapus di sini. */
class PemasangAndroid(private val konteks: Context) : Pemasang {
    private val pm get() = konteks.packageManager
    private var sesi = -1
    private var penerima: BroadcastReceiver? = null

    @Suppress("DEPRECATION")
    private val tandaBendera =
        // Sebagian Android 9 tidak mengisi signingInfo untuk berkas APK; minta cara lama juga.
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun info(p: PackageInfo): InfoApk {
        val kode = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
        val modern = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else null
        return InfoApk(p.packageName, kode, (modern ?: p.signatures)?.map { it.toCharsString() }?.toSet().orEmpty())
    }

    override fun terpasang() = info(pm.getPackageInfo(konteks.packageName, tandaBendera))

    override fun baca(apk: File) = pm.getPackageArchiveInfo(apk.absolutePath, tandaBendera)?.let(::info)

    override fun bolehMemasang() = pm.canRequestPackageInstalls()

    override fun mintaIzin() {
        konteks.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${konteks.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun pasang(apk: File, hasil: (HasilPasang) -> Unit) {
        thread {
            try {
                kirim(apk, hasil)
            } catch (e: Exception) {
                hasil(HasilPasang.Gagal("Pemasangan gagal dimulai: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    @Synchronized
    private fun lepas() {
        penerima?.let { runCatching { konteks.unregisterReceiver(it) } }
        penerima = null
        if (sesi >= 0) runCatching { pm.packageInstaller.abandonSession(sesi) } // sudah selesai atau hilang
        sesi = -1
    }

    private fun kirim(apk: File, hasil: (HasilPasang) -> Unit) {
        lepas()
        val pemasang = pm.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        p.setAppPackageName(konteks.packageName)
        p.setSize(apk.length())
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = pemasang.createSession(p)
        // Nama acak: aplikasi lain tidak bisa memalsukan status.
        val aksi = "${konteks.packageName}.PASANG.${UUID.randomUUID()}"
        synchronized(this) {
            sesi = id
            penerima = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) = status(i, id, hasil)
            }.also { ContextCompat.registerReceiver(konteks, it, IntentFilter(aksi), ContextCompat.RECEIVER_NOT_EXPORTED) }
        }
        try {
            pemasang.openSession(id).use { s ->
                s.openWrite("base.apk", 0, apk.length()).use { keluar ->
                    apk.inputStream().use { it.copyTo(keluar, 1 shl 16) }
                    s.fsync(keluar)
                }
                // Mutable: sistem menambahkan status. setPackage membuatnya eksplisit (wajib Android 14).
                var bendera = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= 31) bendera = bendera or PendingIntent.FLAG_MUTABLE
                s.commit(PendingIntent.getBroadcast(konteks, id, Intent(aksi).setPackage(konteks.packageName), bendera).intentSender)
            }
        } catch (e: Exception) {
            // Hanya sesi sendiri: percobaan yang lebih baru mungkin sudah berjalan.
            runCatching { pemasang.abandonSession(id) }
            throw e
        }
    }

    private fun status(i: Intent, id: Int, hasil: (HasilPasang) -> Unit) {
        if (i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != id) return
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val tanya = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                try {
                    konteks.startActivity(requireNotNull(tanya).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    hasil(HasilPasang.Gagal("Dialog persetujuan sistem tidak bisa dibuka."))
                }
            }
            PackageInstaller.STATUS_SUCCESS -> hasil(HasilPasang.Sukses)
            PackageInstaller.STATUS_FAILURE_ABORTED -> hasil(HasilPasang.Dibatalkan)
            else -> hasil(HasilPasang.Gagal("Sistem menolak: ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "tanpa keterangan"}"))
        }
    }

    override fun pasangSistem(apk: File) {
        val uri = FileProvider.getUriForFile(konteks, "${konteks.packageName}.provider", apk)
        val niat = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        // Reel Master sendiri bisa membuka APK sebagai arsip: pilih pemasang bawaan sistem.
        val sistem = pm.queryIntentActivities(niat, PackageManager.MATCH_DEFAULT_ONLY).firstOrNull {
            it.activityInfo.packageName != konteks.packageName &&
                it.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 &&
                it.activityInfo.packageName.contains("packageinstaller")
        }
        if (sistem != null) niat.setPackage(sistem.activityInfo.packageName)
        konteks.startActivity(niat)
    }
}
