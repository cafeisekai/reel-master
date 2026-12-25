package io.github.cafeisekai.reelmaster.remoter

import android.net.Uri
import io.github.cafeisekai.reelmaster.Reel
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Potongan 4 byte; dua berkas 10 dan 6 byte = potongan 0-2 dan 3-4. */
class UjiUnggah : ServerUji() {
    private val diterima = sortedMapOf<Int, String>()
    private val cepat = listOf(5L, 5L)

    private fun sumber() = SumberAndroid(Reel.app)

    private fun berkas(nama: String, isi: String): BerkasKirim {
        val f = File(Reel.app.cacheDir, nama).apply { writeText(isi) }
        return sumber().keterangan(Uri.fromFile(f))
    }

    private fun antre(batch: String? = null): Kiriman {
        pakaiKunci()
        Reel.setelan.hanyaWifi.atur(false)
        return AntreanKirim.tambah(listOf(berkas("a.bin", "ABCDEFGHIJ"), berkas("b.bin", "klmnop")), batch, null, null)
    }

    private fun biasa(m: Masuk, potong: (Int) -> MockResponse? = { null }): MockResponse? = when {
        m.jalur == "/api/unggah" -> balas("""{"id":"ab12","potongan":4,"jumlah":5,"berkas":[{"nama":"a.bin","awal":0,"jumlah":3},{"nama":"b.bin","awal":3,"jumlah":2}]}""")
        m.metode == "PUT" -> {
            val n = m.jalur.substringAfterLast('/').toInt()
            potong(n) ?: run {
                diterima[n] = m.badan
                balas("""{"diterima":${diterima.size},"jumlah":5}""")
            }
        }
        m.jalur == "/api/unggah/ab12" -> balas(JSONObject().put("id", "ab12").put("potongan", 4).put("jumlah", 5).put("ada", JSONArray(diterima.keys)).toString())
        m.jalur == "/api/unggah/ab12/selesai" -> balas("""{"id":31}""")
        m.jalur == "/api/unggah/ab12/batal" -> balas("""{"id":"ab12"}""")
        else -> null
    }

    private fun put() = masuk.filter { it.metode == "PUT" }.map { it.jalur.substringAfterLast('/').toInt() }

    @Test
    fun putus_di_tengah_lalu_lanjut_hanya_yang_kurang() = runBlocking {
        antre()
        var putus = true
        jawab = { m ->
            biasa(m) { n -> if (putus && n >= 2) MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build() else null }
        }
        assertEquals(false, AntreanKirim.jalankan(sumber(), cepat))
        assertEquals(listOf(0, 1), diterima.keys.toList())
        assertEquals("ab12", AntreanKirim.aliran().value.single().id)

        // Proses mati: keadaan dibaca ulang dari HP.
        AntreanKirim.lupakanIngatan()
        putus = false
        masuk.clear()
        assertEquals(true, AntreanKirim.jalankan(sumber(), cepat))
        assertEquals(listOf(2, 3, 4), put())
        assertEquals(listOf("ABCD", "EFGH", "IJ", "klmn", "op"), diterima.values.toList())
        assertEquals(0, masuk.count { it.jalur == "/api/unggah" })
        assertEquals("""{"batch":null,"preset":null,"hardsub":null}""".length, masuk.last().badan.length)
        assertEquals(31, AntreanKirim.jobBaru.value)
        assertTrue(AntreanKirim.aliran().value.isEmpty())
    }

    @Test
    fun badan_daftar_dan_gangguan_sesaat_diulang() = runBlocking {
        antre("set-satu")
        var gagal = 1
        jawab = { m -> biasa(m) { n -> if (n == 1 && gagal-- > 0) balas("""{"detail":"sibuk"}""", 502) else null } }
        assertEquals(true, AntreanKirim.jalankan(sumber(), cepat))
        assertEquals(listOf(0, 1, 1, 2, 3, 4), put())
        assertEquals("""{"berkas":[{"nama":"a.bin","ukuran":10},{"nama":"b.bin","ukuran":6}]}""", masuk.first().badan)
        assertEquals("set-satu", JSONObject(masuk.last().badan).getString("batch"))
    }

    @Test
    fun ruang_kurang_507() = runBlocking {
        antre()
        jawab = { balas("""{"detail":"Ruang tidak cukup","butuh":5368709120,"tersedia":1073741824}""", 507) }
        assertEquals(true, AntreanKirim.jalankan(sumber(), cepat))
        val k = AntreanKirim.aliran().value.single()
        assertEquals("Ruang VPS kurang. Butuh 5,00 GB, tersedia 1,00 GB. Bersihkan di tab VPS, lalu coba lagi.", k.galat)
        assertEquals(false, k.tamat)
        assertEquals(1, masuk.size)
    }

    @Test
    fun batal_saat_berjalan_menghentikan_dan_membuang_di_server() = runBlocking {
        val k = antre()
        jawab = { m -> biasa(m) { n -> if (n == 1) MockResponse.Builder().headersDelay(20, TimeUnit.SECONDS).build() else null } }
        launch(Dispatchers.IO) {
            while (put().size < 2) Thread.sleep(5)
            AntreanKirim.batal(k.kode)
        }
        val mulai = System.currentTimeMillis()
        assertEquals(true, AntreanKirim.jalankan(sumber(), cepat))
        assertTrue(System.currentTimeMillis() - mulai < 10_000)
        assertTrue(AntreanKirim.aliran().value.isEmpty())
        tunggu { masuk.any { it.jalur == "/api/unggah/ab12/batal" } }
        assertEquals(listOf(0, 1), put())
    }

    @Test
    fun berkas_berubah_di_tengah_dibatalkan() = runBlocking {
        antre()
        jawab = { m -> biasa(m) { n -> if (n == 0) File(Reel.app.cacheDir, "a.bin").appendText("zz").let { null } else null } }
        assertEquals(true, AntreanKirim.jalankan(sumber(), cepat))
        val k = AntreanKirim.aliran().value.single()
        assertEquals("a.bin berubah sejak dipilih. Kirim ulang file yang baru.", k.galat)
        assertEquals(true, k.tamat)
        assertEquals(listOf(0), put())
        assertEquals(1, masuk.count { it.jalur == "/api/unggah/ab12/batal" })
    }

    @Test
    fun berkas_hilang_sebelum_mulai() = runBlocking {
        antre()
        File(Reel.app.cacheDir, "b.bin").delete()
        assertEquals(true, AntreanKirim.jalankan(sumber(), cepat))
        assertEquals("b.bin tidak ada lagi di HP.", AntreanKirim.aliran().value.single().galat)
        assertEquals(0, masuk.size)
    }

    @Test
    fun kiriman_yang_sudah_jadi_job_tidak_dikirim_ulang() = runBlocking {
        val k = antre()
        AntreanKirim.simpan(k.copy(id = "ab12", potongan = 4, peta = listOf(0 to 3, 3 to 2)))
        jawab = { m -> if (m.jalur == "/api/unggah/ab12") balas("""{"detail":"Kiriman tidak ada atau sudah kedaluwarsa"}""", 404) else biasa(m) }
        assertEquals(true, AntreanKirim.jalankan(sumber(), cepat))
        assertEquals(31, AntreanKirim.jobBaru.value)
        assertEquals(0, put().size)
    }

    @Test
    fun hanya_wifi_menunggu_tanpa_gagal() = runBlocking {
        antre()
        Reel.setelan.hanyaWifi.atur(true)
        // Jaringan bawaan Robolectric adalah seluler, jadi dianggap berbayar.
        assertTrue(AntreanKirim.jaringanBerbayar())
        assertEquals(false, AntreanKirim.jalankan(sumber(), cepat))
        assertEquals(null, AntreanKirim.aliran().value.single().galat)
        assertEquals(0, masuk.size)
    }

    @Test
    fun berkas_lebih_pendek_saat_dialirkan() = runBlocking {
        pakaiKunci()
        jawab = { m -> biasa(m) }
        val palsu = object : SumberBerkas {
            override fun periksa(b: BerkasKirim): String? = null
            override fun buka(b: BerkasKirim, posisi: Long) = "AB".byteInputStream()
        }
        var simpan: Kiriman? = null
        val hasil = runCatching { Pengirim(palsu, { simpan = it; true }, jeda = cepat).kirim(Kiriman("x", listOf(BerkasKirim("u", "a.bin", 10), BerkasKirim("v", "b.bin", 6)))) }
        val galat = hasil.exceptionOrNull()
        assertTrue("$galat", galat is GalatKirim && galat.tamat)
        assertTrue(galat !is IOException)
    }
}
