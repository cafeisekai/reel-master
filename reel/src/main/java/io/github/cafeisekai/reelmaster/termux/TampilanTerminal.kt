package io.github.cafeisekai.reelmaster.termux

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalSession
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/** 16 warna ANSI yang terbaca di latar gelap. */
private val PALET_GELAP = intArrayOf(
    0xff747889.toInt(), 0xffff7b84.toInt(), 0xff8fd68a.toInt(), 0xffe8c772.toInt(), 0xff82aaff.toInt(), 0xffd39bea.toInt(), 0xff6fd3d9.toInt(), 0xffd5d6dc.toInt(),
    0xff8b90a0.toInt(), 0xffff9ea4.toInt(), 0xffadeaa6.toInt(), 0xfffbdc92.toInt(), 0xffa9c4ff.toInt(), 0xffe6bbfa.toInt(), 0xff97ebf0.toInt(), 0xffffffff.toInt(),
)

/** 16 warna ANSI yang terbaca di latar terang (putih pun digelapkan). */
private val PALET_TERANG = intArrayOf(
    0xff1c1d21.toInt(), 0xffb3202e.toInt(), 0xff1e6b25.toInt(), 0xff7a5600.toInt(), 0xff1d4fbf.toInt(), 0xff8a2c9b.toInt(), 0xff00666e.toInt(), 0xff5c5e66.toInt(),
    0xff44464e.toInt(), 0xffc9303e.toInt(), 0xff24782c.toInt(), 0xff8a6100.toInt(), 0xff2c60d8.toInt(), 0xffa03cb3.toInt(), 0xff007780.toInt(), 0xff3b3d44.toInt(),
)

/** Terapkan warna tema ke semua sesi. Skema bawaan emulator bersifat global. */
fun terapkanWarna(sesi: List<TerminalSession>, latar: Color, teks: Color, kursor: Color) {
    val warna = TerminalColors.COLOR_SCHEME.mDefaultColors
    (if (latar.luminance() < 0.5f) PALET_GELAP else PALET_TERANG).copyInto(warna)
    warna[TextStyle.COLOR_INDEX_FOREGROUND] = teks.toArgb()
    warna[TextStyle.COLOR_INDEX_BACKGROUND] = latar.toArgb()
    warna[TextStyle.COLOR_INDEX_CURSOR] = kursor.toArgb()
    sesi.forEach { it.emulator?.mColors?.reset() }
}

/** Ctrl dan Alt lengket: berlaku untuk satu ketikan berikutnya. Juga pegangan ke tampilan untuk baris tombol. */
class KendaliTerminal {
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    var memilih by mutableStateOf(false)
    var tampilan: TerminalView? = null

    fun lepas() {
        ctrl = false
        alt = false
    }

    fun tombol(t: TombolTambahan, saatTempel: () -> Unit) {
        val v = tampilan ?: return
        fun kode(k: Int) {
            v.handleKeyCode(k, (if (ctrl) KeyHandler.KEYMOD_CTRL else 0) or (if (alt) KeyHandler.KEYMOD_ALT else 0))
            lepas()
        }
        // inputCodePoint sendiri membaca Ctrl/Alt lalu onCodePoint melepasnya.
        fun huruf(c: Char) = v.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD, c.code, false, false)
        when (t) {
            TombolTambahan.CTRL -> ctrl = !ctrl
            TombolTambahan.ALT -> alt = !alt
            TombolTambahan.ESC -> kode(KeyEvent.KEYCODE_ESCAPE)
            TombolTambahan.TAB -> kode(KeyEvent.KEYCODE_TAB)
            TombolTambahan.KIRI -> kode(KeyEvent.KEYCODE_DPAD_LEFT)
            TombolTambahan.BAWAH -> kode(KeyEvent.KEYCODE_DPAD_DOWN)
            TombolTambahan.ATAS -> kode(KeyEvent.KEYCODE_DPAD_UP)
            TombolTambahan.KANAN -> kode(KeyEvent.KEYCODE_DPAD_RIGHT)
            TombolTambahan.MIRING -> huruf('/')
            TombolTambahan.STRIP -> huruf('-')
            TombolTambahan.PIPA -> huruf('|')
            TombolTambahan.TEMPEL -> saatTempel()
        }
    }

    fun papanKetik(buka: Boolean) {
        val v = tampilan ?: return
        val imm = v.context.getSystemService(InputMethodManager::class.java)
        if (buka) {
            v.requestFocus()
            imm.showSoftInput(v, 0)
        } else imm.hideSoftInputFromWindow(v.windowToken, 0)
    }
}

internal class KlienTampilan(private val kendali: KendaliTerminal, var saatCubit: (Int) -> Unit) : TerminalViewClient {
    override fun onScale(scale: Float): Float {
        if (scale in 0.9f..1.1f) return scale
        saatCubit(if (scale > 1) 1 else -1)
        return 1f
    }

    override fun onSingleTapUp(e: MotionEvent) = kendali.papanKetik(true)
    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = false
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) {
        kendali.memilih = copyMode
    }

    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession) = false
    override fun onKeyUp(keyCode: Int, e: KeyEvent): Boolean {
        if (!KeyEvent.isModifierKey(keyCode)) kendali.lepas()
        return false
    }

    override fun onLongPress(event: MotionEvent) = false
    override fun readControlKey() = kendali.ctrl
    override fun readAltKey() = kendali.alt
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean {
        kendali.lepas() // Ctrl/Alt sudah dibaca pemanggil sebelum ini.
        return false
    }

    override fun onEmulatorSet() = Unit
    override fun logError(tag: String?, message: String?) = Unit
    override fun logWarn(tag: String?, message: String?) = Unit
    override fun logInfo(tag: String?, message: String?) = Unit
    override fun logDebug(tag: String?, message: String?) = Unit
    override fun logVerbose(tag: String?, message: String?) = Unit
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
    override fun logStackTrace(tag: String?, e: Exception?) = Unit
}

private const val HURUF_MIN = 8
private const val HURUF_MAKS = 28

@Composable
fun TampilanTerminal(
    p: PengelolaSesi,
    tab: SesiTab,
    kendali: KendaliTerminal,
    latar: Color,
    teks: Color,
    kursor: Color,
    modifier: Modifier = Modifier,
) {
    val rapat = LocalDensity.current.density
    val huruf = p.ukuranHuruf.aliran.collectAsStateNilai()
    val klien = remember(kendali) { KlienTampilan(kendali) {} }
    klien.saatCubit = { arah -> p.ukuranHuruf.atur((p.ukuranHuruf.nilai + arah).coerceIn(HURUF_MIN, HURUF_MAKS)) }
    val ukuranTerpasang = remember { intArrayOf(0) }
    // Warna hanya diterapkan saat tema berubah, supaya warna yang disetel program (OSC 4) tidak tertimpa.
    val warnaTerpasang = remember { arrayOfNulls<Any>(1) }
    BackHandler(kendali.memilih) { kendali.tampilan?.stopTextSelectionMode() }
    DisposableEffect(p, kendali) {
        onDispose {
            p.saatLayarBerubah = {}
            kendali.papanKetik(false)
            kendali.tampilan = null
        }
    }
    AndroidView(
        modifier = modifier.testTag("terminal").semantics { contentDescription = "Layar terminal" },
        factory = { konteks ->
            ukuranTerpasang[0] = 0
            TerminalView(konteks, null).apply {
                setTerminalViewClient(klien)
                isFocusable = true
                isFocusableInTouchMode = true
            }
        },
        update = { v ->
            kendali.tampilan = v
            val px = (huruf * rapat).toInt()
            if (ukuranTerpasang[0] != px) {
                ukuranTerpasang[0] = px
                v.setTextSize(px)
            }
            val warna = listOf(latar, teks, kursor)
            if (warnaTerpasang[0] != warna) {
                warnaTerpasang[0] = warna
                terapkanWarna(p.tab.map { it.terminal }, latar, teks, kursor)
            }
            v.setBackgroundColor(latar.toArgb())
            p.saatLayarBerubah = { sesi -> if (v.currentSession === sesi) v.onScreenUpdated() }
            v.attachSession(tab.terminal)
            v.onScreenUpdated()
        },
    )
}
