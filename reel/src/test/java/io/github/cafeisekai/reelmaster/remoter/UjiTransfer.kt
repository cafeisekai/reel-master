package io.github.cafeisekai.reelmaster.remoter

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.browser.KeadaanBrowser
import io.github.cafeisekai.reelmaster.browser.Tangkapan
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class UjiTransfer : ServerUji() {
    private fun transfer(id: Int, stage: String, status: String, note: String = "", tujuan: String = "gdrive:Film/2026", vararg src: String) =
        JSONObject().put("id", id).put("stage", stage).put("status", status).put("note", note).put("size", 1).put("timer", false).put("tujuan", tujuan)
            .put("src", JSONArray(src.toList().ifEmpty { listOf("https://contoh.test/koleksi-$id.zip") }))

    private fun ada(teks: String) = tunggu { layar.onAllNodesWithText(teks, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun hitung(teks: String) = layar.onAllNodesWithText(teks, substring = true).fetchSemanticsNodes().size
    private fun ket(teks: String) = layar.onNodeWithContentDescription(teks)
    private fun akhir() = masuk.last { it.metode == "POST" && it.jalur == "/api/transfer" }.badan.let(::JSONObject)

    private fun siap() {
        pakaiKunci()
        Reel.app.getSharedPreferences("reel_transfer", 0).edit().clear().commit()
        KeadaanRemoter.transfer = KeadaanTransfer()
        jawab = { m ->
            when (m.jalur) {
                "/api/rclone" -> balas("""{"ada":true,"remotes":[{"nama":"gdrive","jenis":"drive"},{"nama":"pikpak","jenis":"pikpak"}]}""")
                "/api/rclone/telusuri" -> balas(
                    if (JSONObject(m.badan).getString("jalur").isEmpty()) """{"isi":[{"nama":"Film","folder":true,"ukuran":0},{"nama":"Musik","folder":true,"ukuran":0},{"nama":"a.mp4","folder":false,"ukuran":5}]}"""
                    else """{"isi":[]}"""
                )
                "/api/transfer" -> balas("""{"id":90,"tujuan":"x"}""")
                "/api/presets" -> balas("""{"presets":[]}""")
                else -> if (m.jalur.startsWith("/api/jobs/")) balas("{}") else null
            }
        }
    }

    @Test
    fun aturan() {
        val j = bacaTransfer(JSONObject().put("transfer", JSONArray(listOf(
            transfer(5, "awan", "jalan", "kirim 45%  6532/14500 MB  5.0 MB/s  sisa 26 menit", src = arrayOf("https://a.test/x/Film%20A.mkv?k=1", "https://a.test/b")),
            transfer(4, "unduh", "antre"), transfer(3, "selesai", "selesai"), transfer(2, "unduh", "gagal"), transfer(1, "unduh", "jeda")))))!!
        assertEquals(0.45f, kemajuan(j[0]))
        assertEquals("5,0 MB/s", lajuCatatan(j[0]))
        assertEquals("Kirim ke cloud · berjalan", uraikan(j[0]).keadaan)
        assertTrue(namaTransfer(j[0]).endsWith(" dan 1 lainnya"))
        assertEquals("gdrive / Film / 2026", teksTujuan(j[0].tujuan!!))
        assertEquals("gdrive", teksTujuan("gdrive:"))
        assertEquals(mapOf(KelompokTransfer.JALAN to listOf(5, 4, 1), KelompokTransfer.SELESAI to listOf(3), KelompokTransfer.GAGAL to listOf(2)), kelompokkanTransfer(j).mapValues { (_, v) -> v.map { it.id } })
        assertEquals(null, bacaTransfer(JSONObject("""{"jobs":[]}""")))
        assertEquals(0.3f, kemajuan(bacaTransfer(JSONObject().put("transfer", JSONArray(listOf(transfer(6, "ekstrak", "jalan", "ekstrak 30%  0.60 GB dari 2.00 GB")))))!!.single()))
    }

    @Test
    fun dari_remoter_sampai_terkirim() {
        siap()
        transferWs = JSONArray()
        pasang { LayarRemoter() }
        ada("Antrean kosong")
        potret("transfer-tombol")
        ket("Cloud Transfer").performClick()
        ada("Belum ada transfer")
        potret("transfer-kosong")
        layar.onNodeWithText("Mulai transfer").performClick()
        layar.onNodeWithText("Link, satu per baris").performTextInput("https://a.test/film.mkv\nhttps://a.test/paket.rar")
        layar.onNodeWithText("Pilih akun dan folder").performClick()
        ada("pikpak")
        potret("transfer-akun")
        layar.onNodeWithText("gdrive").performClick()
        ada("1 file di folder ini tidak ditampilkan")
        layar.onNodeWithText("Film").performClick()
        ada("Folder ini masih kosong")
        layar.runOnUiThread { KeadaanRemoter.transfer.telusur.folderBaru("2026 baru") }
        ada("Kirim ke 2026 baru")
        potret("transfer-folder")
        assertFalse("folder yang belum ada tidak ditanyakan", masuk.any { "2026" in it.badan })
        layar.onNodeWithText("Kirim ke 2026 baru").performClick()
        ada("gdrive / Film / 2026 baru")
        potret("transfer-baru")
        layar.onNodeWithText("Mulai transfer").performScrollTo().performClick()
        ada("Transfer #90 masuk antrean")
        assertEquals("""["https://a.test/film.mkv","https://a.test/paket.rar"]""", akhir().getJSONArray("links").toString().replace("\\/", "/"))
        assertEquals("gdrive:Film/2026 baru", akhir().getString("tujuan"))
        assertEquals("tujuan diingat", "gdrive:Film/2026 baru", KeadaanTransfer().tujuan)
        assertEquals(Tampil.Transfer, KeadaanRemoter.tampil)
    }

    /** Kursor isian dalam dialog tidak pernah diam di Robolectric: dialognya hanya dipotret, mengetiknya diperiksa di emulator. */
    @Test
    fun dialog_folder_baru() {
        siap()
        val k = KeadaanRemoter.transfer
        pasang { LayarTujuan(k) }
        ada("pikpak")
        layar.onNodeWithText("gdrive").performClick()
        ada("Musik")
        layar.mainClock.autoAdvance = false
        ket("Folder baru").performClick()
        layar.mainClock.advanceTimeBy(1_000)
        captureScreenRoboImage("build/potret/transfer-folder-baru.png")
    }

    @Test
    fun daftar_dan_perintah() {
        siap()
        jobsWs = JSONArray(listOf(jobJson(7, "olah", "jalan", "file 1/2 40%")))
        transferWs = JSONArray(listOf(
            transfer(12, "awan", "jalan", "kirim 45%  6532/14500 MB  5.0 MB/s  sisa 26 menit", src = arrayOf("https://a.test/Film.mkv", "https://a.test/b.mkv")),
            transfer(11, "unduh", "gagal", "Di tujuan sudah ada a.mp4 dengan ukuran berbeda. Supaya tidak tertimpa, kirim ke folder lain", "pikpak:"),
            transfer(10, "selesai", "selesai", "3 file, 1.20 GB sudah di gdrive:Film/2026"),
        ))
        pasang { LayarRemoter() }
        ada("#7")
        assertEquals("transfer tidak ikut antrean ReelOFF", 0, hitung("#12"))
        potret("transfer-titik")
        ket("Cloud Transfer").performClick()
        ada("#12 Film.mkv dan 1 lainnya")
        ada("45% · 5,0 MB/s")
        potret("transfer-daftar")
        layar.onNodeWithText("Ulangi").performClick()
        tunggu { masuk.any { it.jalur == "/api/jobs/11/ulang" } }
        layar.onAllNodesWithText("Batal")[0].performClick()
        ada("Batalkan transfer #12?")
        layar.onNodeWithText("Batalkan transfer").performClick()
        tunggu { masuk.any { it.jalur == "/api/jobs/12/batal" } }
        ket("Menu Cloud Transfer").performClick()
        layar.onNodeWithText("Bersihkan yang selesai (1)").performClick()
        tunggu { masuk.any { it.jalur == "/api/jobs/10/batal" } }
        ada("1 transfer selesai disembunyikan")
        ket("Kembali").performClick()
        ada("#7")

        // Notifikasi transfer membuka layar Cloud Transfer, bukan antrean ReelOFF.
        Reel.kemudi.mintaBukaJob = 10
        ada("#10")
        assertEquals(Tampil.Transfer, KeadaanRemoter.tampil)
    }

    @Test
    fun ekstrak() {
        siap()
        transferWs = JSONArray(listOf(
            transfer(14, "ekstrak", "menunggu", "Sandi arsip belum cocok untuk paket 1.rar: reelctl sandi 14").put("ekstrak", true),
            transfer(13, "ekstrak", "jalan", "ekstrak 30%  0.60 GB dari 2.00 GB").put("ekstrak", true),
        ))
        val k = KeadaanRemoter.transfer
        k.pilihTujuan("gdrive:Film")
        k.sumber.teks = "https://a.test/a.rar"
        KeadaanRemoter.tampil = Tampil.TambahTransfer
        pasang { LayarRemoter() }
        assertFalse("bawaannya mati", k.badan(listOf("x"), "y").has("ekstrak"))
        assertEquals(0, hitung("Sandi arsip"))
        layar.onNodeWithText("Ekstrak sebelum dikirim").performScrollTo().performClick()
        layar.onNodeWithText("Sandi arsip (kosongkan bila tidak ada)").performScrollTo().performTextInput("rahasia")
        potret("transfer-ekstrak")
        layar.onNodeWithText("Mulai transfer").performScrollTo().performClick()
        ada("Transfer #90 masuk antrean")
        assertTrue(akhir().getBoolean("ekstrak"))
        assertEquals("rahasia", akhir().getString("sandi"))
        assertFalse(k.ekstrak)
        assertEquals("", k.sandi)
        ada("30%")
        ada("Arsip bersandi: paket 1.rar")
        potret("transfer-sandi")
        layar.mainClock.autoAdvance = false // kursor dialog tidak pernah diam di Robolectric
        layar.onNodeWithText("Isi sandi").performClick()
        layar.mainClock.advanceTimeBy(1_000)
        captureScreenRoboImage("build/potret/transfer-sandi-dialog.png")
        assertEquals(14, KeadaanRemoter.sandiUntuk)
        KeadaanRemoter.sandiUntuk = null
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xhdpi", fontScale = 1.3f)
    fun mesin_lama() {
        siap()
        pasang { LayarRemoter() }
        ada("Antrean kosong")
        potret("transfer-tombol-kecil")
        ket("Cloud Transfer").performClick()
        ada("Mesin VPS perlu diperbarui")
    }

    @Test
    fun dari_browser_membawa_cookie() {
        siap()
        transferWs = JSONArray()
        val k = KeadaanRemoter.transfer
        k.pilihTujuan("pikpak:Masuk")
        val a = Tangkapan("https://a.test/a.zip", "a.zip", 5, true, "sesi=rahasia", "UA", "https://a.test/")
        val b = Tangkapan("https://a.test/b.zip", "b.zip", 5, true, "sesi=rahasia")
        KeadaanBrowser.terkumpul.clear()
        KeadaanBrowser.terkumpul += listOf(a, b)
        KeadaanBrowser.sertakanKuki = true
        KeadaanBrowser.kirimKeCloud(listOf(a, b))
        pasang { if (KeadaanRemoter.tampil == Tampil.TambahTransfer) LayarTambahTransfer(k) }
        ada("Cookie dari browser ikut dipakai untuk 2 link")
        potret("transfer-browser")
        layar.onNodeWithText("Link, satu per baris").performTextReplacement(a.link) // link kedua dibuang
        layar.onNodeWithText("Mulai transfer").performScrollTo().performClick()
        tunggu { KeadaanRemoter.tampil == Tampil.Browser }
        val akses = akhir().getJSONObject("akses")
        assertEquals(listOf(a.link), akses.keys().asSequence().toList())
        assertEquals("sesi=rahasia", akses.getJSONObject(a.link).getString("kuki"))
        assertEquals(0, KeadaanBrowser.terkumpul.size)
        assertEquals("", k.sumber.teks)
        KeadaanBrowser.kosongkan()
    }
}
