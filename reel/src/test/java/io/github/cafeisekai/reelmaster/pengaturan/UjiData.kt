package io.github.cafeisekai.reelmaster.pengaturan

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UjiData {
    private val dasar = Preset(null, "Coba")

    @Test
    fun batas_preset() {
        assertTrue(periksaPreset(dasar, emptyList()).isEmpty())
        fun salah(p: Preset) = periksaPreset(p, emptyList()).keys
        for ((kurang, pas, lebih) in listOf(Triple("19", "20", "51"), Triple("19", "50", "51"))) {
            assertEquals(setOf("crf"), salah(dasar.copy(crf = kurang)))
            assertTrue(salah(dasar.copy(crf = pas)).isEmpty())
            assertEquals(setOf("crf"), salah(dasar.copy(crf = lebih)))
        }
        assertEquals(setOf("mbr"), salah(dasar.copy(mbr = "999")))
        assertEquals(setOf("mbr"), salah(dasar.copy(mbr = "12001")))
        assertTrue(salah(dasar.copy(mbr = "1000")).isEmpty() && salah(dasar.copy(mbr = "12000")).isEmpty())
        assertEquals(setOf("keyframe"), salah(dasar.copy(keyframe = "1")))
        assertEquals(setOf("keyframe"), salah(dasar.copy(keyframe = "11")))
        assertEquals(setOf("audio"), salah(dasar.copy(audio = "95")))
        assertEquals(setOf("audio"), salah(dasar.copy(audio = "")))
        assertEquals(setOf("nama"), salah(dasar.copy(nama = "a/b")))
        assertEquals(setOf("nama"), periksaPreset(dasar.copy(nama = "coba"), listOf("Coba")).keys)
        // Nama preset bawaan tidak diperiksa karena tidak bisa diubah.
        assertTrue(periksaPreset(dasar.copy(id = "2D", nama = "2D", bawaan = true), listOf("3D")).isEmpty())
        assertNotNull(peringatanKecepatan(7))
        assertNull(peringatanKecepatan(8))
    }

    @Test
    fun salin_preset() {
        val asal = Preset("2D", "2D", bawaan = true, diubah = true, crf = "30", font = "Huruf Saya")
        val s = asal.salinan(listOf("2D", "salinan 2d"))
        assertEquals("Salinan 2D 2", s.nama)
        assertNull(s.id)
        assertEquals(false, s.bawaan)
        val b = s.badan()
        assertTrue(!b.has("id"))
        assertEquals(30, b.getInt("crf"))
        assertEquals("Huruf Saya", b.getString("font"))
        // Semua isian yang diminta server ada.
        listOf("crf", "mbr", "kecepatan", "tinggi", "keyframe", "audio", "hardsub", "font", "ukuran_font", "garis_tepi").forEach { assertTrue(it, b.has(it)) }
    }

    @Test
    fun rclone_token_dan_badan() {
        assertEquals("""{"access_token":"abc","x":1}""", rapikanToken("Paste this --->\n{\"access_token\":\"ab\nc\",\"x\":1}\n<---End paste"))
        val data = DaftarRclone.dari(JSONObject(RCLONE))
        val drive = data.jenis.first()
        assertEquals(listOf("Token"), isianKurang(drive, emptyMap()))
        val b = badanRemote("g", drive, mapOf("token" to " {\"access_token\":\"t\"} ", "scope" to "", "asing" to "x"))
        assertEquals("""{"access_token":"t"}""", b.getJSONObject("isian").getString("token"))
        assertEquals(1, b.getJSONObject("isian").length())
        assertNotNull(periksaNamaRemote("-a", emptyList()))
        assertNotNull(periksaNamaRemote("yt", emptyList()))
        assertNotNull(periksaNamaRemote("gdrive", listOf("gdrive")))
        assertNull(periksaNamaRemote("gdrive.2", listOf("gdrive")))
    }

    @Test
    fun domain_dan_font() {
        assertEquals("contoh.com", rapikanDomain(" https://Contoh.com:443/a "))
        assertNull(rapikanDomain("contoh"))
        assertNull(Font.periksaBerkas("a.TTF", Font.MAKS))
        assertNotNull(Font.periksaBerkas("a.otf", Font.MAKS + 1))
        assertNotNull(Font.periksaBerkas("a.zip", 10))
    }
}
