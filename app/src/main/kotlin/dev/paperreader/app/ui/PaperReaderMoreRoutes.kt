package dev.paperreader.app.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import dev.paperreader.app.R
import dev.paperreader.app.currentAppLanguageTag
import dev.paperreader.app.findActivity
import dev.paperreader.app.setAppLanguage
import dev.paperreader.app.supportedAppLanguageTags
import dev.paperreader.app.ui.model.LocalPdfImportUiState
import dev.paperreader.app.ui.model.appLanguageOptions
import dev.paperreader.app.ui.model.appLanguageSummary
import dev.paperreader.app.ui.screen.AboutScreen
import dev.paperreader.app.ui.screen.AppLanguageScreen
import dev.paperreader.app.ui.screen.AppearanceAction
import dev.paperreader.app.ui.screen.AppearanceScreen
import dev.paperreader.app.ui.screen.AppearanceViewModel
import dev.paperreader.app.ui.screen.CollectionsScreen
import dev.paperreader.app.ui.screen.CollectionsViewModel
import dev.paperreader.app.ui.screen.DataBackupAction
import dev.paperreader.app.ui.screen.DataBackupScreen
import dev.paperreader.app.ui.screen.DataBackupViewModel
import dev.paperreader.app.ui.screen.DownloadQueueAction
import dev.paperreader.app.ui.screen.DownloadQueueScreen
import dev.paperreader.app.ui.screen.DownloadQueueViewModel
import dev.paperreader.app.ui.screen.HighlightsScreen
import dev.paperreader.app.ui.screen.HighlightsViewModel
import dev.paperreader.app.ui.screen.LibraryAction
import dev.paperreader.app.ui.screen.LibrarySettingsScreen
import dev.paperreader.app.ui.screen.LibraryTransferViewModel
import dev.paperreader.app.ui.screen.LibraryViewModel
import dev.paperreader.app.ui.screen.MarketplaceScreen
import dev.paperreader.app.ui.screen.MoreAction
import dev.paperreader.app.ui.screen.MoreScreen
import dev.paperreader.app.ui.screen.MoreViewModel
import dev.paperreader.app.ui.screen.ReadLaterScreen
import dev.paperreader.app.ui.screen.ReadLaterViewModel
import dev.paperreader.app.ui.screen.ReaderSettingsScreen
import dev.paperreader.app.ui.screen.ReadingImportsAction
import dev.paperreader.app.ui.screen.ReadingImportsScreen
import dev.paperreader.app.ui.screen.ReadingImportsViewModel
import dev.paperreader.app.ui.screen.SettingsScreen
import dev.paperreader.app.ui.screen.SettingsViewModel
import dev.paperreader.app.ui.screen.SourcesAction
import dev.paperreader.app.ui.screen.SourcesScreen
import dev.paperreader.app.ui.screen.SourcesViewModel
import dev.paperreader.app.ui.screen.StatsScreen
import dev.paperreader.app.ui.screen.StatsViewModel
import dev.paperreader.app.ui.screen.TagsScreen
import dev.paperreader.app.ui.screen.TagsViewModel
import dev.paperreader.app.ui.screen.UpdatesNotificationsScreen
import dev.paperreader.app.ui.screen.blockedExtensionPackages
import dev.paperreader.app.ui.screen.installedExtensionVersions
import kotlinx.coroutines.launch

internal fun NavGraphBuilder.registerMoreRoutes(
    navController: NavHostController,
    screenViewModelFactory: ScreenViewModelFactory,
    settings: AppShellSettings,
    notifications: NotificationSettingsBindings,
    extensionInstalls: ExtensionInstallBindings,
    activeIncomingPdfRequestId: () -> Long?,
    onClearActiveIncomingPdfRequest: () -> Unit,
    onIncomingPdfConsumed: (Long) -> Unit,
) {
    composable(AppRoutes.MORE) { entry ->
        val moreEntry = remember(entry) { navController.getBackStackEntry(AppRoutes.MORE) }
        val moreViewModel: MoreViewModel = viewModel(
            viewModelStoreOwner = moreEntry,
            factory = remember(screenViewModelFactory) { screenViewModelFactory.more() },
        )
        val importsViewModel: ReadingImportsViewModel = viewModel(
            viewModelStoreOwner = moreEntry,
            factory = remember(screenViewModelFactory) { screenViewModelFactory.readingImports() },
        )
        val moreState by moreViewModel.uiState.collectAsStateWithLifecycle()
        val importsState by importsViewModel.uiState.collectAsStateWithLifecycle()
        LaunchedEffect(importsState) {
            moreViewModel.onAction(MoreAction.SetLocalPdfImportState(importsState))
        }
        MoreScreen(
            state = moreState,
            onOpenCollections = { navController.navigateToMoreBranch(AppRoutes.MORE_COLLECTIONS) },
            onOpenTags = { navController.navigateToMoreBranch(AppRoutes.MORE_TAGS) },
            onOpenReadingImports = { navController.navigateToMoreBranch(AppRoutes.MORE_READING_IMPORTS) },
            onOpenSources = { navController.navigateToMoreBranch(AppRoutes.MORE_SOURCES) },
            onOpenMarketplace = { navController.navigateToMoreBranch(AppRoutes.MORE_MARKETPLACE) },
            onOpenDownloadQueue = { navController.navigateToMoreBranch(AppRoutes.MORE_DOWNLOAD_QUEUE) },
            onOpenStats = { navController.navigateToMoreBranch(AppRoutes.MORE_STATS) },
            onOpenHighlights = { navController.navigateToMoreBranch(AppRoutes.MORE_HIGHLIGHTS) },
            onOpenReadLater = { navController.navigateToMoreBranch(AppRoutes.MORE_READ_LATER) },
            onOpenSettings = { navController.navigateToMoreBranch(AppRoutes.MORE_SETTINGS) },
            onOpenAbout = { navController.navigateToMoreBranch(AppRoutes.MORE_ABOUT) },
        )
    }
    composable(AppRoutes.MORE_APPEARANCE) {
        val appearanceViewModel: AppearanceViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.appearance() },
        )
        val appearanceState by appearanceViewModel.uiState.collectAsStateWithLifecycle()
        AppearanceScreen(
            appLanguageSummary = appLanguageSummary(
                selectedTag = LocalContext.current.currentAppLanguageTag(),
                defaultTitle = stringResource(R.string.app_language_default_title),
            ),
            onOpenAppLanguage = { navController.navigateToMoreChild(AppRoutes.MORE_APPEARANCE, AppRoutes.MORE_APP_LANGUAGE) },
            selectedThemeKey = appearanceState.themeKey,
            selectedThemeMode = appearanceState.themeMode,
            communityThemes = settings.themeCatalog.themes,
            communityThemesLoading = settings.themeCatalog.loading,
            communityThemeIssues = settings.themeCatalog.issues,
            onThemeChange = { appearanceViewModel.onAction(AppearanceAction.SetThemeKey(it)) },
            onThemeModeChange = { appearanceViewModel.onAction(AppearanceAction.SetThemeMode(it)) },
            selectedLibraryLayout = appearanceState.libraryLayout,
            onLibraryLayoutChange = { appearanceViewModel.onAction(AppearanceAction.SetLibraryLayout(it)) },
            selectedDateFormat = appearanceState.dateFormat,
            onDateFormatChange = { appearanceViewModel.onAction(AppearanceAction.SetDateFormat(it)) },
            relativeTimeEnabled = appearanceState.relativeTimeEnabled,
            onRelativeTimeChange = { appearanceViewModel.onAction(AppearanceAction.SetRelativeTime(it)) },
            tabletUiMode = appearanceState.tabletUiMode,
            onTabletUiModeChange = { appearanceViewModel.onAction(AppearanceAction.SetTabletUiMode(it)) },
            showImagesInDescription = appearanceState.showImagesInDescription,
            onShowImagesInDescriptionChange = {
                appearanceViewModel.onAction(AppearanceAction.SetShowImagesInDescription(it))
            },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_APP_LANGUAGE) {
        val context = LocalContext.current
        val supportedTags = remember(context) { context.resources.supportedAppLanguageTags() }
        val currentLocale = LocalConfiguration.current.locales[0]
        val defaultTitle = stringResource(R.string.app_language_default_title)
        val defaultSubtitle = stringResource(R.string.app_language_default_summary)
        val options = remember(supportedTags, currentLocale, defaultTitle, defaultSubtitle) {
            appLanguageOptions(supportedTags, currentLocale, defaultTitle, defaultSubtitle)
        }
        var selectedTag by remember { mutableStateOf(context.currentAppLanguageTag()) }
        AppLanguageScreen(
            selectedTag = selectedTag,
            options = options,
            onLanguageChange = { tag ->
                if (tag != selectedTag) {
                    context.setAppLanguage(tag)
                    selectedTag = tag
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        context.findActivity()?.recreate()
                    }
                }
            },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_COLLECTIONS) { entry ->
        val collectionsViewModel: CollectionsViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.collections() },
        )
        val collectionsState by collectionsViewModel.uiState.collectAsStateWithLifecycle()
        val libraryEntry = remember(entry) { navController.getBackStackEntry(AppRoutes.LIBRARY) }
        val libraryViewModel: LibraryViewModel = viewModel(
            viewModelStoreOwner = libraryEntry,
            factory = remember(screenViewModelFactory) { screenViewModelFactory.library() },
        )
        CollectionsScreen(
            collections = collectionsState,
            onCreateCollection = collectionsViewModel::createCollection,
            onRenameCollection = collectionsViewModel::renameCollection,
            onDeleteCollection = collectionsViewModel::deleteCollection,
            onOpenCollection = { id ->
                libraryViewModel.onAction(LibraryAction.ClearFilters)
                libraryViewModel.onAction(LibraryAction.SetCollection(id))
                navController.navigateToPrimaryDestination(AppRoutes.LIBRARY)
            },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_TAGS) {
        val tagsViewModel: TagsViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.tags() },
        )
        val tagsState by tagsViewModel.uiState.collectAsStateWithLifecycle()
        TagsScreen(
            tags = tagsState,
            onRenameTag = tagsViewModel::renameTag,
            onDeleteTag = tagsViewModel::deleteTag,
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_READING_IMPORTS) { entry ->
        val moreEntry = remember(entry) { navController.getBackStackEntry(AppRoutes.MORE) }
        val importsViewModel: ReadingImportsViewModel = viewModel(
            viewModelStoreOwner = moreEntry,
            factory = remember(screenViewModelFactory) { screenViewModelFactory.readingImports() },
        )
        val importsState by importsViewModel.uiState.collectAsStateWithLifecycle()
        val activeRequestId = activeIncomingPdfRequestId()
        LaunchedEffect(importsState, activeRequestId) {
            if (
                activeRequestId != null &&
                (importsState is LocalPdfImportUiState.Confirming ||
                    importsState is LocalPdfImportUiState.Failed)
            ) {
                onIncomingPdfConsumed(activeRequestId)
                onClearActiveIncomingPdfRequest()
            }
        }
        val pdfPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri -> uri?.let { importsViewModel.onAction(ReadingImportsAction.Prepare(it.toString())) } }
        ReadingImportsScreen(
            state = importsState,
            onRequestImport = { pdfPicker.launch(arrayOf("application/pdf")) },
            onConfirmImport = { importsViewModel.onAction(ReadingImportsAction.Confirm(it)) },
            onDismissImport = {
                importsViewModel.onAction(ReadingImportsAction.Dismiss)
                activeIncomingPdfRequestId()?.let(onIncomingPdfConsumed)
                onClearActiveIncomingPdfRequest()
            },
            onOpenImportedPaper = { navController.navigate(AppRoutes.detail(it)) },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_UPDATES) {
        UpdatesNotificationsScreen(
            notifications.automaticRefreshEnabled,
            notifications.notificationsAvailable,
            notifications.onAutomaticRefreshChange,
            notifications.onOpenNotificationSettings,
            navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_DATA_BACKUP) { entry ->
        val moreEntry = remember(entry) { navController.getBackStackEntry(AppRoutes.MORE) }
        val backupViewModel: DataBackupViewModel = viewModel(
            viewModelStoreOwner = moreEntry,
            factory = remember(screenViewModelFactory) { screenViewModelFactory.dataBackup() },
        )
        val backupState by backupViewModel.uiState.collectAsStateWithLifecycle()
        val transferViewModel: LibraryTransferViewModel = viewModel(
            viewModelStoreOwner = moreEntry,
            factory = remember(screenViewModelFactory) { screenViewModelFactory.libraryTransfer() },
        )
        val transferState by transferViewModel.uiState.collectAsStateWithLifecycle()
        val transferFiles = rememberLibraryTransferFileActions(transferViewModel, backupViewModel)
        DataBackupScreen(
            state = backupState,
            onRequestExport = transferFiles.exportMetadata,
            onRequestImport = transferFiles.importMetadata,
            transferState = transferState,
            onExportLibrary = transferFiles.exportLibrary,
            onImportLibrary = transferFiles.importLibrary,
            onExportBibliography = transferFiles.exportBibliography,
            onImportBibliography = transferFiles.importBibliography,
            onExportNotes = transferFiles.exportNotes,
            onConfirmTransfer = transferViewModel::confirm,
            onDismissTransfer = transferViewModel::dismiss,
            onConfirmRestore = { backupViewModel.onAction(DataBackupAction.ConfirmRestore) },
            onDismissState = { backupViewModel.onAction(DataBackupAction.Dismiss) },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_DOWNLOAD_QUEUE) {
        val queueViewModel: DownloadQueueViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.downloadQueue() },
        )
        val queueState by queueViewModel.uiState.collectAsStateWithLifecycle()
        DownloadQueueScreen(
            tasks = queueState.tasks,
            library = queueState.library,
            actions = queueState.actions,
            onOpenPaper = { navController.navigate(AppRoutes.detail(it)) },
            onCancel = { queueViewModel.onAction(DownloadQueueAction.Cancel(it)) },
            onRetry = { queueViewModel.onAction(DownloadQueueAction.Retry(it)) },
            onRemove = { queueViewModel.onAction(DownloadQueueAction.Remove(it)) },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_STATS) {
        val statsViewModel: StatsViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.stats() },
        )
        val statsState by statsViewModel.uiState.collectAsStateWithLifecycle()
        StatsScreen(
            stats = statsState,
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_READ_LATER) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val readLaterViewModel: ReadLaterViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.readLater() },
        )
        val readLaterState by readLaterViewModel.uiState.collectAsStateWithLifecycle()
        ReadLaterScreen(
            state = readLaterState,
            onReadPaper = { paper ->
                scope.launch {
                    if (!openPaperForReading(context, paper, settings, readLaterViewModel::recordedPaper)) {
                        navController.navigate(AppRoutes.detail(paper.id))
                    }
                }
            },
            onMove = { workId, direction -> scope.launch { readLaterViewModel.move(workId, direction) } },
            onRemove = { workId -> scope.launch { readLaterViewModel.remove(workId) } },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_HIGHLIGHTS) {
        val highlightsViewModel: HighlightsViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.highlights() },
        )
        val highlightsState by highlightsViewModel.uiState.collectAsStateWithLifecycle()
        HighlightsScreen(
            state = highlightsState,
            onOpenHighlight = { navController.navigate(AppRoutes.read(it.workId, it.annotationId)) },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_SETTINGS) {
        val settingsViewModel: SettingsViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.settings() },
        )
        val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
        SettingsScreen(
            state = settingsState,
            onAction = settingsViewModel::onAction,
            onOpenAppearance = { navController.navigateToMoreChild(AppRoutes.MORE_SETTINGS, AppRoutes.MORE_APPEARANCE) },
            onOpenLibrary = { navController.navigateToMoreChild(AppRoutes.MORE_SETTINGS, AppRoutes.MORE_LIBRARY_SETTINGS) },
            onOpenReader = { navController.navigateToMoreChild(AppRoutes.MORE_SETTINGS, AppRoutes.MORE_READER_SETTINGS) },
            onOpenUpdates = { navController.navigateToMoreChild(AppRoutes.MORE_SETTINGS, AppRoutes.MORE_UPDATES) },
            onOpenDataBackup = { navController.navigateToMoreChild(AppRoutes.MORE_SETTINGS, AppRoutes.MORE_DATA_BACKUP) },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_LIBRARY_SETTINGS) {
        val appearanceViewModel: AppearanceViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.appearance() },
        )
        val appearanceState by appearanceViewModel.uiState.collectAsStateWithLifecycle()
        LibrarySettingsScreen(
            selectedLayout = appearanceState.libraryLayout,
            onLayoutChange = { appearanceViewModel.onAction(AppearanceAction.SetLibraryLayout(it)) },
            onOpenCollections = {
                navController.navigateToMoreChild(AppRoutes.MORE_LIBRARY_SETTINGS, AppRoutes.MORE_COLLECTIONS)
            },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_READER_SETTINGS) {
        ReaderSettingsScreen(onBack = navController::popBackStack)
    }
    composable(AppRoutes.MORE_SOURCES) {
        val sourcesViewModel: SourcesViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.sources() },
        )
        val providers by sourcesViewModel.providers.collectAsStateWithLifecycle()
        val stores by sourcesViewModel.extensionStores.collectAsStateWithLifecycle()
        val storeAction by sourcesViewModel.action.collectAsStateWithLifecycle()
        SourcesScreen(
            providers = providers,
            extensionStores = stores,
            extensionStoreAction = storeAction,
            onPreviewStore = { indexUrl, publicKey ->
                sourcesViewModel.onAction(SourcesAction.PreviewStore(indexUrl, publicKey))
            },
            onConfirmStore = { sourcesViewModel.onAction(SourcesAction.ConfirmStore) },
            onDismissStoreAction = { sourcesViewModel.onAction(SourcesAction.DismissStoreAction) },
            onRefreshStore = { sourcesViewModel.onAction(SourcesAction.RefreshStore(it)) },
            onRemoveStore = { sourcesViewModel.onAction(SourcesAction.RemoveStore(it)) },
            installStates = extensionInstalls.installStates,
            installedThemeVersions = settings.themeCatalog.installedVersions,
            blockedThemePackages = settings.themeCatalog.issues.mapTo(hashSetOf()) { it.packageName },
            onInstallExtension = extensionInstalls.onInstallExtension,
            onDismissInstallState = extensionInstalls.onDismissInstallState,
            onProviderEnabledChange = { providerId, enabled ->
                sourcesViewModel.onAction(SourcesAction.SetProviderEnabled(providerId, enabled))
            },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_MARKETPLACE) {
        val sourcesViewModel: SourcesViewModel = viewModel(
            factory = remember(screenViewModelFactory) { screenViewModelFactory.sources() },
        )
        val providers by sourcesViewModel.providers.collectAsStateWithLifecycle()
        val stores by sourcesViewModel.extensionStores.collectAsStateWithLifecycle()
        MarketplaceScreen(
            extensionStores = stores,
            refreshing = extensionInstalls.refreshingStores,
            installedVersions = providers.installedExtensionVersions(settings.themeCatalog.installedVersions),
            blockedPackages = providers.blockedExtensionPackages(
                settings.themeCatalog.issues.mapTo(hashSetOf()) { it.packageName },
            ),
            installStates = extensionInstalls.installStates,
            onInstallExtension = extensionInstalls.onInstallExtension,
            onDismissInstallState = extensionInstalls.onDismissInstallState,
            onRefresh = extensionInstalls.onRefreshStores,
            onManageStores = { navController.navigateToMoreChild(AppRoutes.MORE_MARKETPLACE, AppRoutes.MORE_SOURCES) },
            onBack = navController::popBackStack,
        )
    }
    composable(AppRoutes.MORE_ABOUT) { AboutScreen(onBack = navController::popBackStack) }
}

