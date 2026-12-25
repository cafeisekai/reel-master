package io.github.cafeisekai.reelmaster.media

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import io.github.cafeisekai.reelmaster.R
import io.github.cafeisekai.reelmaster.Reel
import io.github.cafeisekai.reelmaster.ui.Ikon
import io.github.cafeisekai.reelmaster.ui.TombolIkon
import io.github.cafeisekai.reelmaster.ui.teksDurasi
import java.io.File
import kotlinx.coroutines.delay

/** Cache potongan video, supaya memutar ulang dan menggeser tidak mengunduh lagi. Satu per folder. */
@OptIn(UnstableApi::class)
private object CacheVideo {
    private var cache: SimpleCache? = null

    fun sumber(k: Context): CacheDataSource.Factory {
        val c = cache ?: SimpleCache(
            File(k.applicationContext.cacheDir, "media_video"), LeastRecentlyUsedCacheEvictor(300L shl 20),
            StandaloneDatabaseProvider(k.applicationContext),
        ).also { cache = it }
        return CacheDataSource.Factory().setCache(c).setUpstreamDataSourceFactory(OkHttpDataSource.Factory(Reel.jaringan.klien))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}

/** Layar penuh: geser ke media berikutnya dalam urutan yang sama dengan daftar. */
@Composable
fun Penampil(vm: MediaVm, media: List<Media>) {
    var terakhir by remember { mutableIntStateOf(media.indexOfFirst { it.id == vm.tonton }.coerceAtLeast(0)) }
    if (media.isEmpty()) {
        LaunchedEffect(Unit) { vm.tonton = null }
        return
    }
    // Yang ditonton sudah dipindah atau dihapus: lanjut ke yang ada di posisinya.
    val posisi = media.indexOfFirst { it.id == vm.tonton }.takeIf { it >= 0 } ?: terakhir.coerceIn(0, media.lastIndex)
    val daftar by rememberUpdatedState(media)
    val halaman = rememberPagerState(posisi) { daftar.size }
    var kendali by rememberSaveable { mutableStateOf(true) }
    var diperbesar by remember { mutableStateOf(false) }
    val kini = media[posisi]

    LaunchedEffect(media) {
        if (halaman.currentPage != posisi) halaman.scrollToPage(posisi)
        vm.tonton = media[posisi].id
        snapshotFlow { halaman.settledPage }.collect { n ->
            daftar.getOrNull(n)?.let {
                terakhir = n
                vm.tonton = it.id
            }
        }
    }

    val aktivitas = LocalActivity.current
    val tampilan = LocalView.current
    DisposableEffect(Unit) {
        tampilan.keepScreenOn = true
        onDispose {
            tampilan.keepScreenOn = false
            aktivitas?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    val tegak = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    BackHandler { vm.tonton = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(halaman, Modifier.fillMaxSize(), key = { daftar[it].id }, userScrollEnabled = !diperbesar) { n ->
            val m = daftar[n]
            val aktif = n == halaman.settledPage
            if (m.video) HalamanVideo(vm.db, m, aktif, kendali) { kendali = !kendali }
            else HalamanGambar(vm.db, m, aktif, { diperbesar = it }) { kendali = !kendali }
        }
        if (kendali) {
            Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = Color.Black.copy(alpha = 0.6f), contentColor = Color.White) {
                Row(Modifier.statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TombolIkon(R.drawable.lucide_arrow_left, "Tutup") { vm.tonton = null }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(kini.nama, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text("${posisi + 1} dari ${media.size}", style = MaterialTheme.typography.labelSmall)
                    }
                    TombolIkon(R.drawable.lucide_info, "Info") { vm.buka(Jendela.Info(kini.id)) }
                    TombolIkon(R.drawable.lucide_rotate_cw, "Putar layar") {
                        aktivitas?.requestedOrientation =
                            if (tegak) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    }
                }
            }
            BilahAksi(vm, listOf(kini.id), Modifier.align(Alignment.BottomCenter), gelap = true)
        }
    }
}

@Composable
private fun HalamanGambar(db: Db, m: Media, aktif: Boolean, saatPerbesar: (Boolean) -> Unit, saatKetuk: () -> Unit) {
    var skala by remember { mutableFloatStateOf(1f) }
    var geser by remember { mutableStateOf(Offset.Zero) }
    var gagal by remember { mutableStateOf(false) }
    var coba by remember { mutableIntStateOf(0) }
    val ketuk by rememberUpdatedState(saatKetuk)
    val perbesar by rememberUpdatedState(saatPerbesar)
    fun atur(s: Float, g: Offset, lebar: Int, tinggi: Int) {
        skala = s.coerceIn(1f, 6f)
        val x = lebar * (skala - 1) / 2
        val y = tinggi * (skala - 1) / 2
        geser = Offset(g.x.coerceIn(-x, x), g.y.coerceIn(-y, y))
        perbesar(skala > 1f)
    }
    LaunchedEffect(aktif) {
        if (!aktif) {
            skala = 1f
            geser = Offset.Zero
        } else perbesar(skala > 1f)
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { ketuk() }, onDoubleTap = { atur(if (skala > 1f) 1f else 2.5f, Offset.Zero, size.width, size.height) })
            }
            .pointerInput(Unit) {
                // Satu jari saat belum diperbesar dibiarkan untuk geser antar media.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        if (e.changes.size > 1 || skala > 1f) {
                            atur(skala * e.calculateZoom(), geser + e.calculatePan(), size.width, size.height)
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Gambar bergerak memakai file asli; gambar diam cukup pratinjaunya.
        val alamat = if (m.bergerak) db.alamatFile(m) else db.alamatPoster(m)
        androidx.compose.runtime.key(coba) {
            AsyncImage(
                alamat, m.nama, Gambar.pemuat(LocalContext.current),
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = skala
                    scaleY = skala
                    translationX = geser.x
                    translationY = geser.y
                },
                contentScale = ContentScale.Fit,
                onState = { gagal = it is AsyncImagePainter.State.Error },
            )
        }
        if (gagal) Gagal("Gambar tidak bisa dimuat. Periksa internet.") { coba++ }
    }
}

@Composable
private fun Gagal(teks: String, ulang: () -> Unit) = Column(
    Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Ikon(R.drawable.lucide_image_off, null, Modifier.size(40.dp), Color.White)
    Text(teks, color = Color.White)
    TextButton(onClick = ulang) { Text("Coba lagi") }
}

/** Hanya halaman aktif yang punya pemutar; yang lain menampilkan posternya. */
@Composable
private fun HalamanVideo(db: Db, m: Media, aktif: Boolean, kendali: Boolean, saatKetuk: () -> Unit) =
    Box(Modifier.fillMaxSize().pointerInput(saatKetuk) { detectTapGestures { saatKetuk() } }, contentAlignment = Alignment.Center) {
        if (aktif) PemutarVideo(db.alamatFile(m), kendali)
        else AsyncImage(db.alamatPoster(m), m.nama, Gambar.pemuat(LocalContext.current), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }

@OptIn(UnstableApi::class)
@Composable
private fun PemutarVideo(alamat: String, kendali: Boolean) {
    val k = LocalContext.current
    // Posisi dan jeda disimpan supaya tidak mulai dari awal setelah layar kunci atau putar layar.
    var posisi by rememberSaveable(alamat) { mutableLongStateOf(0) }
    var mauMain by rememberSaveable(alamat) { mutableStateOf(true) }
    val pemutar = remember(alamat) {
        ExoPlayer.Builder(k).setMediaSourceFactory(DefaultMediaSourceFactory(CacheVideo.sumber(k))).build().apply {
            setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
            setMediaItem(MediaItem.fromUri(alamat), posisi)
            playWhenReady = mauMain
            prepare()
        }
    }
    var main by remember { mutableStateOf(mauMain) }
    var menyangga by remember { mutableStateOf(true) }
    var galat by remember { mutableStateOf(false) }
    var durasi by remember { mutableLongStateOf(0) }
    var digeser by remember { mutableStateOf<Float?>(null) }
    var lihat by remember { mutableLongStateOf(posisi) }

    DisposableEffect(pemutar) {
        val pendengar = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                main = playWhenReady
                mauMain = playWhenReady
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                menyangga = playbackState == Player.STATE_BUFFERING
                durasi = pemutar.duration.coerceAtLeast(0)
                if (playbackState == Player.STATE_READY) galat = false
            }

            override fun onPlayerError(error: PlaybackException) {
                galat = true
                menyangga = false
            }
        }
        pemutar.addListener(pendengar)
        onDispose {
            posisi = pemutar.currentPosition
            pemutar.removeListener(pendengar)
            pemutar.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        posisi = pemutar.currentPosition
        pemutar.pause()
    }
    // Hanya memantau saat kendali terlihat.
    LaunchedEffect(pemutar, kendali, main) {
        while (kendali) {
            lihat = pemutar.currentPosition
            if (!main) break
            delay(500)
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView({ PlayerView(it).apply { useController = false; player = pemutar } }, Modifier.fillMaxSize(), update = { it.player = pemutar })
        if (galat) Gagal("Video tidak bisa diputar. Periksa internet.") {
            galat = false
            pemutar.prepare()
        } else if (menyangga) CircularProgressIndicator(color = Color.White)
        else if (kendali) FilledIconButton(
            onClick = {
                if (main) pemutar.pause() else {
                    if (pemutar.playbackState == Player.STATE_ENDED) pemutar.seekTo(0)
                    pemutar.play()
                }
            },
            modifier = Modifier.size(64.dp), shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(Color.Black.copy(alpha = 0.6f), Color.White),
        ) { Ikon(if (main) R.drawable.lucide_pause else R.drawable.lucide_play, if (main) "Jeda" else "Putar", Modifier.size(32.dp)) }
        if (kendali && durasi > 0) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val kini = digeser?.let { (it * durasi).toLong() } ?: lihat
            Text(teksDurasi(kini), color = Color.White, style = MaterialTheme.typography.labelMedium)
            Slider(
                digeser ?: (lihat.toFloat() / durasi).coerceIn(0f, 1f), { digeser = it }, Modifier.weight(1f).padding(horizontal = 8.dp),
                onValueChangeFinished = {
                    digeser?.let {
                        lihat = (it * durasi).toLong()
                        pemutar.seekTo(lihat)
                    }
                    digeser = null
                },
            )
            Text(teksDurasi(durasi), color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}
