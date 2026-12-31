package io.github.cafeisekai.reelmaster.jaringan

import io.github.cafeisekai.reelmaster.BuildConfig
import io.github.cafeisekai.reelmaster.Setelan
import io.github.cafeisekai.reelmaster.kunci.Brankas
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

/** Jawaban server selain 2xx. [message] sudah siap ditampilkan ke pemakai. */
class GalatServer(val kode: Int, pesan: String, val data: JSONObject = JSONObject()) : IOException(pesan) {
    val kunciSalah get() = kode == 401

    /** Mesin VPS lama belum mengenal alamat ini (FastAPI membalas {"detail":"Not Found"}). */
    val mesinLama get() = kode == 404 && data.optString("detail") == "Not Found"
}

class BelumAdaKunci : IOException("Masukkan kunci Admin dulu di Pengaturan")

/** Pesan singkat berbahasa Indonesia untuk kesalahan apa pun. */
fun Throwable.pesanPemakai(): String = when (this) {
    is GalatServer -> if (mesinLama) "Mesin VPS perlu diperbarui" else message!!
    is BelumAdaKunci -> message!!
    is InterruptedIOException -> "Server terlalu lama menjawab"
    is IOException -> "Tidak bisa terhubung. Periksa internet, lalu coba lagi."
    else -> message ?: "Terjadi kesalahan"
}

/** Satu-satunya pintu ke Worker dan mesin VPS. Kunci Admin tidak pernah masuk ke pesan kesalahan atau log. */
class Jaringan(private val setelan: Setelan, private val brankas: Brankas) {
    val klien: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val worker: String get() = setelan.alamatWorker.nilai.ifEmpty { WORKER }
    val vps: String get() = setelan.alamatVps.nilai.ifEmpty { VPS }

    fun kunci(): String? = brankas.ambil(KUNCI_ADMIN)?.takeIf { it.isNotBlank() }

    /** Worker. Tanpa [badan] = GET, yang tetap jalan tanpa kunci selama daftar media tidak dikunci untuk penonton. */
    suspend fun worker(jalur: String, badan: JSONObject? = null): JSONObject =
        minta(permintaan(worker + jalur, badan?.badanJson(), denganKunci = badan != null || kunci() != null))

    /** Berkas kecil dari Worker (foto), terbuka tanpa kunci. */
    suspend fun unduhWorker(jalur: String): ByteArray = withContext(Dispatchers.IO) {
        klien.newCall(Request.Builder().url(worker + jalur).build()).tunggu().use { res ->
            if (!res.isSuccessful) throw GalatServer(res.code, pesan(res.code, JSONObject()))
            res.body.bytes()
        }
    }

    /** Worker dengan metode dan badan mentah (unggahan foto). */
    suspend fun workerMentah(metode: String, jalur: String, badan: RequestBody): JSONObject =
        minta(permintaan(worker + jalur, badan, denganKunci = true, metode = metode))

    /** Mesin VPS. Tanpa [badan] = GET. */
    suspend fun vps(jalur: String, badan: JSONObject? = null): JSONObject =
        minta(permintaan(vps + jalur, badan?.badanJson(), denganKunci = true))

    /** Mesin VPS dengan metode dan badan mentah (unggahan). [klien] boleh diganti untuk batas waktu lain. */
    suspend fun vpsMentah(metode: String, jalur: String, badan: RequestBody?, klien: OkHttpClient = this.klien): JSONObject =
        minta(permintaan(vps + jalur, badan, denganKunci = true, metode = metode), klien)

    /**
     * Memeriksa kunci tanpa mengubah data: permintaan label kosong dibalas 400 bila kuncinya benar, 401 bila salah.
     */
    suspend fun cekKunci(kunci: String): Boolean {
        val r = Request.Builder().url("$worker/v1/label").post("{}".toRequestBody(JSON))
            .header("Authorization", "Bearer ${bersihkanKunci(kunci)}").build()
        return try {
            minta(r)
            false
        } catch (e: GalatServer) {
            when (e.kode) {
                400 -> true
                401 -> false
                else -> throw e
            }
        }
    }

    private fun permintaan(url: String, badan: RequestBody?, denganKunci: Boolean, metode: String? = null): Request {
        val b = Request.Builder().url(url).header("Cache-Control", "no-cache")
        if (denganKunci) b.header("Authorization", "Bearer ${kunci() ?: throw BelumAdaKunci()}")
        return b.method(metode ?: if (badan == null) "GET" else "POST", badan).build()
    }

    private suspend fun minta(r: Request, klien: OkHttpClient = this.klien): JSONObject = withContext(Dispatchers.IO) {
        klien.newCall(r).tunggu().use { res ->
            val teks = res.body.string()
            val data = try {
                JSONObject(teks)
            } catch (_: JSONException) {
                JSONObject()
            }
            if (!res.isSuccessful) throw GalatServer(res.code, pesan(res.code, data), data)
            data
        }
    }

    companion object {
        const val WORKER = "https://api.cafeisekai.stream"
        const val VPS = "https://vps.cafeisekai.stream"
        const val KUNCI_ADMIN = "kunci_admin"
        val JSON = "application/json; charset=utf-8".toMediaType()

        /** Kunci hasil tempel sering membawa spasi atau baris baru; huruf di luar ASCII tidak sah untuk header. */
        fun bersihkanKunci(teks: String) = teks.trim().filter { it.code in 0x21..0x7e }

        /** Hanya https, karena kunci Admin dikirim ke sana. Kosong = bawaan. */
        fun bersihkanAlamat(teks: String): String {
            val url = teks.trim().trimEnd('/')
            if (url.isEmpty() || url == VPS) return ""
            val sah = Regex("https://[A-Za-z0-9.-]+(:\\d+)?").matches(url) ||
                (BuildConfig.DEBUG && Regex("http://(localhost|127\\.0\\.0\\.1)(:\\d+)?").matches(url))
            require(sah) { "Alamat harus seperti https://vps.contoh.com" }
            return url
        }

        fun pesan(kode: Int, data: JSONObject): String {
            if (kode == 401) return "Kunci Admin salah. Periksa di Pengaturan."
            val nama = data.optJSONArray("conflicts")?.let { a -> (0 until minOf(5, a.length())).map { a.optString(it) } }.orEmpty()
            val teks = data.optString("error").ifEmpty { (data.opt("detail") as? String).orEmpty() }
            return when {
                teks.isEmpty() -> "Server menjawab $kode"
                nama.isEmpty() -> teks
                else -> "$teks: ${nama.joinToString()}"
            }
        }
    }
}

fun JSONObject.badanJson(): RequestBody = toString().toRequestBody(Jaringan.JSON)

/** Menunggu jawaban; pembatalan coroutine ikut membatalkan sambungannya. */
suspend fun Call.tunggu(): Response = suspendCancellableCoroutine { k ->
    k.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = k.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) = k.resume(response) { _, r, _ -> r.close() }
    })
}
