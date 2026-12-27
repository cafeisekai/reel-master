package io.github.cafeisekai.reelmaster.browser

import android.content.Context
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.pengaturan.Sumber
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest

/**
 * Layanan yang unduhannya butuh akun. Begitu pemakai masuk akun lewat browser ini, cookie yang dibutuhkan mesin disalin ke
 * Config sumber di VPS miliknya, jadi tidak perlu disalin sendiri. Hanya [kuki] yang diambil, kecuali [semua].
 *
 * [situs] ditulis lengkap, bukan pola: situs lain yang namanya mirip tidak boleh mengganti cookie yang tersimpan.
 */
data class AkunLayanan(val nama: String, val domain: String, val masuk: String, val kuki: String, val situs: Set<String> = setOf(domain), val semua: Boolean = false) {
    fun punya(url: String): Boolean {
        val host = url.takeIf { it.startsWith("https://") }?.substringAfter("://")?.substringBefore('/')?.substringBefore('?')?.substringBefore(':')?.lowercase() ?: return false
        return situs.any { host == it || host.endsWith(".$it") }
    }

    /** Isi Config sumber dari cookie browser, atau null bila belum masuk akun. */
    fun ambil(cookie: String): String? {
        val satu = cookie.split(';').map { it.trim() }.firstOrNull { it.startsWith("$kuki=") && it.length > kuki.length + 1 } ?: return null
        return if (semua) cookie else satu
    }
}

val AKUN = listOf(
    AkunLayanan(
        "Terabox", "terabox.com", "https://www.terabox.com/", "ndus",
        setOf("terabox.com", "1024terabox.com", "terabox.app", "1024tera.com", "teraboxapp.com", "freeterabox.com", "teraboxlink.com", "terasharelink.com"),
    ),
    AkunLayanan("UC", "uc.cn", "https://drive.uc.cn/", "__pus", semua = true),
    AkunLayanan("Pixeldrain", "pixeldrain.com", "https://pixeldrain.com/login", "pd_auth_key"),
)

enum class StatusAkun { DARI_BROWSER, TERSIMPAN, BELUM }

internal object SambunganAkun {
    private fun sp() = Reel.app.getSharedPreferences("reel_akun", Context.MODE_PRIVATE)

    fun lupakan() = sp().edit { clear() }

    /** Sidiknya saja yang disimpan di HP, supaya tahu kapan cookienya berganti. */
    private fun sidik(a: AkunLayanan, isi: String) =
        MessageDigest.getInstance("SHA-256").digest((if (a.semua) AkunLayanan("", "", "", a.kuki).ambil(isi)!! else isi).toByteArray()).joinToString("") { "%02x".format(it) }

    /** Menyalin cookie akun dari browser ke Config sumber bila baru atau berganti. True = baru saja disalin, null = belum masuk akun. */
    @Throws(IOException::class)
    suspend fun sambungkan(a: AkunLayanan, url: String): Boolean? {
        val isi = listOf(url, a.masuk).filter(a::punya).distinct().firstNotNullOfOrNull { a.ambil(KeadaanBrowser.mesin.kuki(it)) } ?: return null
        val s = sidik(a, isi)
        if (sp().getString(a.nama, null) == s) return false
        val lama = daftar().firstOrNull { it.domain == a.domain }
        // Header yang tidak dikirim tetap memakai yang tersimpan.
        val b = JSONObject().put("id", lama?.id ?: JSONObject.NULL).put("name", lama?.nama ?: a.nama).put("domain", a.domain)
            .put("tool", lama?.alat ?: "otomatis").put("connections", lama?.koneksi ?: 8).put("headers", "").put("cookie", isi)
        Reel.jaringan.vps("/api/sources", b)
        sp().edit { putString(a.nama, s) }
        return true
    }

    @Throws(IOException::class)
    private suspend fun daftar() = Sumber.daftar(Reel.jaringan.vps("/api/sources"))

    @Throws(IOException::class)
    suspend fun status(a: AkunLayanan, url: String): StatusAkun {
        val disalin = sambungkan(a, url)
        val tersimpan = daftar().any { it.domain == a.domain && it.kuki }
        if (disalin != null && !tersimpan) { // dihapus dari Config sumber sejak terakhir disalin
            lupakan()
            sambungkan(a, url)
        }
        return if (disalin != null) StatusAkun.DARI_BROWSER else if (tersimpan) StatusAkun.TERSIMPAN else StatusAkun.BELUM
    }
}
