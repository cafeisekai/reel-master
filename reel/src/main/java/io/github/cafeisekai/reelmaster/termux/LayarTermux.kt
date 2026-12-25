package io.github.cafeisekai.reelmaster.termux

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cafeisekai.reelmaster.Reel
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun <T> StateFlow<T>.collectAsStateNilai(): T = collectAsStateWithLifecycle().value

@Composable
fun LayarTermux() {
    val p = PengelolaSesi.satu
    val siap = p.siap.aliran.collectAsStateNilai()
    var panduan by rememberSaveable { mutableStateOf(false) }
    val minta = Reel.kemudi.mintaTerminal
    LaunchedEffect(minta) {
        if (minta != null) {
            p.tangani(minta)
            Reel.kemudi.mintaTerminal = null
        }
    }
    if (!siap || panduan) {
        BackHandler(siap) { panduan = false }
        LayarPanduan(p, saatKembali = if (siap) ({ panduan = false }) else null, saatSelesai = { panduan = false })
    } else {
        LayarTerminal(p, saatPanduan = { panduan = true })
    }
}

internal fun bukaTermux(konteks: Context) {
    val niat = konteks.packageManager.getLaunchIntentForPackage(PAKET_TERMUX) ?: return
    runCatching { konteks.startActivity(niat.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

internal const val HALAMAN_UNDUH_TERMUX = "https://github.com/termux/termux-app/releases"

internal fun bukaUnduhan(konteks: Context) {
    runCatching { konteks.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HALAMAN_UNDUH_TERMUX)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun bukaSetelanAplikasi(konteks: Context) {
    runCatching {
        konteks.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", konteks.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * Minta izin RUN_COMMAND lalu jalankan [lanjut], diizinkan atau tidak (server mungkin sudah menyala).
 * Bila sistem menolak tanpa bertanya, setelan aplikasi dibuka hanya saat [bukaSetelanBilaDitolak].
 */
@Composable
internal fun mintaIzinTermux(bukaSetelanBilaDitolak: Boolean = false, lanjut: (Boolean) -> Unit): () -> Unit {
    val konteks = LocalContext.current
    val peminta = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { boleh ->
        lanjut(boleh)
        if (!boleh && bukaSetelanBilaDitolak) bukaSetelanAplikasi(konteks)
    }
    return { if (bolehMenjalankan(konteks)) lanjut(true) else peminta.launch(IZIN_PERINTAH) }
}
