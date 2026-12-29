package io.github.cafeisekai.reelmaster.browser

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val SENTAKAN = 400L

/** Pindah tab dengan jari: halaman ikut bergerak, tab di sebelahnya masuk dari samping, lalu dilepas ke yang terdekat. */
class GeserTab(private val lingkup: CoroutineScope) {
    /** Geseran halaman dalam piksel; negatif = ke kiri. */
    var geser by mutableFloatStateOf(0f)
        private set
    /** Halaman yang digeser memakai gambarnya, supaya bergerak persis bersama bingkainya. */
    var pakaiPotret by mutableStateOf(false)
        private set
    /** Lebar satu halaman ditambah jaraknya. */
    var langkah = 1f
    private var jari = 0f
    private var tujuan: TabWeb? = null
    private var tugas: Job? = null

    val sebelah: TabWeb? get() = if (geser == 0f) null else KeadaanBrowser.sebelah(if (geser < 0) 1 else -1)

    fun mulai() {
        selesaikan() // geseran cepat berturut-turut: yang sebelumnya langsung dituntaskan
        val tab = KeadaanBrowser.aktif ?: return
        tugas = lingkup.launch { if (KeadaanBrowser.mesin.potret(tab) && KeadaanBrowser.aktif === tab) pakaiPotret = true }
    }

    fun seret(x: Float) {
        jari = (jari + x).coerceIn(-langkah, langkah)
        // Di ujung tidak ada tab lagi: tetap ikut jari sedikit supaya terasa mentok.
        geser = if (KeadaanBrowser.sebelah(if (jari < 0) 1 else -1) != null) jari else jari / 5
    }

    fun lepas(laju: Float, lajuMinimal: Float) {
        tugas?.cancel()
        val t = sebelah
        val pindah = t != null && if (abs(laju) > lajuMinimal) sign(laju) == sign(geser) else abs(geser) > langkah * 0.4f
        tujuan = t.takeIf { pindah }
        tugas = lingkup.launch {
            animate(geser, if (pindah) langkah * sign(geser) else 0f, laju, spring(stiffness = 500f, visibilityThreshold = 1f)) { x, _ -> geser = x }
            selesaikan()
        }
    }

    private fun selesaikan() {
        tugas?.cancel()
        tugas = null
        val t = tujuan?.takeIf { it in KeadaanBrowser.tabs }
        tujuan = null
        geser = 0f
        jari = 0f
        pakaiPotret = false
        if (t != null) KeadaanBrowser.pilih(t, digeser = true)
    }
}

/**
 * Geseran mendatar di elemen ini memindahkan tab. Dibaca sebelum tombol di dalamnya, jadi geseran tidak terhitung ketukan.
 * Dipasang di wadah yang diam: elemen yang ikut bergerak akan salah menghitung posisi jari.
 */
fun Modifier.geserPindahTab(g: GeserTab, boleh: (Offset) -> Boolean = { true }) = pointerInput(g) {
    awaitEachGesture {
        val awal = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!boleh(awal.position)) return@awaitEachGesture
        val laju = VelocityTracker().apply { addPosition(awal.uptimeMillis, awal.position) }
        var jarak = Offset.Zero
        var menggeser = false
        var lama = 0L
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == awal.id } ?: break
            laju.addPosition(c.uptimeMillis, c.position)
            val x = c.positionChange()
            jarak += x
            if (!menggeser && abs(jarak.y) > viewConfiguration.touchSlop && abs(jarak.y) > abs(jarak.x)) return@awaitEachGesture
            if (menggeser) g.seret(x.x)
            else if (abs(jarak.x) > viewConfiguration.touchSlop) {
                menggeser = true
                g.mulai()
                g.seret(jarak.x - viewConfiguration.touchSlop * sign(jarak.x))
            }
            if (menggeser) c.consume()
            lama = c.uptimeMillis - awal.uptimeMillis
            if (!c.pressed) break
        }
        if (!menggeser) return@awaitEachGesture
        // HP yang sedang berat melaporkan sedikit gerakan, lalu kecepatan akhirnya terbaca terlalu kecil atau nol.
        // Sentakan singkat memakai rata-ratanya, kecuali jari sudah berbalik arah.
        val akhir = laju.calculateVelocity().x
        val rata = if (lama in 1..SENTAKAN) jarak.x * 1000 / lama else 0f
        g.lepas(if (akhir * jarak.x >= 0 && abs(rata) > abs(akhir)) rata else akhir, 400.dp.toPx())
    }
}
