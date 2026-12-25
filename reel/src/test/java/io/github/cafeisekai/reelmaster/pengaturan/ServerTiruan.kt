package io.github.cafeisekai.reelmaster.pengaturan

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.jaringan.Jaringan
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONObject
import org.junit.Assert.fail
import org.robolectric.Shadows.shadowOf

/** Server tiruan per jalur ("GET /api/x"). Jalur tanpa aturan dibalas seperti mesin lama (404 Not Found). */
class ServerTiruan(denganKunci: Boolean = true) {
    private val server = MockWebServer()
    private val aturan = java.util.concurrent.ConcurrentHashMap<String, () -> Pair<Int, String>>()
    val permintaan = CopyOnWriteArrayList<Triple<String, String, Boolean>>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val jalur = "${request.method} ${request.url.encodedPath}"
                permintaan.add(Triple(jalur, request.body?.utf8().orEmpty(), request.headers["Authorization"] != null))
                val (kode, isi) = aturan[jalur]?.invoke() ?: (404 to """{"detail":"Not Found"}""")
                return MockResponse(code = kode, body = isi)
            }
        }
        server.start()
        val alamat = server.url("/").toString().trimEnd('/')
        Reel.setelan.alamatWorker.atur(alamat)
        Reel.setelan.alamatVps.atur(alamat)
        if (denganKunci) Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, KUNCI)
    }

    fun balas(jalur: String, isi: String, kode: Int = 200) {
        aturan[jalur] = { kode to isi }
    }

    fun hitung(jalur: String) = permintaan.count { it.first == jalur }

    fun badan(jalur: String) = JSONObject(permintaan.last { it.first == jalur }.second)

    fun tutup() = server.close()

    companion object {
        val KUNCI = "k".repeat(40)
    }
}

/** Memajukan waktu looper utama dan jam Compose bersamaan. */
fun ComposeContentTestRule.maju(ms: Long) {
    shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    mainClock.advanceTimeBy(ms)
}

/** Menunggu jawaban server yang berjalan di thread sungguhan. */
fun ComposeContentTestRule.tunggu(syarat: () -> Boolean) {
    repeat(1000) {
        if (syarat()) return
        maju(16)
        Thread.sleep(5)
    }
    fail("Syarat tidak pernah terpenuhi")
}
