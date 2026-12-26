package io.github.cafeisekai.reelmaster.remoter

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.ui.Ikon

/** [urutan] dengan [apa] dipindah ke tempat [ke]. */
fun pindahkan(urutan: List<String>, apa: String, ke: String): List<String> {
    val tujuan = urutan.indexOf(ke)
    if (tujuan < 0 || apa !in urutan) return urutan
    return (urutan - apa).toMutableList().apply { add(tujuan, apa) }
}

/** Menyeret baris LazyColumn ke atas atau bawah. [boleh] = baris mana yang boleh ditempati baris yang diseret. */
internal class Penyeret(
    private val gulir: LazyListState, private val boleh: (kunci: String, ke: String) -> Boolean,
    private val pindah: (kunci: String, ke: String) -> Unit, private val selesai: () -> Unit,
) {
    var kunci by mutableStateOf<String?>(null); private set
    var geser by mutableFloatStateOf(0f); private set
    /** Posisi sebelum pemindahan terakhir: tata letak baru belum jadi selama posisinya masih sama. */
    private var lama: Int? = null

    fun mulai(k: String) { kunci = k; geser = 0f; lama = null }

    fun seret(jarak: Float) {
        geser += jarak
        periksa()
    }

    fun lepas() {
        if (kunci == null) return
        kunci = null
        geser = 0f
        selesai()
    }

    private fun kini(): LazyListItemInfo? = gulir.layoutInfo.visibleItemsInfo.firstOrNull { it.key == kunci }

    private fun periksa() {
        val k = kunci ?: return
        val ini = kini() ?: return
        if (ini.offset == lama) return
        lama = null
        val tengah = ini.offset + geser + ini.size / 2f
        val ke = gulir.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != k && tengah >= it.offset && tengah < it.offset + it.size && boleh(k, it.key.toString())
        } ?: return
        val baru = if (ke.offset > ini.offset) ke.offset + ke.size - ini.size else ke.offset
        // Tanpa ini daftar ikut tergulir bila baris teratas di layar yang bertukar tempat.
        if (minOf(ini.index, ke.index) <= gulir.firstVisibleItemIndex) gulir.requestScrollToItem(gulir.firstVisibleItemIndex, gulir.firstVisibleItemScrollOffset)
        lama = ini.offset
        geser += ini.offset - baru
        pindah(k, ke.key.toString())
    }

    /** Menggulir selama baris yang diseret menempel di tepi layar. */
    suspend fun gulirTepi(tepi: Float) {
        while (kunci != null) {
            withFrameNanos { }
            val ini = kini() ?: continue
            val atas = ini.offset + geser
            val batas = gulir.layoutInfo.viewportEndOffset - gulir.layoutInfo.afterContentPadding
            val lebih = when {
                atas + ini.size > batas - tepi -> atas + ini.size - (batas - tepi)
                atas < tepi -> atas - tepi
                else -> continue
            }
            geser += gulir.scrollBy((lebih / 6).coerceIn(-24f, 24f))
            periksa()
        }
    }
}

@Composable
internal fun GulirSaatMenyeret(p: Penyeret, tepi: Float) = LaunchedEffect(p.kunci != null) { p.gulirTepi(tepi) }

/** Baris yang sedang diseret melayang di atas yang lain; yang lain bergeser halus. */
@Composable
internal fun LazyItemScope.barisSeret(p: Penyeret, kunci: String): Modifier =
    if (p.kunci == kunci) Modifier.zIndex(1f).graphicsLayer { translationY = p.geser }
        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)) else Modifier.animateItem()

@Composable
internal fun Pegangan(p: Penyeret, kunci: String, keterangan: String) {
    val kini by rememberUpdatedState(p)
    Box(
        Modifier.size(48.dp).pointerInput(kunci) {
            detectVerticalDragGestures({ kini.mulai(kunci) }, { kini.lepas() }, { kini.lepas() }) { ubah, jarak ->
                ubah.consume()
                kini.seret(jarak)
            }
        },
        contentAlignment = Alignment.Center,
    ) { Ikon(R.drawable.lucide_grip_vertical, keterangan) }
}
