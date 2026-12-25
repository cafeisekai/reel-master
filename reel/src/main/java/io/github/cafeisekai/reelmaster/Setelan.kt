package io.github.cafeisekai.reelmaster

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Satu pengaturan sederhana: dibaca sebagai StateFlow, ditulis lewat [atur]. */
class Pilihan<T>(private val baca: () -> T, private val tulis: (T) -> Unit) {
    private val isi = MutableStateFlow(baca())
    val aliran: StateFlow<T> = isi.asStateFlow()
    val nilai: T get() = isi.value

    fun atur(baru: T) {
        tulis(baru)
        isi.value = baru
    }
}

/** Pengaturan Reel Master yang bukan rahasia. Rahasia ada di [io.github.cafeisekai.reelmaster.kunci.Brankas]. */
class Setelan(konteks: Context) {
    val sp: SharedPreferences = konteks.getSharedPreferences("reel_setelan", Context.MODE_PRIVATE)

    val kunciSidikJari = saklar("kunci_sidik_jari", false)
    val buramRecents = saklar("buram_recents", false)
    val notifikasiJob = saklar("notifikasi_job", true)
    val hanyaWifi = saklar("hanya_wifi", true)

    /** Kosong = alamat bawaan. */
    val alamatVps = teks("alamat_vps", "")

    /** Alamat Worker hanya bisa diganti di APK debug (untuk uji dengan server tiruan). */
    val alamatWorker = teks("alamat_worker", "")

    /** latest.json pengganti, juga hanya berlaku di APK debug. */
    val alamatRilis = teks("alamat_rilis", "")

    fun saklar(kunci: String, bawaan: Boolean) =
        Pilihan({ sp.getBoolean(kunci, bawaan) }, { sp.edit { putBoolean(kunci, it) } })

    fun teks(kunci: String, bawaan: String) =
        Pilihan({ sp.getString(kunci, null) ?: bawaan }, { sp.edit { putString(kunci, it) } })

    fun angka(kunci: String, bawaan: Int) =
        Pilihan({ sp.getInt(kunci, bawaan) }, { sp.edit { putInt(kunci, it) } })
}
