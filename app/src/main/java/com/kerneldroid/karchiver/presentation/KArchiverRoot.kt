@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.kerneldroid.karchiver.presentation



import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import android.net.Uri
import io.github.cafeisekai.reelmaster.Reel
import com.kerneldroid.karchiver.presentation.browser.LocalKirimRemoter
import com.kerneldroid.karchiver.R
import com.kerneldroid.karchiver.ui.theme.KArchiverMotion
import com.kerneldroid.karchiver.data.AppSettings
import com.kerneldroid.karchiver.data.SettingsRepository
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import com.kerneldroid.karchiver.data.IncomingUriResolver
import com.kerneldroid.karchiver.data.elevation.ElevatedPolicy
import com.kerneldroid.karchiver.data.elevation.NightzukuEngine
import com.kerneldroid.karchiver.data.elevation.RootEngine
import com.kerneldroid.karchiver.data.elevation.ShizukuEngine
import com.kerneldroid.karchiver.data.history.HistoryEntry
import com.kerneldroid.karchiver.data.storage.AppVolume
import com.kerneldroid.karchiver.presentation.browser.BrowserScreen
import com.kerneldroid.karchiver.presentation.browser.LocalApkSvgPreviews
import com.kerneldroid.karchiver.presentation.browser.LocalQuickIconSelect
import com.kerneldroid.karchiver.presentation.browser.LocalThematicIcons
import com.kerneldroid.karchiver.presentation.browser.BrowserViewModel
import com.kerneldroid.karchiver.presentation.browser.SearchSettings
import com.kerneldroid.karchiver.presentation.browser.ViewMode
import com.kerneldroid.karchiver.presentation.history.HistoryScreen
import com.kerneldroid.karchiver.presentation.home.HomeScreen
import com.kerneldroid.karchiver.presentation.processes.ProcessesScreen
import com.kerneldroid.karchiver.presentation.recents.RecentsScreen
import com.kerneldroid.karchiver.presentation.trash.TrashScreen
import android.widget.Toast
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RootRoute {
    const val BROWSER = "browser"
    const val HOME = "home"
    const val HISTORY = "history"
    const val RECENTS = "recents"
    const val TRASH = "trash"
    const val PROCESSES = "processes"
}

/**
 * Tempat yang diminta pemilih lokasi: layar KArchiver, dan bila perlu penyimpanan atau folder tertentu.
 * [lanjut]: datang dari lokasi lain, jadi folder terakhir di penyimpanan itu dipertahankan.
 */
data class MintaBerkas(val rute: String, val volume: AppVolume? = null, val jalur: File? = null, val lanjut: Boolean = false)

@Composable
fun KArchiverRoot(
    vm: BrowserViewModel,
    minta: MintaBerkas?,
    saatRuteDibuka: () -> Unit,
    saatPilihLokasi: () -> Unit,
    saatSelesai: () -> Unit,
    incomingFile: File? = null,
    onIncomingHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val settingsRepo = remember { SettingsRepository(context.applicationContext) }
    val settings by produceState<AppSettings?>(initialValue = null, settingsRepo) {
        settingsRepo.settings
            .map { it.copy(lastPath = null, searchHistory = emptyList()) }
            .distinctUntilChanged()
            .collect { value = it }
    }
    val browserState by vm.state.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val recents by settingsRepo.recentFolders.collectAsStateWithLifecycle(initialValue = emptyList())
    var ready by remember { mutableStateOf(false) }
    var historyPrimed by remember { mutableStateOf(false) }
    val lingkup = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val backStack by navController.currentBackStackEntryAsState()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val activeTaskCount by vm.activeTaskCount.collectAsStateWithLifecycle()
    val progressTaskId by vm.progressTaskId.collectAsStateWithLifecycle()
    val storageVolumes by vm.volumes.collectAsStateWithLifecycle()
    val safGrants by vm.safGrants.collectAsStateWithLifecycle()
    val forcedSaf by vm.forcedSaf.collectAsStateWithLifecycle()
    val safAutoFallback by vm.safAutoFallback.collectAsStateWithLifecycle()
    var externalSheetFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(minta, ready) {
        val tujuan = minta ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val rute = tujuan.rute
        tujuan.volume?.takeUnless { tujuan.lanjut && vm.state.value.currentDir.startsWith(it.root) }?.let(vm::switchVolume)
        tujuan.jalur?.let { jalur ->
            val dir = withContext(Dispatchers.IO) {
                (if (jalur.isDirectory) jalur else jalur.parentFile)?.takeIf { it.isDirectory }
            } ?: jalur.takeIf { settings?.elevationMode.let { m -> m != null && m != "off" } && vm.canNavigateTo(it) }
            if (dir != null) vm.navigateTo(dir)
            else Toast.makeText(context, R.string.browser_access_reason_not_found, Toast.LENGTH_SHORT).show()
        }
        if (backStack?.destination?.route != rute) {
            navController.navigate(rute) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        saatRuteDibuka()
    }

    LaunchedEffect(incomingFile, ready) {
        val file = incomingFile ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val parent = withContext(Dispatchers.IO) {
            val inAppData = IncomingUriResolver.isInsideAppDataDir(file, context.dataDir)
            if (inAppData) null else file.parentFile?.takeIf { it.isDirectory }
        }
        if (parent != null) {
            vm.navigateTo(parent)
        }
        navController.navigate(RootRoute.BROWSER) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        externalSheetFile = file
        onIncomingHandled()
    }

    suspend fun openHistoryEntry(entry: HistoryEntry): Boolean {
        val file = File(entry.path)
        val dir = withContext(Dispatchers.IO) {
            val candidate = when {
                entry.isDirectory && file.isDirectory -> file
                file.exists() -> file.parentFile
                else -> null
            }
            candidate?.takeIf { it.isDirectory }
        }
        if (dir != null) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            vm.navigateTo(dir)
            navController.navigate(RootRoute.BROWSER) {
                popUpTo(navController.graph.startDestinationId)
                launchSingleTop = true
            }
            return true
        }
        val elevatedActive = settings?.elevationMode?.let { it != "off" } == true
        if (elevatedActive && file.isAbsolute) {
            val targetDir = if (entry.isDirectory) file else file.parentFile
            if (targetDir != null && vm.canNavigateTo(targetDir)) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                vm.navigateTo(targetDir)
                navController.navigate(RootRoute.BROWSER) {
                    popUpTo(navController.graph.startDestinationId)
                    launchSingleTop = true
                }
                return true
            }
        }
        return false
    }

    LaunchedEffect(settings) {
        val s = settings ?: return@LaunchedEffect
        val savedLastPath = if (!ready && s.openLastFolder) {
            runCatching { settingsRepo.settings.first().lastPath }.getOrNull()
        } else {
            null
        }
        vm.initialize(
            initialPath = savedLastPath,
            hideHidden = s.hideHidden,
            sortBy = s.defaultSort,
            ascending = s.defaultAscending,
            viewMode = if (s.defaultView == "grid") ViewMode.GRID else ViewMode.LIST,
            foldersFirst = s.foldersFirst,
            elevationMode = s.elevationMode,
            appContext = context.applicationContext,
            safAutoFallback = s.safAutoFallback,
            systemBrowsing = s.elevatedSystemPaths,
            typeFilter = s.defaultTypeFilter
        )
        ElevatedPolicy.update(s.elevatedScopes)
        vm.syncSafPrefs(s.safAutoFallback)
        vm.setHideHidden(s.hideHidden)
        vm.setElevationMode(s.elevationMode)
        vm.setSystemBrowsing(s.elevatedSystemPaths)
        vm.setAutoRefresh(s.autoRefresh)
        vm.setHistoryEnabled(s.historyEnabled)
        vm.setTrashEnabled(s.trashEnabled)
        vm.setSearchSettings(
            SearchSettings(
                searchInContent = s.searchInContent,
                searchInArchives = s.searchInArchives,
                caseSensitive = s.searchCaseSensitive,
                maxScanMb = s.searchMaxScanMb
            )
        )
        ready = true
    }

    LaunchedEffect(settings?.elevationMode) {
        val mode = settings?.elevationMode ?: return@LaunchedEffect
        if (mode != "root") runCatching { RootEngine.closeShell() }
        if (mode != "shizuku") runCatching { ShizukuEngine.disconnect() }
        if (mode != "nightzuku") runCatching { NightzukuEngine.disconnect() }
    }

    LaunchedEffect(
        settings?.defaultSort,
        settings?.defaultAscending,
        settings?.defaultView,
        settings?.foldersFirst,
        ready
    ) {
        val s = settings ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        vm.applyExplorerPrefs(
            s.defaultSort,
            s.defaultAscending,
            if (s.defaultView == "grid") ViewMode.GRID else ViewMode.LIST,
            s.foldersFirst
        )
    }

    LaunchedEffect(settings?.defaultTypeFilter, ready) {
        val s = settings ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        vm.setTypeFilter(s.defaultTypeFilter)
    }

    var lastElevatedScopes by remember { mutableStateOf<Pair<Boolean, Boolean>?>(null) }
    LaunchedEffect(settings?.elevatedAndroidData, settings?.elevatedSystemPaths, ready) {
        val s = settings ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val current = s.elevatedAndroidData to s.elevatedSystemPaths
        val previous = lastElevatedScopes
        lastElevatedScopes = current
        if (previous != null && previous != current) {
            ElevatedPolicy.update(s.elevatedScopes)
            vm.setSystemBrowsing(s.elevatedSystemPaths)
            vm.refresh()
        }
    }

    LaunchedEffect(Unit) {
        vm.setTempDir(context.cacheDir)
        vm.bindFavorites(settingsRepo)
    }

    LaunchedEffect(browserState.currentDir.absolutePath, ready) {
        if (ready) {
            val path = browserState.currentDir.absolutePath
            settingsRepo.setLastPath(path)
            if (historyPrimed) settingsRepo.pushRecentFolder(path)
            historyPrimed = true
        }
    }

        val currentBarLifted = settings?.barLifted ?: true
        val activeRoute = backStack?.destination?.route
    CompositionLocalProvider(
        LocalKirimRemoter provides { files -> Reel.kemudi.kirimFile(files.map(Uri::fromFile)) },
        LocalQuoteCopyPath provides (settings?.copyPathQuotes == true),
        LocalThematicIcons provides (settings?.thematicIcons != false),
        LocalApkSvgPreviews provides (settings?.apkSvgPreviews != false),
        LocalQuickIconSelect provides (settings?.quickIconSelect == true)
    ) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
    NavHost(
        navController = navController,
        startDestination = RootRoute.BROWSER,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        enterTransition = {
            slideInHorizontally(
                initialOffsetX = { (it * KArchiverMotion.WIDTH_FRACTION).toInt() },
                animationSpec = KArchiverMotion.spatialSpring
            ) + fadeIn(animationSpec = KArchiverMotion.fadeSpring)
        },
        exitTransition = {
            slideOutHorizontally(
                targetOffsetX = { -(it * KArchiverMotion.WIDTH_FRACTION).toInt() },
                animationSpec = KArchiverMotion.spatialSpring
            ) + fadeOut(animationSpec = KArchiverMotion.fadeSpring)
        },
        popEnterTransition = {
            slideInHorizontally(
                initialOffsetX = { -(it * KArchiverMotion.WIDTH_FRACTION).toInt() },
                animationSpec = KArchiverMotion.spatialSpring
            ) + fadeIn(animationSpec = KArchiverMotion.fadeSpring)
        },
        popExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { (it * KArchiverMotion.WIDTH_FRACTION).toInt() },
                animationSpec = KArchiverMotion.spatialSpring
            ) + fadeOut(animationSpec = KArchiverMotion.fadeSpring)
        },
        predictivePopEnterTransition = {
            slideInHorizontally(
                initialOffsetX = { -(it * KArchiverMotion.WIDTH_FRACTION).toInt() },
                animationSpec = KArchiverMotion.spatialSpring
            ) + fadeIn(animationSpec = KArchiverMotion.fadeSpring)
        },
        predictivePopExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { (it * KArchiverMotion.WIDTH_FRACTION).toInt() },
                animationSpec = KArchiverMotion.spatialSpring
            ) + fadeOut(animationSpec = KArchiverMotion.fadeSpring)
        }
    ) {
        composable(RootRoute.BROWSER) {
            BrowserScreen(
                vm = vm,
                confirmDelete = settings?.confirmDelete != false,
                autoRefresh = settings?.autoRefresh == true,
                equalShapes = settings?.equalShapes == true,
                externalFile = externalSheetFile,
                onExternalHandled = { externalSheetFile = null },
                barLifted = currentBarLifted,

                showMenuButton = false,
                onOpenDrawer = saatPilihLokasi
            )
        }
        composable(RootRoute.HOME) {
            HomeScreen(
                onOpenPath = { path ->
                    vm.navigateTo(File(path))
                    navController.navigate(RootRoute.BROWSER) {
                        popUpTo(navController.graph.startDestinationId)
                        launchSingleTop = true
                    }
                },
                onOpenDrawer = saatPilihLokasi,
                onBack = { if (!navController.popBackStack()) saatSelesai() },
                recentFolders = recents,
                appVolumes = storageVolumes,
                historyEnabled = settings?.historyEnabled != false,
                onOpenHistory = { navController.navigate(RootRoute.HISTORY) },
                barLifted = currentBarLifted,

                showMenuButton = false
            )
        }
        composable(RootRoute.HISTORY) {
            HistoryScreen(
                onBack = { if (!navController.popBackStack()) saatSelesai() },
                onOpenEntry = ::openHistoryEntry,
                barLifted = currentBarLifted,

            )
        }
        composable(RootRoute.TRASH) {
            TrashScreen(
                onBack = { if (!navController.popBackStack()) saatSelesai() },
                elevationMode = settings?.elevationMode ?: "off",
                barLifted = currentBarLifted,

            )
        }
        composable(RootRoute.RECENTS) {
            RecentsScreen(
                vm = vm,
                onBack = { if (!navController.popBackStack()) saatSelesai() },
                onOpenBrowser = {
                    navController.navigate(RootRoute.BROWSER) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                barLifted = currentBarLifted,

            )
        }
        composable(RootRoute.PROCESSES) {
            ProcessesScreen(
                onBack = { if (!navController.popBackStack()) saatSelesai() },
                barLifted = currentBarLifted,

            )
        }
    }
    if (activeTaskCount > 0 && progressTaskId == null && activeRoute != RootRoute.BROWSER) {
        val op = tasks.firstOrNull { it.isActive }
        if (op != null) {
            val fraction = op.fraction
            Surface(
                onClick = {
                    navController.navigate(RootRoute.BROWSER) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                    vm.showProgressDialog()
                },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (fraction != null) {
                        CircularProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = stringResource(R.string.library_progress_status, op.title, (fraction * 100).toInt()),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp)
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = op.title,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp)
                        )
                    }
                }
            }
        }
    }
    }
    }
    }
}
