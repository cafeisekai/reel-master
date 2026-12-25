package io.github.cafeisekai.reelmaster.kerangka

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kerneldroid.karchiver.data.AppSettings
import com.kerneldroid.karchiver.data.SettingsRepository
import com.kerneldroid.karchiver.presentation.browser.BrowserViewModel
import com.kerneldroid.karchiver.presentation.settings.SettingsAboutScreen
import com.kerneldroid.karchiver.presentation.settings.SettingsAppearanceScreen
import com.kerneldroid.karchiver.presentation.settings.SettingsArchivesScreen
import com.kerneldroid.karchiver.presentation.settings.SettingsElevationScreen
import com.kerneldroid.karchiver.presentation.settings.SettingsFilesScreen
import com.kerneldroid.karchiver.presentation.settings.SettingsSearchScreen
import com.kerneldroid.karchiver.presentation.settings.SettingsStorageScreen
import io.github.cafeisekai.reelmaster.pengaturan.HalamanKArchiver
import kotlinx.coroutines.launch

/** Halaman pengaturan bawaan KArchiver, dibuka dari tab Pengaturan. */
@Composable
fun PengaturanKArchiver(halaman: HalamanKArchiver, vm: BrowserViewModel, saatKembali: () -> Unit) {
    val konteks = LocalContext.current
    val repo = remember { SettingsRepository(konteks.applicationContext) }
    val lingkup = rememberCoroutineScope()
    val s by repo.settings.collectAsStateWithLifecycle(AppSettings())
    when (halaman) {
        HalamanKArchiver.TAMPILAN -> SettingsAppearanceScreen(settings = s, repo = repo, onBack = saatKembali, barLifted = s.barLifted)
        HalamanKArchiver.FILE -> SettingsFilesScreen(settings = s, repo = repo, onBack = saatKembali, barLifted = s.barLifted)
        HalamanKArchiver.ARSIP -> SettingsArchivesScreen(settings = s, repo = repo, onBack = saatKembali, barLifted = s.barLifted)
        HalamanKArchiver.PENCARIAN -> SettingsSearchScreen(settings = s, repo = repo, onBack = saatKembali, barLifted = s.barLifted)
        HalamanKArchiver.AKSES_TINGGI -> SettingsElevationScreen(settings = s, repo = repo, onBack = saatKembali, barLifted = s.barLifted)
        HalamanKArchiver.TENTANG -> SettingsAboutScreen(onBack = saatKembali, barLifted = s.barLifted, onClearBrowserSession = vm::clearSessionState)
        HalamanKArchiver.PENYIMPANAN -> {
            val cadangan by vm.safAutoFallback.collectAsStateWithLifecycle()
            val izin by vm.safGrants.collectAsStateWithLifecycle()
            val simpanan by vm.volumes.collectAsStateWithLifecycle()
            val paksa by vm.forcedSaf.collectAsStateWithLifecycle()
            SettingsStorageScreen(
                safAutoFallback = cadangan,
                onSetSafAutoFallback = { v -> lingkup.launch { repo.setSafAutoFallback(v); vm.syncSafPrefs(v) } },
                safGrants = izin, storageVolumes = simpanan, forcedSaf = paksa,
                onForgetGrant = vm::forgetGrant, onSetForceSaf = vm::setForceSaf,
                onGrantPicked = { uri, id -> lingkup.launch { vm.onTreeGranted(uri, id) } },
                onBack = saatKembali, barLifted = s.barLifted,
            )
        }
    }
}
