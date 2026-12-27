package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.AppContainer
import com.example.data.model.ModuleCatalog
import com.example.ui.about.AboutScreen
import com.example.ui.components.ModuleDetailsSheet
import com.example.ui.components.PermissionRationaleDialog
import com.example.ui.components.RestoreAllConfirmDialog
import com.example.ui.edgeglow.EdgeGlowScreen
import com.example.ui.edgeglow.EdgeGlowViewModel
import com.example.ui.edgetouch.EdgeTouchGuardScreen
import com.example.ui.edgetouch.EdgeTouchGuardViewModel
import com.example.ui.gestures.EdgeGesturesScreen
import com.example.ui.gestures.EdgeGesturesViewModel
import com.example.ui.help.HelpScreen
import com.example.ui.main.DashboardScreen
import com.example.ui.main.MainViewModel
import com.example.ui.navigation.AppDestination
import com.example.ui.notifications.NotificationHistoryScreen
import com.example.ui.notifications.NotificationHistoryViewModel
import com.example.ui.permissions.PermissionCenterScreen
import com.example.ui.phonelog.PhoneLogScreen
import com.example.ui.phonelog.PhoneLogViewModel
import com.example.ui.backup.BackupRestoreScreen
import com.example.ui.mediacleaner.MediaCleanerScreen
import com.example.ui.qrshare.QrShareScreen
import com.example.ui.quicktiles.QuickTilesScreen
import com.example.ui.screenshot.ScreenshotToolScreen
import com.example.ui.screenshot.ScreenshotViewModel
import com.example.ui.sidepanel.SidePanelScreen
import com.example.ui.sidepanel.SidePanelViewModel
import com.example.ui.soundmodes.SoundModesScreen
import com.example.ui.soundmodes.SoundModesViewModel
import com.example.ui.theme.MyGoodLockTheme
import com.example.ui.volume.VolumePanelScreen
import com.example.ui.volume.VolumePanelViewModel

private const val ROUTE_EDGE_GESTURES = "edge_gestures"
private const val ROUTE_SCREENSHOT_TOOL = "screenshot_tool"
private const val ROUTE_SIDE_PANEL = "side_panel"
private const val ROUTE_NOTIFICATION_HISTORY = "notification_history"
private const val ROUTE_EDGE_GLOW = "edge_glow"
private const val ROUTE_PHONE_LOG = "phone_log"
private const val ROUTE_VOLUME_PANEL = "volume_panel"
private const val ROUTE_SOUND_MODES = "sound_modes"
private const val ROUTE_EDGE_TOUCH_GUARD = "edge_touch_guard"
private const val ROUTE_QUICK_TILES = "quick_tiles"
private const val ROUTE_QR_SHARE = "qr_share"
private const val ROUTE_MEDIA_CLEANER = "media_cleaner"
private const val ROUTE_BACKUP_RESTORE = "backup_restore"

class MainActivity : ComponentActivity() {

    private val pendingScreenshotAction = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as MyGoodLockApp).container
        consumeScreenshotIntent(intent)

        setContent {
            val mainViewModel: MainViewModel = viewModel(
                factory = MainViewModel.Factory(appContainer),
            )
            val state by mainViewModel.uiState.collectAsStateWithLifecycle()
            val pendingShot by pendingScreenshotAction.collectAsStateWithLifecycle()

            MyGoodLockTheme(followWallpaperAccent = state.followWallpaperAccent) {
                MyGoodLockRoot(
                    appContainer = appContainer,
                    viewModel = mainViewModel,
                    pendingScreenshotAction = pendingShot,
                    onConsumeScreenshotAction = { pendingScreenshotAction.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeScreenshotIntent(intent)
    }

    private fun consumeScreenshotIntent(intent: android.content.Intent?) {
        val cropUri = intent?.getStringExtra(EXTRA_OPEN_SCREENSHOT_CROP_URI)
        val deleteUri = intent?.getStringExtra(EXTRA_OPEN_SCREENSHOT_DELETE_URI)
        when {
            !cropUri.isNullOrBlank() -> {
                pendingScreenshotAction.value = EXTRA_OPEN_SCREENSHOT_CROP_URI to cropUri
                intent.removeExtra(EXTRA_OPEN_SCREENSHOT_CROP_URI)
            }
            !deleteUri.isNullOrBlank() -> {
                pendingScreenshotAction.value = EXTRA_OPEN_SCREENSHOT_DELETE_URI to deleteUri
                intent.removeExtra(EXTRA_OPEN_SCREENSHOT_DELETE_URI)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_SCREENSHOT_CROP_URI = "extra_open_screenshot_crop_uri"
        const val EXTRA_OPEN_SCREENSHOT_DELETE_URI = "extra_open_screenshot_delete_uri"
    }
}

@Composable
private fun MyGoodLockRoot(
    appContainer: AppContainer,
    viewModel: MainViewModel,
    pendingScreenshotAction: Pair<String, String>? = null,
    onConsumeScreenshotAction: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.MODULES.route
    val isTopLevelRoute = AppDestination.entries.any { it.route == currentRoute }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onRuntimeNotificationPermissionResult(granted)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemState()
                appContainer.syncAfterResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(pendingScreenshotAction) {
        if (pendingScreenshotAction != null && currentRoute != ROUTE_SCREENSHOT_TOOL) {
            navController.navigate(ROUTE_SCREENSHOT_TOOL) {
                launchSingleTop = true
            }
        }
    }

    val navigateTo: (AppDestination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 840.dp && isTopLevelRoute

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail && isTopLevelRoute) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag(dest.testTag),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppDestination.MODULES.route,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(AppDestination.MODULES.route) {
                        DashboardScreen(
                            state = state,
                            onSearchQueryChange = viewModel::onSearchQueryChange,
                            onSelectCategory = viewModel::onSelectCategory,
                            onTogglePauseAll = viewModel::onTogglePauseAll,
                            onModuleToggle = viewModel::onModuleToggle,
                            onModuleCardTap = { item ->
                                when (item.definition.id) {
                                    ModuleCatalog.ID_EDGE_GESTURES -> navController.navigate(ROUTE_EDGE_GESTURES)
                                    ModuleCatalog.ID_SCREENSHOT_TOOL -> navController.navigate(ROUTE_SCREENSHOT_TOOL)
                                    ModuleCatalog.ID_SIDE_PANEL -> navController.navigate(ROUTE_SIDE_PANEL)
                                    ModuleCatalog.ID_NOTIFICATION_HISTORY -> navController.navigate(ROUTE_NOTIFICATION_HISTORY)
                                    ModuleCatalog.ID_EDGE_GLOW -> navController.navigate(ROUTE_EDGE_GLOW)
                                    ModuleCatalog.ID_PHONE_LOG -> navController.navigate(ROUTE_PHONE_LOG)
                                    ModuleCatalog.ID_VOLUME_PANEL -> navController.navigate(ROUTE_VOLUME_PANEL)
                                    ModuleCatalog.ID_SOUND_MODES -> navController.navigate(ROUTE_SOUND_MODES)
                                    ModuleCatalog.ID_EDGE_TOUCH_GUARD -> navController.navigate(ROUTE_EDGE_TOUCH_GUARD)
                                    ModuleCatalog.ID_QUICK_TILES -> navController.navigate(ROUTE_QUICK_TILES)
                                    ModuleCatalog.ID_QR_SHARE -> navController.navigate(ROUTE_QR_SHARE)
                                    ModuleCatalog.ID_MEDIA_CLEANER -> navController.navigate(ROUTE_MEDIA_CLEANER)
                                    ModuleCatalog.ID_BACKUP_RESTORE -> navController.navigate(ROUTE_BACKUP_RESTORE)
                                    else -> viewModel.onModuleCardTap(item)
                                }
                            },
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onOpenHelp = { navigateTo(AppDestination.HELP) },
                            onOpenRestoreAll = viewModel::openRestoreAllDialog,
                        )
                    }
                    composable(AppDestination.PERMISSIONS.route) {
                        PermissionCenterScreen(
                            state = state,
                            onRefresh = viewModel::refreshSystemState,
                            onPermissionAction = viewModel::onPermissionActionClick,
                            onOpenHelp = { navigateTo(AppDestination.HELP) },
                        )
                    }
                    composable(AppDestination.HELP.route) {
                        HelpScreen(
                            onOpenAppDetails = viewModel::openAppDetails,
                            onOpenSecuritySettings = viewModel::openSecuritySettings,
                        )
                    }
                    composable(AppDestination.ABOUT.route) {
                        AboutScreen(
                            state = state,
                            onToggleFollowWallpaperAccent = viewModel::setFollowWallpaperAccent,
                            onOpenRestoreAll = viewModel::openRestoreAllDialog,
                            onClearFaultLogs = viewModel::clearFaultLogs,
                        )
                    }
                    composable(ROUTE_EDGE_GESTURES) {
                        val vm: EdgeGesturesViewModel = viewModel(
                            factory = EdgeGesturesViewModel.Factory(appContainer),
                        )
                        val gestureState by vm.uiState.collectAsStateWithLifecycle()
                        EdgeGesturesScreen(
                            state = gestureState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onUpdateConfig = vm::updateConfig,
                            onAutoOffset = vm::autoOffsetFromSidePanel,
                            onSaveBinding = vm::saveBinding,
                            onMirrorLeftToRight = vm::mirrorLeftToRight,
                            onRequestLoadApps = vm::loadAppsIfNeeded,
                            onToggleHiddenApp = vm::toggleHiddenApp,
                            onRemoveHiddenApp = vm::removeHiddenApp,
                        )
                    }
                    composable(ROUTE_SCREENSHOT_TOOL) {
                        val vm: ScreenshotViewModel = viewModel(
                            factory = ScreenshotViewModel.Factory(appContainer),
                        )
                        val screenshotState by vm.uiState.collectAsStateWithLifecycle()
                        ScreenshotToolScreen(
                            state = screenshotState,
                            viewModel = vm,
                            pendingAction = pendingScreenshotAction,
                            onConsumePendingAction = onConsumeScreenshotAction,
                            onBack = { navController.popBackStack() },
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                        )
                    }
                    composable(ROUTE_SIDE_PANEL) {
                        val vm: SidePanelViewModel = viewModel(
                            factory = SidePanelViewModel.Factory(appContainer),
                        )
                        val sidePanelState by vm.uiState.collectAsStateWithLifecycle()
                        SidePanelScreen(
                            state = sidePanelState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onTestOpenPanel = vm::testOpenPanelNow,
                            onAutoOffset = vm::autoOffsetSidePanel,
                            onUpdateConfig = vm::updateConfig,
                            onRequestLoadApps = vm::loadAppsIfNeeded,
                            onAddApp = vm::addApp,
                            onAddTool = vm::addTool,
                            onRemoveItem = vm::removeItem,
                            onMoveItem = vm::moveItem,
                            onCommitOrder = vm::commitOrder,
                        )
                    }
                    composable(ROUTE_NOTIFICATION_HISTORY) {
                        val vm: NotificationHistoryViewModel = viewModel(
                            factory = NotificationHistoryViewModel.Factory(appContainer),
                        )
                        val historyState by vm.uiState.collectAsStateWithLifecycle()
                        NotificationHistoryScreen(
                            state = historyState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onSetRetentionDays = vm::setRetentionDays,
                            onSetBiometricLock = vm::setBiometricLockEnabled,
                            onSearchQueryChange = vm::onSearchQueryChange,
                            onSelectAppFilter = vm::onSelectAppFilter,
                            onDeleteEntry = vm::deleteEntry,
                            onClearAll = vm::clearAll,
                            onRequestLoadApps = vm::loadAppsIfNeeded,
                            onToggleExcludedApp = vm::toggleExcludedApp,
                            onRemoveExcludedApp = vm::removeExcludedApp,
                            onAcceptBankingExclusions = vm::acceptBankingExclusions,
                            onSkipBankingPrompt = vm::skipBankingPrompt,
                        )
                    }
                    composable(ROUTE_EDGE_GLOW) {
                        val vm: EdgeGlowViewModel = viewModel(
                            factory = EdgeGlowViewModel.Factory(appContainer),
                        )
                        val glowState by vm.uiState.collectAsStateWithLifecycle()
                        LaunchedEffect(vm) {
                            vm.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
                        }
                        EdgeGlowScreen(
                            state = glowState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onUpdateConfig = vm::updateConfig,
                            onTestGlow = vm::testGlow,
                            onRequestLoadApps = vm::loadAppsIfNeeded,
                            onToggleSelectedApp = vm::toggleSelectedApp,
                            onRemoveSelectedApp = vm::removeSelectedApp,
                        )
                    }
                    composable(ROUTE_PHONE_LOG) {
                        val vm: PhoneLogViewModel = viewModel(
                            factory = PhoneLogViewModel.Factory(appContainer),
                        )
                        val logState by vm.uiState.collectAsStateWithLifecycle()
                        PhoneLogScreen(
                            state = logState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onSelectFilter = vm::selectFilter,
                            onClearLog = vm::clearLog,
                        )
                    }
                    composable(ROUTE_VOLUME_PANEL) {
                        val vm: VolumePanelViewModel = viewModel(
                            factory = VolumePanelViewModel.Factory(appContainer),
                        )
                        val volState by vm.uiState.collectAsStateWithLifecycle()
                        LaunchedEffect(vm) {
                            vm.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
                        }
                        VolumePanelScreen(
                            state = volState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onUpdateConfig = vm::updateConfig,
                            onSetStreamVolume = vm::setStreamVolume,
                            onSetRingerMode = vm::setRingerMode,
                            onPreviewPanel = vm::previewPanel,
                        )
                    }
                    composable(ROUTE_SOUND_MODES) {
                        val vm: SoundModesViewModel = viewModel(
                            factory = SoundModesViewModel.Factory(appContainer),
                        )
                        val modesState by vm.uiState.collectAsStateWithLifecycle()
                        LaunchedEffect(vm) {
                            vm.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
                        }
                        SoundModesScreen(
                            state = modesState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onApplyProfile = vm::applyProfile,
                            onRevertPrevious = vm::revertPrevious,
                            onSaveProfile = vm::saveProfile,
                            onDeleteCustomProfile = vm::deleteCustomProfile,
                            onResetBuiltIns = vm::resetBuiltIns,
                        )
                    }
                    composable(ROUTE_EDGE_TOUCH_GUARD) {
                        val vm: EdgeTouchGuardViewModel = viewModel(
                            factory = EdgeTouchGuardViewModel.Factory(appContainer),
                        )
                        val guardState by vm.uiState.collectAsStateWithLifecycle()
                        EdgeTouchGuardScreen(
                            state = guardState,
                            onBack = { navController.popBackStack() },
                            onToggleEnabled = vm::setEnabled,
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onUpdateConfig = vm::updateConfig,
                            onRequestLoadApps = vm::loadAppsIfNeeded,
                            onToggleExcludedApp = vm::toggleExcludedApp,
                            onRemoveExcludedApp = vm::removeExcludedApp,
                        )
                    }
                    composable(ROUTE_QUICK_TILES) {
                        QuickTilesScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
                            onFeedback = { msg ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )
                    }
                    composable(ROUTE_QR_SHARE) {
                        QrShareScreen(
                            server = appContainer.localQrShareServer,
                            onBack = { navController.popBackStack() },
                            onFeedback = { msg ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )
                    }
                    composable(ROUTE_MEDIA_CLEANER) {
                        MediaCleanerScreen(
                            engine = appContainer.mediaCleanerEngine,
                            onBack = { navController.popBackStack() },
                            onFeedback = { msg ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )
                    }
                    composable(ROUTE_BACKUP_RESTORE) {
                        BackupRestoreScreen(
                            manager = appContainer.backupRestoreManager,
                            onBack = { navController.popBackStack() },
                            onFeedback = { msg ->
                                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )
                    }
                }
            }
        }
    }

    state.pendingPermissionPrompt?.let { prompt ->
        PermissionRationaleDialog(
            prompt = prompt,
            onDismiss = viewModel::dismissPermissionPrompt,
            onConfirm = {
                viewModel.onPermissionPromptConfirmed(
                    prompt = prompt,
                    launchRuntimeNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
            },
        )
    }

    state.selectedPlannedModule?.let { item ->
        ModuleDetailsSheet(
            item = item,
            onDismiss = viewModel::dismissPlannedModuleSheet,
            onOpenPermissions = { navigateTo(AppDestination.PERMISSIONS) },
        )
    }

    if (state.showRestoreAllDialog) {
        RestoreAllConfirmDialog(
            savedSettingsCount = state.savedSystemSettingsCount,
            onDismiss = viewModel::dismissRestoreAllDialog,
            onConfirm = viewModel::confirmRestoreAll,
        )
    }
}
