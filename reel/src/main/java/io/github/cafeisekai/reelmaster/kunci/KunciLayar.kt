package io.github.cafeisekai.reelmaster.kunci

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.Kosong

/** Kapan aplikasi harus dikunci. Murni, diuji tanpa Android. Waktu memakai jam sejak HP menyala. */
class AturanKunci(private val nyala: () -> Boolean, private val sekarang: () -> Long = SystemClock::elapsedRealtime) {
    var terkunci by mutableStateOf(nyala())
        private set
    private var ditinggalkan: Long? = null

    fun keLatar() {
        if (ditinggalkan == null) ditinggalkan = sekarang()
    }

    fun keDepan() {
        val sejak = ditinggalkan
        ditinggalkan = null
        if (nyala() && sejak != null && sekarang() - sejak > BATAS_MS) terkunci = true
    }

    fun buka() {
        terkunci = false
    }

    companion object {
        const val BATAS_MS = 2 * 60 * 1000L
    }
}

object SidikJari {
    /** HP punya sidik jari, wajah, atau sandi layar. */
    fun tersedia(k: Context): Boolean = k.getSystemService(KeyguardManager::class.java).isDeviceSecure

    /**
     * Meminta sidik jari, dengan sandi layar sebagai cadangan. [hasil] dipanggil tepat sekali di thread utama:
     * null = berhasil, selain itu alasan gagal (kosong bila pemakai sendiri yang menutupnya).
     */
    fun minta(a: Activity, judul: String, hasil: (String?) -> Unit): CancellationSignal {
        val batal = CancellationSignal()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Android 8 dan 9: layar sandi bawaan sistem, yang juga menerima sidik jari.
            LayarSandi.buka(a, judul, hasil)
            return batal
        }
        val b = BiometricPrompt.Builder(a).setTitle(judul)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            b.setDeviceCredentialAllowed(true)
        }
        b.build().authenticate(batal, a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) = hasil(null)
            override fun onAuthenticationError(kode: Int, teks: CharSequence?) = hasil(
                if (kode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || kode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) "" else teks?.toString().orEmpty()
            )
        })
        return batal
    }
}

/** Mengganti [isi] dengan layar kunci selama terkunci. */
@Composable
fun PintuKunci(aturan: AturanKunci, isi: @Composable () -> Unit) {
    // Keadaan isi disimpan selama terkunci. Isinya tidak digambar, jadi dialog miliknya tidak bisa menutupi layar kunci.
    val simpan = rememberSaveableStateHolder()
    if (!aturan.terkunci) {
        simpan.SaveableStateProvider("isi", isi)
        return
    }
    val a = LocalActivity.current
    var alasan by remember { mutableStateOf<String?>(null) }
    // Satu permintaan pada satu waktu. Kembali dari latar tanpa jawaban = minta lagi (bug di Admin 0.x).
    val jalan = remember { arrayOfNulls<CancellationSignal>(1) }
    fun minta() {
        val layar = a ?: return
        if (!SidikJari.tersedia(layar)) {
            // Sandi layar HP sudah dihapus: mengunci lagi akan membuat aplikasi tidak bisa dibuka.
            Reel.setelan.kunciSidikJari.atur(false)
            aturan.buka()
            return
        }
        jalan[0]?.cancel()
        var ini: CancellationSignal? = null
        ini = SidikJari.minta(layar, "Buka Reel Master") { gagal ->
            if (jalan[0] === ini || gagal == null) {
                jalan[0] = null
                if (gagal == null) aturan.buka() else alasan = gagal
            }
        }
        jalan[0] = ini
    }
    LifecycleResumeEffect(Unit) {
        if (jalan[0] == null && alasan == null) minta()
        onPauseOrDispose { }
    }
    BackHandler { a?.moveTaskToBack(true) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Kosong(
            R.drawable.lucide_fingerprint, "Reel Master terkunci",
            alasan?.ifEmpty { null } ?: "Pakai sidik jari atau sandi layar HP untuk membuka.",
            Modifier.systemBarsPadding(), tombol = "Buka kunci", saatTombol = { alasan = null; minta() },
        )
    }
}
