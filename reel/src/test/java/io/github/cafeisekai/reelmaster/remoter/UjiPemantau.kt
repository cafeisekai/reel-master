package io.github.cafeisekai.reelmaster.remoter

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import io.github.cafeisekai.reelmaster.Reel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class UjiPemantau : ServerUji() {
    private val antrean get() = PemantauJob.antrean.value

    @Test
    fun kunci_dikirim_daftar_diperbarui_sambung_ulang_dan_4401() {
        pakaiKunci()
        PemantauJob.jedaUlang = { 20 }
        jobsWs = JSONArray().put(jobJson(1, "formulir", "menunggu"))
        PemantauJob.mulai()
        tunggu { antrean.jobs?.size == 1 }
        assertEquals("""{"key":"${"k".repeat(40)}"}""", pesanWs[0])
        tunggu { Reel.kemudi.remoterMenunggu }

        soket[0].send(JSONObject().put("jobs", JSONArray().put(jobJson(1, "olah", "jalan")).put(jobJson(2, "unduh", "antre"))).toString())
        tunggu { antrean.jobs?.size == 2 && !Reel.kemudi.remoterMenunggu }

        jobsWs = JSONArray().put(jobJson(3, "unduh", "jalan"))
        soket[0].close(1001, "mati")
        tunggu { pesanWs.size == 2 && antrean.jobs?.singleOrNull()?.id == 3 }
        assertEquals(Sambungan.TERSAMBUNG, antrean.sambungan)

        soket[1].close(4401, "Kunci salah")
        tunggu { antrean.sambungan == Sambungan.KUNCI_SALAH }
        Thread.sleep(200)
        assertEquals(2, pesanWs.size)
        assertEquals(1, antrean.jobs?.size) // daftar terakhir tidak hilang
    }

    @Test
    fun putus_daftar_tetap_dan_berhenti_tidak_menyambung_lagi() {
        pakaiKunci()
        PemantauJob.jedaUlang = { 60_000 }
        jobsWs = JSONArray().put(jobJson(1, "unduh", "jalan"))
        PemantauJob.mulai()
        PemantauJob.mulai()
        tunggu { antrean.jobs != null }
        assertEquals(1, pesanWs.size)
        soket[0].close(1011, "galat")
        tunggu { antrean.sambungan == Sambungan.TERPUTUS }
        assertEquals(1, antrean.jobs?.size)
        PemantauJob.berhenti()
        Thread.sleep(100)
        assertEquals(1, pesanWs.size)
        PemantauJob.mulai()
        tunggu { pesanWs.size == 2 && antrean.sambungan == Sambungan.TERSAMBUNG }
        PemantauJob.jedaUlang = { 1000 }
    }

    @Test
    fun tanpa_kunci_lalu_kunci_diisi() {
        PemantauJob.mulai()
        tunggu { antrean.sambungan == Sambungan.TANPA_KUNCI }
        assertEquals(0, server.requestCount)
        pakaiKunci()
        tunggu { antrean.sambungan == Sambungan.TERSAMBUNG }
    }

    private fun notifikasi() = shadowOf(Reel.app.getSystemService(NotificationManager::class.java)).allNotifications

    @Test
    fun satu_kejadian_satu_notifikasi() {
        val komponen = ComponentName(Reel.app.packageName, "Utama")
        shadowOf(Reel.app.packageManager).addActivityIfNotPresent(komponen)
        shadowOf(Reel.app.packageManager).addIntentFilterForActivity(
            komponen, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        val lama = Job(9, "selesai", "selesai", batch = "lama-sekali")
        Notifikasi.proses(Reel.app, listOf(lama, Job(1, "olah", "jalan")))
        assertEquals(0, notifikasi().size) // yang sudah lama selesai tidak diumumkan

        val form = Job(1, "formulir", "menunggu", batch = "rahasia-1")
        repeat(3) { Notifikasi.proses(Reel.app, listOf(lama, form)) }
        val n = notifikasi().single()
        assertEquals("Job menunggu formulir", n.extras.getString("android.title"))
        assertEquals("#1 rahasia-1", n.extras.getCharSequence("android.text").toString())
        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, n.visibility)
        assertNull(n.publicVersion.extras.getCharSequence("android.text"))
        assertEquals(1, shadowOf(n.contentIntent).savedIntent.getIntExtra(Notifikasi.EXTRA_BUKA_JOB, 0))

        // Kembali berjalan: notifikasi ditarik; gagal dua kali = dua kejadian.
        Notifikasi.proses(Reel.app, listOf(lama, Job(1, "olah", "jalan")))
        assertEquals(0, notifikasi().size)
        Notifikasi.proses(Reel.app, listOf(lama, Job(1, "olah", "gagal")))
        assertEquals("Job gagal", notifikasi().single().extras.getString("android.title"))
        Notifikasi.tutup(Reel.app, 1)
        Notifikasi.proses(Reel.app, listOf(lama, Job(1, "olah", "gagal")))
        assertEquals(0, notifikasi().size)

        // Disimpan di HP, jadi tetap tidak berulang setelah proses mati; dimatikan = diam.
        assertEquals("gagal", Reel.app.getSharedPreferences("reel_notif", Context.MODE_PRIVATE).getString("1", null))
        Reel.setelan.notifikasiJob.atur(false)
        Notifikasi.proses(Reel.app, listOf(Job(2, "ekstrak", "menunggu", "Sandi arsip diperlukan")))
        assertEquals(0, notifikasi().size)
    }

    @Test
    fun isian_dihapus_saat_job_hilang() {
        pakaiKunci()
        SimpananIsian.simpan(1, JSONObject().put("base", "a"))
        SimpananIsian.simpan(2, JSONObject().put("base", "b"))
        assertEquals("a", SimpananIsian.ambil(1)!!.getString("base"))
        jobsWs = JSONArray().put(jobJson(1, "formulir", "menunggu"))
        PemantauJob.mulai()
        tunggu { SimpananIsian.ambil(2) == null }
        assertEquals("a", SimpananIsian.ambil(1)!!.getString("base"))
    }
}
