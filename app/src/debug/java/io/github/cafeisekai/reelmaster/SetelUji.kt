package io.github.cafeisekai.reelmaster

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.cafeisekai.reelmaster.jaringan.Jaringan

/** adb shell am broadcast -n .../io.github.cafeisekai.reelmaster.SetelUji --es alamat http://localhost:8088 --es kunci ... */
class SetelUji : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("alamat")?.let {
            Reel.setelan.alamatWorker.atur(it)
            Reel.setelan.alamatVps.atur(it)
        }
        intent.getStringExtra("rilis")?.let(Reel.setelan.alamatRilis::atur)
        intent.getStringExtra("kunci")?.let { Reel.brankas.simpan(Jaringan.KUNCI_ADMIN, it) }
    }
}
