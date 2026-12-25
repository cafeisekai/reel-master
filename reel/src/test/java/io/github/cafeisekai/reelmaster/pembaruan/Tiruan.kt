package io.github.cafeisekai.reelmaster.pembaruan

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject

const val PAKET = "io.github.cafeisekai.reelmaster"

class PemasangTiruan : Pemasang {
    var versi = 10000L
    var apk: InfoApk? = InfoApk(PAKET, 10100, setOf("tanda"))
    var boleh = true
    val dipasang = CopyOnWriteArrayList<File>()
    val sistem = CopyOnWriteArrayList<File>()
    var mintaIzinDipanggil = 0
    var jawab: ((HasilPasang) -> Unit)? = null

    override fun terpasang() = InfoApk(PAKET, versi, setOf("tanda"))
    override fun baca(apk: File) = this.apk
    override fun bolehMemasang() = boleh
    override fun mintaIzin() {
        mintaIzinDipanggil++
    }

    override fun pasang(apk: File, hasil: (HasilPasang) -> Unit) {
        jawab = hasil
        dipasang.add(apk)
    }

    override fun pasangSistem(apk: File) {
        sistem.add(apk)
    }
}

class SimpananTiruan : Simpanan {
    override var isi: String? = null
}

/** Rilis GitHub tiruan: latest.json dan berkas APK yang mendukung Range. */
class RilisTiruan(val folder: File) {
    val isi = ByteArray(300_000) { (it * 31).toByte() }
    var sha = MessageDigest.getInstance("SHA-256").digest(isi).joinToString("") { "%02x".format(it) }
    var kode = 10100L
    var versi = "1.1.0"

    /** Jawaban APK berikutnya diputus di tengah. */
    var putus = false
    var abaikanRange = false

    /** Kirim APK sedikit demi sedikit, supaya sempat dijeda. */
    var lambat = false
    val apk = CopyOnWriteArrayList<RecordedRequest>()
    var manifes = 0
    private val server = MockWebServer()
    val pemasang = PemasangTiruan()
    val simpanan = SimpananTiruan()
    var waktu = 1_800_000_000_000L

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/latest.json") {
                    manifes++
                    val o = JSONObject().put("version", versi).put("versionCode", kode).put("package", PAKET)
                        .put("apk", server.url("/apk").toString()).put("size", isi.size).put("sha256", sha)
                        .put("notes", JSONArray(listOf("Perbaikan unduhan", "Tampilan lebih rapi")))
                    return MockResponse(body = o.toString())
                }
                apk.add(request)
                val dari = request.headers["Range"]?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
                val b = MockResponse.Builder().addHeader("ETag", "\"v1\"")
                if (dari != null && !abaikanRange) {
                    b.code(206).addHeader("Content-Range", "bytes $dari-${isi.size - 1}/${isi.size}")
                    b.body(Buffer().write(isi, dari, isi.size - dari))
                } else {
                    b.code(200).body(Buffer().write(isi))
                }
                if (lambat) b.throttleBody(20_000, 50, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (putus) {
                    putus = false
                    b.onResponseBody(SocketEffect.ShutdownConnection)
                }
                return b.build()
            }
        }
        server.start()
    }

    val manifesUrl get() = server.url("/latest.json").toString()

    fun alur() = AlurPembaruan(OkHttpClient(), manifesUrl, folder, pemasang, simpanan, { waktu }, { true })

    fun tutup() = server.close()
}
