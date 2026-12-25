package io.github.cafeisekai.reelmaster.pembaruan

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val JAM = 3600_000L
private const val HARI = 24 * JAM

@RunWith(RobolectricTestRunner::class)
class UjiAlur {
    @get:Rule
    val sementara = TemporaryFolder()

    private val server by lazy { RilisTiruan(sementara.newFolder("pembaruan")) }
    private val apk get() = File(server.folder, "reel-master-10100.apk")

    @After
    fun mati() = server.tutup()

    private fun AlurPembaruan.siapkan() = runBlocking {
        cekSekarang()
        unduh()
    }

    private val AlurPembaruan.t get() = tampilan.value

    @Test
    fun manifes_dibaca_dan_diunduh() {
        val a = server.alur()
        runBlocking { a.cekOtomatis() }
        assertEquals(Tahap.TAWARAN, a.t.tahap)
        assertTrue(a.t.lembar)
        assertEquals(listOf("Perbaikan unduhan", "Tampilan lebih rapi"), a.t.rilis!!.catatan)
        runBlocking { a.unduh() }
        assertEquals(Tahap.SIAP, a.t.tahap)
        assertArrayEquals(server.isi, apk.readBytes())
        assertEquals("tidak dipasang sendiri", 0, server.pemasang.dipasang.size)
    }

    @Test
    fun putus_lalu_lanjut() {
        val a = server.alur()
        server.putus = true
        a.siapkan()
        assertEquals(Tahap.TAWARAN, a.t.tahap)
        assertNotNull(a.t.galat)
        val bagian = File(server.folder, "reel-master-10100.apk.bagian")
        val sudah = bagian.length()
        assertTrue("ada bagian tersimpan: $sudah", sudah > 0 && sudah < server.isi.size)
        // Proses mati lalu dibuka lagi: tetap bisa dilanjutkan.
        val b = server.alur()
        assertEquals(sudah, b.t.diunduh)
        runBlocking { b.unduh() }
        assertEquals(Tahap.SIAP, b.t.tahap)
        val kedua = server.apk.last()
        assertEquals("bytes=$sudah-", kedua.headers["Range"])
        assertEquals("\"v1\"", kedua.headers["If-Range"])
        assertArrayEquals(server.isi, apk.readBytes())
    }

    @Test
    fun jeda_menyimpan_bagian_yang_sudah_ada() = runBlocking {
        val a = server.alur()
        a.cekSekarang()
        server.lambat = true
        val tugas = launch(Dispatchers.IO) { a.unduh() }
        while (a.t.diunduh == 0L) delay(10)
        tugas.cancelAndJoin()
        assertEquals(Tahap.TAWARAN, a.t.tahap)
        assertNull(a.t.galat)
        val sudah = File(server.folder, "reel-master-10100.apk.bagian").length()
        assertTrue("$sudah", sudah > 0 && sudah < server.isi.size)
        server.lambat = false
        a.unduh()
        assertEquals(Tahap.SIAP, a.t.tahap)
        assertEquals("bytes=$sudah-", server.apk.last().headers["Range"])
    }

    @Test
    fun server_mengabaikan_range_dimulai_dari_awal() {
        val a = server.alur()
        server.putus = true
        a.siapkan()
        server.abaikanRange = true
        runBlocking { a.unduh() }
        assertEquals(Tahap.SIAP, a.t.tahap)
        assertArrayEquals(server.isi, apk.readBytes())
    }

    @Test
    fun sha_salah_ditolak() {
        server.sha = "0".repeat(64)
        val a = server.alur()
        a.siapkan()
        assertEquals(Tahap.TAWARAN, a.t.tahap)
        assertTrue(a.t.galat!!.contains("SHA-256"))
        assertEquals(0, server.folder.listFiles()!!.size)
        a.pasang()
        assertEquals(0, server.pemasang.dipasang.size)
    }

    @Test
    fun tanda_tangan_berbeda_ditolak() {
        server.pemasang.apk = InfoApk(PAKET, 10100, setOf("lain"))
        val a = server.alur()
        a.siapkan()
        assertEquals(Tahap.TAWARAN, a.t.tahap)
        assertFalse(apk.exists())
    }

    @Test
    fun aturan_cocok() {
        val r = Rilis("1.1.0", 10100, PAKET, "https://x", 1, "0".repeat(64), emptyList())
        val kini = InfoApk(PAKET, 10000, setOf("a"))
        val baik = InfoApk(PAKET, 10100, setOf("a"))
        assertNull(cocokkan(baik, kini, r))
        assertNotNull(cocokkan(null, kini, r))
        assertNotNull(cocokkan(baik.copy(paket = "lain"), kini, r))
        assertNotNull(cocokkan(baik.copy(kode = 10000), kini, r))
        assertNotNull(cocokkan(baik.copy(kode = 10200), kini, r))
        assertNotNull(cocokkan(baik.copy(tanda = setOf("b")), kini, r))
        assertNotNull(cocokkan(baik.copy(tanda = emptySet()), kini.copy(tanda = emptySet()), r))
    }

    @Test
    fun dibatalkan_apk_tetap_ada_dan_pasang_lagi_tidak_mengunduh() {
        val a = server.alur()
        a.siapkan()
        val permintaan = server.apk.size + server.manifes
        a.pasang()
        assertEquals(Tahap.MEMASANG, a.t.tahap)
        server.pemasang.jawab!!(HasilPasang.Dibatalkan)
        assertEquals(Tahap.GAGAL, a.t.tahap)
        assertEquals(1, a.t.gagalPasang)
        assertTrue(apk.isFile)
        a.pasang()
        assertEquals(2, server.pemasang.dipasang.size)
        assertEquals(permintaan, server.apk.size + server.manifes)

        // Proses mati di tengah pemasangan: tetap bisa dipasang tanpa unduh.
        val b = server.alur()
        assertEquals(Tahap.SIAP, b.t.tahap)
        b.rapikan()
        b.pasang()
        assertEquals(3, server.pemasang.dipasang.size)
        assertEquals(permintaan, server.apk.size + server.manifes)
        assertTrue(apk.isFile)
    }

    @Test
    fun jawaban_dari_percobaan_lama_diabaikan() {
        val a = server.alur()
        a.siapkan()
        a.pasang()
        val lama = server.pemasang.jawab!!
        a.pasang()
        lama(HasilPasang.Dibatalkan)
        assertEquals(Tahap.MEMASANG, a.t.tahap)
        assertEquals(0, a.t.gagalPasang)
    }

    @Test
    fun dua_kali_gagal_lalu_pemasang_sistem() {
        val a = server.alur()
        a.siapkan()
        repeat(2) {
            a.pasang()
            server.pemasang.jawab!!(HasilPasang.Gagal("Sistem menolak"))
        }
        assertEquals(2, a.t.gagalPasang)
        assertEquals("hitungan bertahan", 2, server.alur().t.gagalPasang)
        a.pasangSistem()
        assertEquals(apk, server.pemasang.sistem.single())
        assertTrue(apk.isFile)
        assertEquals(1, server.apk.size)
    }

    @Test
    fun izin_pasang() {
        val a = server.alur()
        a.siapkan()
        server.pemasang.boleh = false
        a.pasang()
        assertTrue(a.t.perluIzin)
        assertEquals(0, server.pemasang.dipasang.size)
        a.mintaIzin()
        assertEquals(1, server.pemasang.mintaIzinDipanggil)
        a.lanjutkanSetelahIzin()
        assertEquals(0, server.pemasang.dipasang.size)
        server.pemasang.boleh = true
        a.lanjutkanSetelahIzin()
        assertEquals(1, server.pemasang.dipasang.size)
        assertFalse(a.t.perluIzin)
    }

    @Test
    fun apk_dihapus_setelah_versi_baru_terbuka_dan_dikabarkan_sekali() {
        val a = server.alur()
        assertFalse(a.rapikan())
        a.siapkan()
        a.pasang()
        server.pemasang.versi = 10100
        val b = server.alur()
        assertTrue(b.rapikan())
        assertEquals(Tahap.KOSONG, b.t.tahap)
        assertEquals(0, server.folder.listFiles()!!.size)
        assertFalse("hanya sekali", b.rapikan())
        assertFalse(server.alur().rapikan())
    }

    @Test
    fun apk_dihapus_setelah_7_hari() {
        val a = server.alur()
        a.siapkan()
        server.waktu += 7 * HARI - 1
        a.rapikan()
        assertTrue(apk.isFile)
        server.waktu += 2
        a.rapikan()
        assertFalse(apk.exists())
        assertEquals(Tahap.TAWARAN, a.t.tahap)
    }

    @Test
    fun apk_dihapus_bila_ada_versi_lebih_baru() {
        val a = server.alur()
        a.siapkan()
        runBlocking { a.cekSekarang() }
        assertTrue("versi sama: tetap disimpan", apk.isFile)
        assertEquals(Tahap.SIAP, a.t.tahap)
        server.kode = 10200
        server.versi = "1.2.0"
        runBlocking { a.cekSekarang() }
        assertFalse(apk.exists())
        assertEquals(Tahap.TAWARAN, a.t.tahap)
        assertEquals("1.2.0", a.t.rilis!!.versi)
    }

    @Test
    fun cek_otomatis_paling_sering_12_jam() {
        server.kode = 10000
        val a = server.alur()
        runBlocking { a.cekOtomatis() }
        server.waktu += 12 * JAM - 1
        runBlocking { a.cekOtomatis() }
        runBlocking { server.alur().cekOtomatis() }
        assertEquals(1, server.manifes)
        server.waktu += 1
        val b = server.alur()
        runBlocking { b.cekOtomatis() }
        assertEquals(2, server.manifes)
        assertNull("diam saat otomatis", b.t.pesanCek)
        runBlocking { b.cekSekarang() }
        assertEquals(3, server.manifes)
        assertEquals("Sudah versi terbaru", b.t.pesanCek)
        assertFalse(b.t.lembar)
    }

    @Test
    fun gagal_memeriksa_tidak_menunda_12_jam() {
        val a = AlurPembaruan(OkHttpClient(), "http://127.0.0.1:1/latest.json", server.folder, server.pemasang, server.simpanan, { server.waktu }, { true })
        runBlocking { a.cekOtomatis() }
        assertNull(a.t.pesanCek)
        runBlocking { a.cekSekarang() }
        assertTrue(a.t.pesanCek!!.startsWith("Gagal memeriksa"))
        assertEquals(0L, JSONObject(server.simpanan.isi!!).getLong("cek"))
    }

    @Test
    fun alamat_apk_bukan_https_ditolak() {
        val bawaan = AlurPembaruan(OkHttpClient(), server.manifesUrl, server.folder, server.pemasang, server.simpanan)
        runBlocking { bawaan.cekSekarang() }
        assertEquals(Tahap.KOSONG, bawaan.t.tahap)
        assertNull(bawaan.t.rilis)
    }
}
