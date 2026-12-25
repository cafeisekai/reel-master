package io.github.cafeisekai.reelmaster.kunci

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle

/** Perantara layar sandi sistem untuk Android 8 dan 9. */
class LayarSandi : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        @Suppress("DEPRECATION")
        val i = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(judul, null)
        if (i == null) selesai(null) else @Suppress("DEPRECATION") startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) = selesai(if (resultCode == RESULT_OK) null else "")

    private fun selesai(h: String?) {
        hasil?.invoke(h)
        hasil = null
        finish()
    }

    companion object {
        private var judul = ""
        private var hasil: ((String?) -> Unit)? = null

        fun buka(a: Activity, judul: String, hasil: (String?) -> Unit) {
            this.judul = judul
            this.hasil = hasil
            a.startActivity(Intent(a, LayarSandi::class.java))
        }
    }
}
