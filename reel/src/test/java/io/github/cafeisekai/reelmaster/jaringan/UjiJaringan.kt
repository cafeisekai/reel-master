package io.github.cafeisekai.reelmaster.jaringan

import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.UjiLayar
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UjiJaringan : UjiLayar() {
    private val server = MockWebServer()

    @Before
    fun nyala() {
        server.start()
        val alamat = server.url("/").toString().trimEnd('/')
        Reel.setelan.alamatWorker.atur(alamat)
        Reel.setelan.alamatVps.atur(alamat)
    }

    @After
    fun mati() = server.close()

    private fun balas(kode: Int, isi: String) = server.enqueue(MockResponse(code = kode, body = isi))

    @Test
    fun kunci_dikirim_dan_galat_tidak_membocorkannya() = runBlocking {
        Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, "k".repeat(40))
        balas(409, """{"error":"Nama sudah digunakan","conflicts":["a.mp4","b.mp4"]}""")
        val g = runCatching { Reel.jaringan.worker("/v1/rename", JSONObject()) }.exceptionOrNull() as GalatServer
        assertEquals("Nama sudah digunakan: a.mp4, b.mp4", g.pesanPemakai())
        assertFalse(g.toString().contains("kkkk"))
        assertEquals("Bearer " + "k".repeat(40), server.takeRequest().headers["Authorization"])
    }

    @Test
    fun sinkron_membawa_kunci_bila_ada() = runBlocking {
        balas(200, """{"items":[]}""")
        Reel.jaringan.worker("/v1/sync?rev=0&id=")
        assertNull(server.takeRequest().headers["Authorization"])
        Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, "k".repeat(40)) // daftar media bisa dikunci untuk penonton
        balas(200, """{"items":[]}""")
        Reel.jaringan.worker("/v1/sync?rev=0&id=")
        assertEquals("Bearer " + "k".repeat(40), server.takeRequest().headers["Authorization"])
    }

    @Test
    fun tanpa_kunci_tidak_menghubungi_server() {
        assertThrows(BelumAdaKunci::class.java) { runBlocking { Reel.jaringan.vps("/api/jobs") } }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cek_kunci_dan_mesin_lama() = runBlocking {
        balas(400, """{"error":"ids kosong"}"""); assertTrue(Reel.jaringan.cekKunci(" abc\n"))
        assertEquals("Bearer abc", server.takeRequest().headers["Authorization"])
        balas(401, """{"error":"Kunci salah"}"""); assertFalse(Reel.jaringan.cekKunci("abc"))
        Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, "abc")
        balas(404, """{"detail":"Not Found"}""")
        assertEquals("Mesin VPS perlu diperbarui", runCatching { Reel.jaringan.vps("/api/vps") }.exceptionOrNull()!!.pesanPemakai())
    }

    @Test
    fun alamat_vps_hanya_https() {
        assertEquals("", Jaringan.bersihkanAlamat(" ${Jaringan.VPS}/ "))
        assertEquals("https://a.b:8443", Jaringan.bersihkanAlamat("https://a.b:8443/"))
        for (buruk in listOf("http://a.b", "https://a.b/x", "a.b", "https://a b")) assertThrows(IllegalArgumentException::class.java) { Jaringan.bersihkanAlamat(buruk) }
    }
}
