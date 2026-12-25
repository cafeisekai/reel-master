package io.github.cafeisekai.reelmaster

import android.annotation.SuppressLint
import android.content.Context
import io.github.cafeisekai.reelmaster.jaringan.Jaringan
import io.github.cafeisekai.reelmaster.kunci.Brankas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Isi bersama Reel Master, dibuat sekali di Application.onCreate. */
@SuppressLint("StaticFieldLeak") // selalu applicationContext
object Reel {
    lateinit var app: Context
        private set
    lateinit var brankas: Brankas
        private set
    lateinit var setelan: Setelan
        private set
    lateinit var jaringan: Jaringan
        private set
    val kemudi = Kemudi()

    /** Untuk pekerjaan yang harus selesai walau layarnya ditutup. */
    val lingkup = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun mulai(konteks: Context, brankas: Brankas = Brankas(konteks.applicationContext)) {
        app = konteks.applicationContext
        this.brankas = brankas
        setelan = Setelan(app)
        jaringan = Jaringan(setelan, brankas)
    }
}
