package io.github.cafeisekai.reelmaster.media

import android.content.Context
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.Ikon
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers

/** Pemuat gambar milik Media: lewat klien okhttp bersama, GIF dan WebP tetap bergerak. */
object Gambar {
    private var pemuat: ImageLoader? = null

    /** Uji Robolectric mendekode di thread utama: pustaka grafisnya gugur bila dipanggil dari belakang. */
    internal var dekode: CoroutineContext = Dispatchers.IO
        set(nilai) {
            field = nilai
            pemuat = null
        }

    fun pemuat(k: Context): ImageLoader = pemuat ?: ImageLoader.Builder(k.applicationContext)
        .decoderCoroutineContext(dekode)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { Reel.jaringan.klien }))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
        }
        .diskCache { DiskCache.Builder().directory(File(k.applicationContext.cacheDir, "media_gambar")).maxSizeBytes(200L shl 20).build() }
        .build().also { pemuat = it }
}

/** Gambar kecil; ikon di belakangnya terlihat selama belum termuat atau gagal. */
@Composable
fun GambarKecil(alamat: String?, @DrawableRes ikon: Int, modifier: Modifier = Modifier, ukuranIkon: Dp = 24.dp) =
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Ikon(ikon, null, Modifier.size(ukuranIkon), MaterialTheme.colorScheme.onSurfaceVariant)
        if (alamat != null) AsyncImage(alamat, null, Gambar.pemuat(LocalContext.current), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
