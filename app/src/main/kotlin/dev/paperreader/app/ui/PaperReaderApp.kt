package dev.paperreader.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.app.backup.FileMetadataRestoreSessionStore
import dev.paperreader.app.download.DownloadWorkScheduler
import dev.paperreader.app.extensions.CommunityThemeCatalog
import dev.paperreader.app.extensions.CommunityThemeExtensionManager
import dev.paperreader.app.extensions.refreshExtensionCatalogs
import dev.paperreader.app.importer.IncomingPdfRequest
import dev.paperreader.app.importer.IncomingPaperReferenceRequest
import dev.paperreader.app.settings.PaperReaderPreferences
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.model.PaperDateFormat
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.app.updates.SavedSearchNotificationPublisher
import dev.paperreader.app.updates.SavedSearchRefreshScheduler
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.backup.MAX_METADATA_BACKUP_ARCHIVE_BYTES
import kotlinx.coroutines.launch

@Composable
fun PaperReaderApp(
    preferences: PaperReaderPreferences,
    themeExtensionManager: CommunityThemeExtensionManager,
    logic: PaperReaderLogic?,
    downloadWorkScheduler: DownloadWorkScheduler,
    savedSearchRefreshScheduler: SavedSearchRefreshScheduler,
    incomingPdfRequest: IncomingPdfRequest?,
    onIncomingPdfConsumed: (Long) -> Unit,
    incomingPaperReferenceRequest: IncomingPaperReferenceRequest?,
    onIncomingPaperReferenceConsumed: (Long) -> Unit,
    openUpdatesRequestId: Long?,
    onOpenUpdatesConsumed: (Long) -> Unit,
    openExtensionsRequestId: Long?,
    onOpenExtensionsConsumed: (Long) -> Unit,
    openSearchRequestId: Long?,
    onOpenSearchConsumed: (Long) -> Unit,
    continueReadingRequestId: Long?,
    onContinueReadingConsumed: (Long) -> Unit,
) {
    val themeKey by preferences.themeKey.collectAsStateWithLifecycle(PaperThemePreset.WARM_PAPER.storageKey)
    val themeMode by preferences.themeMode.collectAsStateWithLifecycle(PaperThemeMode.SYSTEM)
    val themeCatalog by themeExtensionManager.catalog.collectAsStateWithLifecycle()
    val preset = PaperThemePreset.fromStorageKey(themeKey)
    val communityTheme = themeCatalog.themes.firstOrNull { it.storageKey == themeKey }
    PaperReaderTheme(preset, communityTheme = communityTheme, themeMode = themeMode) {
        if (logic == null) {
            PaperStatePanel(
                title = stringResource(R.string.app_initializing_title),
                loading = true,
                modifier = Modifier
                    .fillMaxSize()
                    .background(PaperTheme.tokens.canvas)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            )
        } else {
            PaperReaderContent(
                preferences = preferences,
                themeExtensionManager = themeExtensionManager,
                logic = logic,
                preset = preset,
                themeKey = themeKey,
                themeMode = themeMode,
                themeCatalog = themeCatalog,
                downloadWorkScheduler = downloadWorkScheduler,
                savedSearchRefreshScheduler = savedSearchRefreshScheduler,
                incomingRequests = IncomingNavigationRequests(
                    incomingPdfRequest = incomingPdfRequest,
                    onIncomingPdfConsumed = onIncomingPdfConsumed,
                    incomingPaperReferenceRequest = incomingPaperReferenceRequest,
                    onIncomingPaperReferenceConsumed = onIncomingPaperReferenceConsumed,
                    openUpdatesRequestId = openUpdatesRequestId,
                    onOpenUpdatesConsumed = onOpenUpdatesConsumed,
                    openExtensionsRequestId = openExtensionsRequestId,
                    onOpenExtensionsConsumed = onOpenExtensionsConsumed,
                    openSearchRequestId = openSearchRequestId,
                    onOpenSearchConsumed = onOpenSearchConsumed,
                    continueReadingRequestId = continueReadingRequestId,
                    onContinueReadingConsumed = onContinueReadingConsumed,
                ),
            )
        }
    }
}

@Composable
private fun PaperReaderContent(
    preferences: PaperReaderPreferences,
    themeExtensionManager: CommunityThemeExtensionManager,
    logic: PaperReaderLogic,
    preset: PaperThemePreset,
    themeKey: String,
    themeMode: PaperThemeMode,
    themeCatalog: CommunityThemeCatalog,
    downloadWorkScheduler: DownloadWorkScheduler,
    savedSearchRefreshScheduler: SavedSearchRefreshScheduler,
    incomingRequests: IncomingNavigationRequests,
) {
    val context = LocalContext.current
    val application = remember(context) { context.applicationContext as PaperReaderApplication }
    val extensionInstaller = application.extensionInstaller
    var refreshingStores by remember { mutableStateOf(false) }
    val extensionInstallStates by extensionInstaller.states.collectAsStateWithLifecycle()
    val restoreSessionStore = remember(context) {
        FileMetadataRestoreSessionStore(
            directory = java.io.File(context.noBackupFilesDir, "metadata-restore-session"),
            maximumBytes = MAX_METADATA_BACKUP_ARCHIVE_BYTES,
        )
    }
    val screenViewModelFactory = remember(logic, downloadWorkScheduler, restoreSessionStore, preferences) {
        ScreenViewModelFactory(logic, preferences, downloadWorkScheduler, restoreSessionStore, application.paperRemovals)
    }
    val automaticRefreshEnabled by preferences.automaticSavedSearchRefreshEnabled
        .collectAsStateWithLifecycle(false)
    val disabledProviderIds by preferences.disabledProviderIds.collectAsStateWithLifecycle(emptySet())
    val dateFormat by preferences.dateFormat.collectAsStateWithLifecycle(PaperDateFormat.DEFAULT)
    val relativeTimeEnabled by preferences.relativeTime.collectAsStateWithLifecycle(false)
    val tabletUiMode by preferences.tabletUiMode.collectAsStateWithLifecycle(TabletUiMode.AUTOMATIC)
    val showImagesInDescription by preferences.showImagesInDescription.collectAsStateWithLifecycle(true)
    val notificationPublisher = remember(context) { SavedSearchNotificationPublisher(context) }
    val scope = rememberCoroutineScope()
    var notificationsAvailable by remember { mutableStateOf(notificationPublisher.canPost()) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        notificationsAvailable = notificationPublisher.canPost()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, notificationPublisher, themeExtensionManager, logic) {
        var reconcileOnNextResume = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> reconcileOnNextResume = true
                Lifecycle.Event.ON_RESUME -> {
                    notificationsAvailable = notificationPublisher.canPost()
                    if (reconcileOnNextResume) {
                        reconcileOnNextResume = false
                        scope.launch {
                            runCatching { logic.reconcileSourceExtensions() }
                        }
                        scope.launch { themeExtensionManager.refresh() }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(disabledProviderIds) {
        logic.setDisabledProviderIds(disabledProviderIds)
    }

    val onAutomaticRefreshChange = remember<suspend (Boolean) -> Boolean>(
        savedSearchRefreshScheduler,
        notificationPublisher,
        notificationPermission,
    ) {
        { enabled ->
            val changed = savedSearchRefreshScheduler.setEnabled(enabled)
            if (
                changed && enabled && !notificationPublisher.canPost() &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            notificationsAvailable = notificationPublisher.canPost()
            changed
        }
    }
    val onOpenNotificationSettings = remember(context) {
        {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }

    PaperReaderNavigation(
        screenViewModelFactory = screenViewModelFactory,
        settings = AppShellSettings(
            preset = preset,
            themeKey = themeKey,
            themeMode = themeMode,
            dateFormat = dateFormat,
            relativeTimeEnabled = relativeTimeEnabled,
            tabletUiMode = tabletUiMode,
            showImagesInDescription = showImagesInDescription,
            themeCatalog = themeCatalog,
        ),
        notifications = NotificationSettingsBindings(
            automaticRefreshEnabled = automaticRefreshEnabled,
            notificationsAvailable = notificationsAvailable,
            onAutomaticRefreshChange = onAutomaticRefreshChange,
            onOpenNotificationSettings = onOpenNotificationSettings,
        ),
        extensionInstalls = ExtensionInstallBindings(
            installStates = extensionInstallStates,
            onInstallExtension = extensionInstaller::enqueue,
            onDismissInstallState = extensionInstaller::cancelOrDismiss,
            refreshingStores = refreshingStores,
            onRefreshStores = {
                if (!refreshingStores) {
                    refreshingStores = true
                    application.applicationIoScope.launch {
                        try {
                            application.refreshExtensionCatalogs(alwaysReconcile = true)
                        } finally {
                            refreshingStores = false
                        }
                    }
                }
            },
        ),
        incomingRequests = incomingRequests,
    )
}

@Composable
private fun PaperReaderNavigation(
    screenViewModelFactory: ScreenViewModelFactory,
    settings: AppShellSettings,
    notifications: NotificationSettingsBindings,
    extensionInstalls: ExtensionInstallBindings,
    incomingRequests: IncomingNavigationRequests,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showPrimaryNavigation = shouldShowPrimaryNavigation(currentRoute)
    AdaptiveAppShell(
        destinations = AppDestination.entries,
        currentRoute = currentRoute,
        tabletUiMode = settings.tabletUiMode,
        showPrimaryNavigation = showPrimaryNavigation,
        onNavigate = { destination -> navController.navigateToPrimaryDestination(destination.route) },
    ) { modifier ->
        AppNavHost(
            navController = navController,
            screenViewModelFactory = screenViewModelFactory,
            settings = settings,
            notifications = notifications,
            extensionInstalls = extensionInstalls,
            incomingRequests = incomingRequests,
            modifier = modifier,
        )
    }
}
