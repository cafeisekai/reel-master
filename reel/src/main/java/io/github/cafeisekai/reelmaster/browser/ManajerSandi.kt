package io.github.cafeisekai.reelmaster.browser

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.cafeisekai.reelmaster.Reel
import java.net.URI
import java.security.SecureRandom
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Satu akun situs. [asal] = "https://situs.com"; [aksi] dan [realm] dari Firefox, untuk mencocokkan formulirnya. */
data class SandiWeb(val id: String, val asal: String, val nama: String, val sandi: String, val aksi: String? = null, val realm: String? = null, val diubah: Long = 0) {
    /** Sandi tidak boleh ikut tercetak di log. */
    override fun toString() = "SandiWeb($asal)"
}

/** Ditanyakan setelah pemakai masuk akun. [lama] = sandi tersimpan yang akan diganti. */
data class TawaranSandi(val baru: SandiWeb, val lama: SandiWeb?)

/** Akun yang bisa diisikan ke formulir di [tab]. Tepat satu dari [isikan] dan [batal] dipanggil. */
class PilihanSandi(val tab: TabWeb, val akun: List<SandiWeb>, val isikan: (Int) -> Unit, val batal: () -> Unit)

/** "https://situs.com" dari ketikan pemakai, atau null bila bukan alamat situs. */
fun asalDari(teks: String): String? {
    val t = teks.trim()
    if (t.isEmpty() || t.any { it.isWhitespace() }) return null
    val u = runCatching { URI(alamatDari(t)) }.getOrNull() ?: return null
    val situs = u.host?.lowercase() ?: return null
    if (situs == "www.google.com" && "google" !in t.lowercase()) return null // bukan alamat, jadi dianggap pencarian
    return "${u.scheme.lowercase()}://$situs" + if (u.port > 0) ":${u.port}" else ""
}

/** Tanpa huruf yang mudah tertukar, dan pasti memuat keempat jenisnya karena banyak situs memintanya. */
fun sandiAcak(panjang: Int = 18): String {
    val jenis = listOf("abcdefghijkmnpqrstuvwxyz", "ABCDEFGHJKLMNPQRSTUVWXYZ", "23456789", "!@#%*-_=+?")
    val acak = SecureRandom()
    fun dari(s: String) = s[acak.nextInt(s.length)]
    return (jenis.map(::dari) + List(panjang - jenis.size) { dari(jenis.joinToString("")) }).shuffled(acak).joinToString("")
}

/** Sandi situs, hanya di HP ini dan dienkripsi [io.github.cafeisekai.reelmaster.kunci.Brankas]. Dipakai dari thread utama. */
object SimpananSandi {
    private const val NAMA = "sandi_web"
    private const val JANGAN = "sandi_jangan"
    private var dibaca = false
    private var data by mutableStateOf<List<SandiWeb>>(emptyList())
    private var tolak by mutableStateOf<Set<String>>(emptySet())
    private fun sp() = Reel.app.getSharedPreferences("reel_browser", Context.MODE_PRIVATE)

    val semua: List<SandiWeb> get() { baca(); return data }
    /** Situs yang tidak perlu ditanya lagi. */
    val jangan: Set<String> get() { baca(); return tolak }

    private fun baca() {
        if (dibaca) return
        val isi = Reel.brankas.ambil(NAMA)
        dibaca = isi != null || !Reel.brankas.ada(NAMA) // gagal dibuka: dicoba lagi, jangan dianggap kosong selamanya
        tolak = sp().getStringSet(JANGAN, null)?.toSet().orEmpty()
        data = runCatching {
            val a = JSONArray(isi ?: "[]")
            (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
                fun teks(n: String) = if (o.isNull(n)) null else o.getString(n)
                SandiWeb(o.getString("id"), o.getString("asal"), o.getString("nama"), o.getString("sandi"), teks("aksi"), teks("realm"), o.optLong("diubah"))
            }
        }.getOrDefault(emptyList())
    }

    private fun tulis(baru: List<SandiWeb>) {
        Reel.brankas.simpan(NAMA, JSONArray(baru.map {
            JSONObject().put("id", it.id).put("asal", it.asal).put("nama", it.nama).put("sandi", it.sandi).putOpt("aksi", it.aksi).putOpt("realm", it.realm).put("diubah", it.diubah)
        }).toString())
        data = baru
    }

    /** Untuk Firefox: semua akun di [domain] dan subdomainnya. Pencocokan alamat persisnya dilakukan Firefox. */
    fun untuk(domain: String): List<SandiWeb> {
        val d = domain.lowercase()
        return semua.filter { s -> runCatching { URI(s.asal).host }.getOrNull()?.let { it == d || it.endsWith(".$d") } == true }
    }

    private fun kembar(s: SandiWeb) = semua.firstOrNull { it.asal == s.asal && it.nama == s.nama }

    /** Yang perlu ditanyakan setelah masuk akun, atau null bila sudah tersimpan atau situsnya ditolak. */
    fun tawaran(s: SandiWeb): TawaranSandi? {
        if (s.sandi.isEmpty() || s.asal in jangan) return null
        val lama = kembar(s)
        return if (lama?.sandi == s.sandi) null else TawaranSandi(s, lama)
    }

    /** Akun yang sama di situs yang sama diganti, bukan ditambah. */
    fun simpan(s: SandiWeb) {
        val lama = semua.firstOrNull { it.id == s.id && s.id.isNotEmpty() } ?: kembar(s)
        // Formulir asalnya hanya berlaku selama situsnya sama.
        val sama = lama?.asal == s.asal
        val baru = s.copy(
            id = lama?.id ?: UUID.randomUUID().toString(), diubah = System.currentTimeMillis(),
            aksi = s.aksi ?: lama?.aksi.takeIf { sama }, realm = s.realm ?: lama?.realm.takeIf { sama },
        )
        tulis((semua.filter { it.id != lama?.id && !(it.asal == s.asal && it.nama == s.nama) } + baru).sortedWith(compareBy({ situs(it.asal) }, { it.nama })))
    }

    fun hapus(id: String) = tulis(semua.filter { it.id != id })

    fun aturJangan(asal: String, ya: Boolean) {
        tolak = if (ya) jangan + asal else jangan - asal
        sp().edit { putStringSet(JANGAN, tolak) }
    }

    /** Dibaca ulang dari penyimpanan. */
    fun lupakanIngatan() {
        dibaca = false
        data = emptyList()
        tolak = emptySet()
    }
}
