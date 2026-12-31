package io.github.cafeisekai.reelmaster.remoter

import android.os.Looper
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.UjiLayar
import io.github.cafeisekai.reelmaster.jaringan.Jaringan
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.robolectric.Shadows.shadowOf

data class Masuk(val metode: String, val jalur: String, val badan: String)

/** Server tiruan untuk Worker sekaligus mesin VPS. Jawaban ditentukan [jawab]. */
abstract class ServerUji : UjiLayar() {
    protected val server = MockWebServer()
    val masuk = CopyOnWriteArrayList<Masuk>()

    /** Dipanggil untuk setiap permintaan; null = 404 seperti mesin lama. */
    protected var jawab: (Masuk) -> MockResponse? = { null }

    /** Daftar job yang dikirim lewat WebSocket. */
    protected var jobsWs = JSONArray()
    /** Null = mesin yang belum mengenal Cloud Transfer. */
    protected var transferWs: JSONArray? = null
    val pesanWs = CopyOnWriteArrayList<String>()
    val soket = CopyOnWriteArrayList<WebSocket>()

    @Before
    fun nyalakanServer() {
        bersihkanPemegang()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/api/ws") return MockResponse.Builder().webSocketUpgrade(pendengar).build()
                val m = Masuk(request.method, request.url.encodedPath, request.body?.utf8().orEmpty())
                masuk += m
                return jawab(m) ?: balas("""{"detail":"Not Found"}""", 404)
            }
        }
        server.start()
        val alamat = server.url("/").toString().trimEnd('/')
        Reel.setelan.alamatWorker.atur(alamat)
        Reel.setelan.alamatVps.atur(alamat)
    }

    private val pendengar = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            soket += webSocket
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            pesanWs += text
            webSocket.send(JSONObject().put("jobs", jobsWs).putOpt("transfer", transferWs).toString())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
    }

    @After
    fun matikanServer() {
        bersihkanPemegang()
        soket.forEach { runCatching { it.cancel() } }
        server.close()
    }

    private fun bersihkanPemegang() {
        PemantauJob.kosongkan()
        KeadaanRemoter.kosongkan()
        AntreanKirim.lupakanIngatan()
        Reel.kemudi.apply {
            mintaTambahJob = null
            mintaKirimFile = null
            mintaBukaJob = null
            remoterMenunggu = false
            sembunyikanBilah = false
        }
    }

    fun pakaiKunci() = Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, "k".repeat(40))
    fun balas(isi: String, kode: Int = 200) = MockResponse(code = kode, body = isi)

    /** Menunggu sambil menjalankan antrean thread utama. */
    fun tunggu(syarat: () -> Boolean) = layar.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        syarat()
    }
}

fun jobJson(
    id: Int, stage: String, status: String, note: String = "", batch: String? = null,
    src: String = "https://contoh.test/koleksi-$id.zip", files: List<Pair<String, String>> = emptyList(), timer: Boolean = false,
): JSONObject = JSONObject()
    .put("id", id).put("stage", stage).put("status", status).put("note", note).put("batch", batch ?: JSONObject.NULL)
    .put("size", 1).put("src", JSONArray(listOf(src))).put("timer", timer)
    .put("files", JSONArray(files.map { JSONObject().put("name", it.first).put("state", it.second) }))
    .put("opsi", JSONObject().put("alat", "otomatis").put("preset", JSONObject.NULL).put("hardsub", JSONObject.NULL))
