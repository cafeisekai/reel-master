package io.github.cafeisekai.reelmaster.remoter

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Termasuk semua contoh uji vps.test.mjs dari Admin lama. */
class UjiAturan {
    @Test
    fun satu_link_per_baris_tanpa_kembar() =
        assertEquals(listOf("https://a/1", "yt:https://b/2"), uraikanLink(" https://a/1 \n\nhttps://a/1\nyt:https://b/2"))

    @Test
    fun job_formulir() {
        val u = uraikan(Job(4, "formulir", "menunggu", "x", src = listOf("https://a/b/set.rar?t=1")))
        assertEquals(Uraian("#4 set.rar", "Formulir · menunggu", "Ketuk untuk mengisi formulir", Aksi.FORMULIR), u)
    }

    @Test
    fun formulir_lebih_awal() {
        val jobs = bacaJobs(org.json.JSONObject("""{"jobs":[{"id":1,"stage":"periksa","status":"antre","formulir_awal":false},
            {"id":2,"stage":"unduh","status":"jalan","formulir_awal":true},{"id":3,"stage":"olah","status":"jalan","catatan":"1 file tidak ikut"}]}"""))
        assertEquals(listOf(false, true, null), jobs.map { it.formulirAwal })
        assertEquals(listOf(null, null, "1 file tidak ikut"), jobs.map { it.catatan })
        assertEquals(listOf(Kelompok.ENCODE), jobs.map(::kelompok).distinct())
        assertNull(uraikan(jobs[0]).aksi)
        // Gangguan sementara dicoba lagi sendiri: pemakai tidak perlu dipanggil.
        val tunda = Job(4, "formulir", "menunggu", "Menyusun formulir: Daftar nama tidak bisa diambil. Dicoba lagi otomatis", timer = true)
        assertNull(uraikan(tunda).aksi)
        assertNull(kejadian(tunda))
        assertEquals(Kelompok.ENCODE, kelompok(tunda))
        val salah = uraikan(Job(4, "formulir", "menunggu", "Formulir perlu diperiksa: Nama sudah digunakan: A.mp4: reelctl isi 4"))
        assertEquals("Formulir perlu diperiksa: Nama sudah digunakan: A.mp4. Ketuk untuk memperbaikinya", salah.catatan)
        assertEquals(Aksi.FORMULIR, salah.aksi)
    }

    @Test
    fun sandi_label_dan_nama() {
        val u = uraikan(Job(1, "ekstrak", "menunggu", "Sandi arsip diperlukan: x", src = listOf("https://a/b.rar")))
        assertEquals(Aksi.SANDI, u.aksi)
        assertEquals(listOf("tag" to "a", "tag" to "b"), labelDari(mapOf("tag" to " a, ,b ", "actor" to "")))
        assertEquals("Kiriman dari HP", namaJob(Job(1, "olah", "jalan", src = listOf("unggah:abc"))))
        assertEquals("abcde", namaJob(Job(1, "olah", "jalan", batch = "abcde", src = listOf("unggah:abc"))))
        assertEquals("Job", namaJob(Job(1, "olah", "jalan")))
    }

    @Test
    fun tombol_sesuai_keadaan_job() {
        fun nama(stage: String, status: String, timer: Boolean = false) = tombolJob(Job(1, stage, status, timer = timer)).map { it.aksi }
        assertEquals(listOf("jeda", "batal"), nama("unduh", "jalan"))
        assertEquals(listOf("lanjut", "batal"), nama("olah", "jeda"))
        assertEquals(listOf("jeda", "ulang", "batal"), nama("upload", "menunggu", true))
        assertEquals(listOf("batal"), nama("formulir", "menunggu"))
        assertEquals(listOf("ulang", "batal"), nama("periksa", "gagal"))
        assertEquals(listOf("batal"), nama("selesai", "selesai"))
        assertEquals("Sembunyikan", tombolJob(Job(1, "selesai", "selesai"))[0].label)
    }

    @Test
    fun bar_kemajuan_dan_kecepatan() {
        assertEquals(0.4f, kemajuan(Job(1, "unduh", "jalan", "unduh 40%  1 GB")))
        assertNull(kemajuan(Job(1, "formulir", "menunggu")))
        val olah = Job(1, "olah", "jalan", "file 2/2  50%  30.0 fps", files = listOf(BerkasJob("a", "siap"), BerkasJob("b", "menunggu")))
        assertEquals(0.75f, kemajuan(olah))
        assertEquals("30,0 fps", lajuCatatan(olah))
        assertEquals(0.5f, kemajuan(Job(1, "upload", "jalan", files = listOf(BerkasJob("a", "terupload"), BerkasJob("b", "siap")))))
        val satu = listOf(BerkasJob("a", "siap"))
        val kirim = Job(1, "upload", "jalan", "upload 1/1: 001.mp4  71%  667/946 MB  1.3 MB/s  sisa 4 menit", files = satu)
        assertEquals(0.71f, kemajuan(kirim))
        assertEquals("1,3 MB/s", lajuCatatan(kirim))
        assertEquals(0.34f, kemajuan(kirim.copy(status = "menunggu", note = "Antrean IA penuh, dicoba lagi 1 menit (terkirim 34%)")))
        assertEquals(0f, kemajuan(kirim.copy(note = "upload 1/1: 001.mp4"))) // mesin lama atau file kecil
    }

    @Test
    fun laju_unduh_dari_selisih_catatan() {
        val h = PenghitungLaju()
        fun job(gb: String) = listOf(Job(3, "unduh", "jalan", "unduh 10%  $gb GB"))
        assertEquals(emptyMap<Int, Long>(), h.hitung(job("1.00"), 0))
        assertEquals(mapOf(3 to 10_000_000L), h.hitung(job("1.05"), 5_000))
        assertEquals(emptyMap<Int, Long>(), h.hitung(job("1.05"), 60_000)) // macet
        assertEquals(emptyMap<Int, Long>(), h.hitung(job("0.20"), 61_000)) // diulang dari awal
    }

    @Test
    fun kelompok_job() {
        assertEquals(Kelompok.MENUNGGU, kelompok(Job(1, "formulir", "menunggu")))
        assertEquals(Kelompok.MENUNGGU, kelompok(Job(1, "upload", "menunggu")))
        for (tahap in listOf("upload", "verifikasi", "catat", "bersihkan")) assertEquals(Kelompok.UPLOAD, kelompok(Job(1, tahap, "jalan")))
        assertEquals(Kelompok.UPLOAD, kelompok(Job(1, "upload", "menunggu", timer = true)))
        assertEquals(Kelompok.UPLOAD, kelompok(Job(1, "upload", "jeda")))
        assertEquals(Kelompok.ENCODE, kelompok(Job(1, "periksa", "menunggu", "Menunggu ruang disk: butuh 2 GB", timer = true)))
        for (status in listOf("jeda", "antre", "jalan")) assertEquals(Kelompok.ENCODE, kelompok(Job(1, "olah", status)))
        assertEquals(Kelompok.GAGAL, kelompok(Job(1, "olah", "gagal")))
        assertEquals(Kelompok.SELESAI, kelompok(Job(1, "selesai", "selesai")))
    }

    @Test
    fun dua_jalur_diurutkan_menurut_giliran() {
        val k = kelompokkan(listOf(Job(9, "unduh", "antre"), Job(8, "upload", "antre"), Job(7, "olah", "jalan"), Job(6, "unduh", "jeda"), Job(5, "upload", "jalan"), Job(4, "periksa", "antre")))
        assertEquals(listOf(7, 4, 9, 6), k[Kelompok.ENCODE]!!.map { it.id })
        assertEquals(listOf(5, 8), k[Kelompok.UPLOAD]!!.map { it.id })
        val file = (1..4).map { BerkasJob("$it", if (it == 1) "terupload" else "siap") }
        assertEquals(0.5f, kemajuan(Job(1, "upload", "jalan", "upload 2+3/4: 002.mp4 + 003.mp4  50%  400/800 MB  2.1 MB/s  sisa 3 menit", files = file)))
    }

    @Test
    fun nama_arsip_bersandi_dan_judul_kelompok() {
        assertEquals("a b.rar", arsipBersandi("Sandi arsip diperlukan untuk a b.rar: reelctl sandi 3"))
        assertEquals("bab/x.zip", arsipBersandi("Sandi arsip belum cocok untuk bab/x.zip (isi - untuk melewatinya): reelctl sandi 3"))
        assertNull(arsipBersandi("Sandi arsip diperlukan: reelctl sandi 3"))
        assertEquals(Aksi.SANDI, uraikan(Job(1, "ekstrak", "menunggu", "Sandi arsip belum cocok untuk a.rar: reelctl sandi 1")).aksi)
        assertEquals("Foto: satu album, 15 gambar", judulKelompok("foto", 15, true))
        assertEquals("Video: satu playlist, 26 file", judulKelompok("video", 26, true))
        assertEquals("Foto: 1 file, tampil sendiri", judulKelompok("foto", 1, true))
        assertEquals("Video: 3 file, tampil sendiri-sendiri", judulKelompok("video", 3, false))
    }

    @Test
    fun saran_kecepatan_hanya_bila_lama() {
        val info = Kecepatan.baca(JSONObject("""{"pilihan":[8,10],"preset":{"2D":8,"Real":10},"detik":{"2D":{"8":14700,"10":10890},"Real":{"8":100,"10":74}},"terukur":{"2D":true,"Real":false},"saran_di_atas":10800}"""))!!
        assertEquals("Lebih dari 3 jam. Kecepatan 10 memangkasnya jadi sekitar 3 jam 2 menit, mutunya nyaris sama tetapi filenya bisa lebih besar.", info.saran("2D", null))
        assertNull(info.saran("2D", 10))
        assertNull(info.saran("Real", 8))
        assertNull(info.saran("", null))
        assertNull(Kecepatan.baca(null))
        assertEquals(listOf("kurang dari 1 menit", "40 menit", "2 jam"), listOf(20L, 2400L, 7200L).map(::teksLama))
    }

    @Test
    fun baca_balasan_server() {
        val j = bacaJobs(JSONObject("""{"jobs":[{"id":7,"stage":"olah","status":"jalan","note":"","batch":null,"size":1,
            "src":["unggah:ab"],"timer":false,"files":[{"name":"a.mp4","state":"siap"}],
            "opsi":{"alat":"otomatis","preset":null,"hardsub":false}}]}""")).single()
        assertNull(j.batch)
        assertNull(j.preset)
        assertEquals(false, j.hardsub)
        assertEquals(listOf(BerkasJob("a.mp4", "siap")), j.files)
    }

    @Test
    fun saran_label_dan_urutan_folder() {
        assertEquals(listOf("Jepang"), saranLabel(listOf("Jepang", "Korea"), "jep"))
        val ada = listOf("Alpha", "Beta", "Gamma")
        assertEquals(ada, saranLabel(ada, ""))
        assertEquals(listOf("Alpha"), saranLabel(ada, "Alp"))
        assertEquals("yang sudah ada tetap terlihat walau diketik lengkap", listOf("Alpha"), saranLabel(ada, "alpha"))
        assertEquals(emptyList<String>(), saranLabel(ada, "Alpaca"))
        assertEquals(listOf("Beta", "Gamma"), saranLabel(ada, "Alpha, "))
        assertEquals("Korea, Jepang, ", sisipLabel("Korea, jep", "Jepang"))
        assertEquals("Korea, Jepang, ", sisipLabel("Korea, ", "Jepang"))
        val k = Katalog(listOf(Folder("a", "", "Seri 10"), Folder("b", "", "Seri 2"), Folder("c", "b", "Isi")).associateBy { it.id }, emptyMap())
        assertEquals(listOf("File (paling atas)" to 0, "Seri 2" to 1, "Isi" to 2, "Seri 10" to 1), k.pohon().map { it.first.nama to it.second })
    }
}
