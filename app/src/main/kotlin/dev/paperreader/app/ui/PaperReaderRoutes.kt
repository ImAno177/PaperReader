package dev.paperreader.app.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.app.search.GoogleSearchActivity
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.screen.DetailScreen
import dev.paperreader.app.ui.screen.DiscoverAction
import dev.paperreader.app.ui.screen.DiscoverScreen
import dev.paperreader.app.ui.screen.DiscoverViewModel
import dev.paperreader.app.ui.screen.HistoryAction
import dev.paperreader.app.ui.screen.HistoryScreen
import dev.paperreader.app.ui.screen.HistoryViewModel
import dev.paperreader.app.ui.screen.LibraryScreen
import dev.paperreader.app.ui.screen.LibraryViewModel
import dev.paperreader.app.ui.screen.OpenAccessPdfSection
import dev.paperreader.app.ui.screen.PaperDetailAction
import dev.paperreader.app.ui.screen.PaperDetailViewModel
import dev.paperreader.app.ui.screen.ReadingImportsAction
import dev.paperreader.app.ui.screen.ReadingImportsViewModel
import dev.paperreader.app.ui.screen.RelatedPapersScreen
import dev.paperreader.app.ui.screen.RelatedPapersViewModel
import dev.paperreader.app.ui.screen.UpdatesAction
import dev.paperreader.app.ui.screen.UpdatesScreen
import dev.paperreader.app.ui.screen.UpdatesViewModel
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.provider.PaperRelation
import kotlinx.coroutines.launch

@Composable
internal fun AppNavHost(
    navController: NavHostController,
    screenViewModelFactory: ScreenViewModelFactory,
    settings: AppShellSettings,
    notifications: NotificationSettingsBindings,
    extensionInstalls: ExtensionInstallBindings,
    incomingRequests: IncomingNavigationRequests,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val googleCanvasColor = PaperTheme.tokens.canvas.toArgb()
    val googleInkColor = PaperTheme.tokens.ink.toArgb()
    val googleDarkTheme = settings.themeMode.resolveDarkTheme(isSystemInDarkTheme())
    val invalidReferenceMessage = stringResource(R.string.share_reference_invalid)
    var activeIncomingPdfRequestId by remember { mutableStateOf<Long?>(null) }

    IncomingPaperReferenceEffect(
        request = incomingRequests.incomingPaperReferenceRequest,
        onNavigateToDiscover = {
            if (navController.currentDestination?.route != AppRoutes.DISCOVER) {
                navController.navigate(AppRoutes.DISCOVER) { launchSingleTop = true }
            }
        },
        onSearch = { query ->
            val entry = navController.getBackStackEntry(AppRoutes.DISCOVER)
            ViewModelProvider(entry, screenViewModelFactory.discover())
                .get(DiscoverViewModel::class.java)
                .onAction(DiscoverAction.Search(query))
        },
        onInvalid = {
            Toast.makeText(context, invalidReferenceMessage, Toast.LENGTH_LONG).show()
        },
        onConsumed = incomingRequests.onIncomingPaperReferenceConsumed,
        awaitSources = { (context.applicationContext as? PaperReaderApplication)?.startupExtensionReconcile?.join() },
    )

    LaunchedEffect(incomingRequests.openUpdatesRequestId) {
        val requestId = incomingRequests.openUpdatesRequestId ?: return@LaunchedEffect
        if (navController.currentDestination?.route != AppRoutes.UPDATES) {
            navController.navigate(AppRoutes.UPDATES) { launchSingleTop = true }
        }
        incomingRequests.onOpenUpdatesConsumed(requestId)
    }

    LaunchedEffect(incomingRequests.openSearchRequestId) {
        val requestId = incomingRequests.openSearchRequestId ?: return@LaunchedEffect
        if (navController.currentDestination?.route != AppRoutes.DISCOVER) {
            navController.navigate(AppRoutes.DISCOVER) { launchSingleTop = true }
        }
        incomingRequests.onOpenSearchConsumed(requestId)
    }

    LaunchedEffect(incomingRequests.continueReadingRequestId) {
        if (incomingRequests.continueReadingRequestId == null) return@LaunchedEffect
        if (navController.currentDestination?.route != AppRoutes.LIBRARY) {
            navController.navigate(AppRoutes.LIBRARY) { launchSingleTop = true }
        }
    }

    LaunchedEffect(incomingRequests.openExtensionsRequestId) {
        val requestId = incomingRequests.openExtensionsRequestId ?: return@LaunchedEffect
        if (navController.currentDestination?.route != AppRoutes.MORE_SOURCES) {
            navController.navigateToMoreBranch(AppRoutes.MORE_SOURCES)
        }
        incomingRequests.onOpenExtensionsConsumed(requestId)
    }

    LaunchedEffect(incomingRequests.incomingPdfRequest) {
        val request = incomingRequests.incomingPdfRequest ?: return@LaunchedEffect
        if (activeIncomingPdfRequestId == request.id) return@LaunchedEffect
        navController.navigateToMoreBranch(AppRoutes.MORE_READING_IMPORTS)
        val entry = navController.getBackStackEntry(AppRoutes.MORE)
        val imports = ViewModelProvider(entry, screenViewModelFactory.readingImports())
            .get(ReadingImportsViewModel::class.java)
        if (imports.onAction(ReadingImportsAction.Prepare(request.uri.toString()))) {
            activeIncomingPdfRequestId = request.id
        } else {
            incomingRequests.onIncomingPdfConsumed(request.id)
        }
    }

    NavHost(
        navController = navController,
        startDestination = AppRoutes.LIBRARY,
        modifier = modifier,
        enterTransition = { routeEnterTransition() },
        exitTransition = { routeExitTransition() },
        popEnterTransition = { routeEnterTransition() },
        popExitTransition = { routeExitTransition() },
    ) {
        composable(AppRoutes.LIBRARY) {
            val libraryViewModel: LibraryViewModel = viewModel(
                factory = remember(screenViewModelFactory) { screenViewModelFactory.library() },
            )
            val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
            val readLibraryPaper: (PaperUi, Boolean) -> Unit = { paper, resume ->
                scope.launch {
                    if (!openPaperForReading(context, paper, settings, libraryViewModel::recordedPaper, resume = resume)) {
                        navController.navigate(AppRoutes.detail(paper.id))
                    }
                }
            }
            LaunchedEffect(incomingRequests.continueReadingRequestId) {
                val requestId = incomingRequests.continueReadingRequestId ?: return@LaunchedEffect
                libraryViewModel.continueReadingPaper()?.let { readLibraryPaper(it, true) }
                incomingRequests.onContinueReadingConsumed(requestId)
            }
            LibraryScreen(
                state = libraryState.copy(query = libraryViewModel.query),
                onAction = libraryViewModel::onAction,
                onOpenPaper = { navController.navigate(AppRoutes.detail(it)) },
                onDiscover = { navController.navigate(AppRoutes.DISCOVER) },
                onImportPdf = { navController.navigateToMoreBranch(AppRoutes.MORE_READING_IMPORTS) },
                onReadPaper = { readLibraryPaper(it, false) },
                onContinueReading = { readLibraryPaper(it, true) },
                resultsCache = libraryViewModel.resultsCache,
            )
        }
        composable(AppRoutes.DISCOVER) {
            val discoverViewModel: DiscoverViewModel = viewModel(
                factory = remember(screenViewModelFactory) { screenViewModelFactory.discover() },
            )
            val searchState by discoverViewModel.uiState.collectAsStateWithLifecycle()
            val savedSearches by discoverViewModel.savedSearches.collectAsStateWithLifecycle()
            val savedSearchActions by discoverViewModel.savedSearchActions.collectAsStateWithLifecycle()
            DiscoverScreen(
                state = searchState,
                onSearch = { discoverViewModel.onAction(DiscoverAction.Search(it)) },
                onClear = { discoverViewModel.onAction(DiscoverAction.ClearSearch) },
                onSave = { discoverViewModel.onAction(DiscoverAction.Save(it)) },
                onOpenPaper = { navController.navigate(AppRoutes.detail(it)) },
                savedSearches = savedSearches,
                savedSearchActions = savedSearchActions,
                onSaveSearch = { discoverViewModel.onAction(DiscoverAction.CreateSavedSearch(it)) },
                onOpenUpdates = { navController.navigate(AppRoutes.UPDATES) { launchSingleTop = true } },
                onOpenSources = { navController.navigateToMoreBranch(AppRoutes.MORE_SOURCES) },
                onSearchGoogle = { query ->
                    context.startActivity(
                        GoogleSearchActivity.createIntent(
                            context = context,
                            query = query,
                            canvasColor = googleCanvasColor,
                            inkColor = googleInkColor,
                            darkTheme = googleDarkTheme,
                        ),
                    )
                },
            )
        }
        composable(AppRoutes.UPDATES) {
            val updatesViewModel: UpdatesViewModel = viewModel(
                factory = remember(screenViewModelFactory) { screenViewModelFactory.updates() },
            )
            val updatesState by updatesViewModel.uiState.collectAsStateWithLifecycle()
            UpdatesScreen(
                tasks = updatesState.tasks,
                library = updatesState.library,
                providers = updatesState.providers,
                savedSearches = updatesState.savedSearches,
                savedSearchActions = updatesState.savedSearchActions,
                actions = updatesState.downloadActions,
                onOpenPaper = { navController.navigate(AppRoutes.read(it)) },
                onRefreshSearch = { updatesViewModel.onAction(UpdatesAction.RefreshSearch(it)) },
                onDeleteSearch = { updatesViewModel.onAction(UpdatesAction.DeleteSearch(it)) },
                onMarkHitRead = { updatesViewModel.onAction(UpdatesAction.MarkHitRead(it)) },
                onSaveHit = { updatesViewModel.onAction(UpdatesAction.SaveHit(it)) },
                onCancel = { updatesViewModel.onAction(UpdatesAction.CancelTask(it)) },
                onRetry = { updatesViewModel.onAction(UpdatesAction.RetryTask(it)) },
                onRemove = { updatesViewModel.onAction(UpdatesAction.RemoveTask(it)) },
                onOpenSearch = { navController.navigateToPrimaryDestination(AppRoutes.DISCOVER) },
                dateFormat = settings.dateFormat,
                relativeTimeEnabled = settings.relativeTimeEnabled,
            )
        }
        composable(AppRoutes.HISTORY) {
            val historyViewModel: HistoryViewModel = viewModel(
                factory = remember(screenViewModelFactory) { screenViewModelFactory.history() },
            )
            val historyState by historyViewModel.uiState.collectAsStateWithLifecycle()
            HistoryScreen(
                state = historyState,
                onOpenPaper = { navController.navigate(AppRoutes.read(it)) },
                onRemove = { historyViewModel.onAction(HistoryAction.Remove(it)) },
                dateFormat = settings.dateFormat,
                relativeTimeEnabled = settings.relativeTimeEnabled,
            )
        }
        registerMoreRoutes(
            navController = navController,
            screenViewModelFactory = screenViewModelFactory,
            settings = settings,
            notifications = notifications,
            extensionInstalls = extensionInstalls,
            activeIncomingPdfRequestId = { activeIncomingPdfRequestId },
            onClearActiveIncomingPdfRequest = { activeIncomingPdfRequestId = null },
            onIncomingPdfConsumed = incomingRequests.onIncomingPdfConsumed,
        )
        composable(
            AppRoutes.READ,
            arguments = listOf(
                navArgument("workId") { type = NavType.StringType },
                navArgument("annotationId") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val workId = entry.arguments?.getString("workId").orEmpty()
            val annotationId = entry.arguments?.getString("annotationId")
            val readViewModel: PaperDetailViewModel = viewModel(
                factory = remember(screenViewModelFactory, workId) { screenViewModelFactory.detail(workId) },
            )
            val readState by readViewModel.uiState.collectAsStateWithLifecycle()
            var launched by rememberSaveable(workId) { mutableStateOf(false) }
            val paperState = readState.paper
            LaunchedEffect(paperState, launched) {
                if (launched || paperState is LoadState.Loading) return@LaunchedEffect
                launched = true
                val paper = (paperState as? LoadState.Ready)?.value
                val opened = paper != null &&
                    openPaperForReading(context, paper, settings, readViewModel::recordedPaper, annotationId)
                if (opened) {
                    navController.popBackStack()
                } else {
                    navController.navigate(AppRoutes.detail(workId)) {
                        popUpTo(AppRoutes.READ) { inclusive = true }
                    }
                }
            }
            PaperStatePanel(
                title = stringResource(R.string.library_loading_title),
                loading = true,
                modifier = Modifier.fillMaxSize().background(PaperTheme.tokens.canvas),
            )
        }
        composable(
            AppRoutes.DETAIL,
            arguments = listOf(navArgument("workId") { type = NavType.StringType }),
            enterTransition = {
                slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 10 } +
                    fadeIn(tween(180, easing = FastOutSlowInEasing))
            },
            popExitTransition = {
                slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 10 } +
                    fadeOut(tween(140, easing = FastOutSlowInEasing))
            },
        ) { entry ->
            val workId = entry.arguments?.getString("workId").orEmpty()
            val detailViewModel: PaperDetailViewModel = viewModel(
                factory = remember(screenViewModelFactory, workId) { screenViewModelFactory.detail(workId) },
            )
            val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()
            val citationGraphAvailable by detailViewModel.citationGraphAvailable.collectAsStateWithLifecycle()
            val openAccessPdf by detailViewModel.openAccessPdf.collectAsStateWithLifecycle()
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                detailViewModel.refreshReadablePaperCacheReadiness()
            }
            DetailScreen(
                state = detailState.paper,
                collections = detailState.collections,
                themePreset = settings.preset,
                themeKey = settings.themeKey,
                themeMode = settings.themeMode,
                downloadTasks = (detailState.tasks as? LoadState.Ready)?.value
                    ?.filter { it.workId?.value == workId }
                    .orEmpty(),
                showImagesInDescription = settings.showImagesInDescription,
                requestingManifestations = detailState.downloadActions.requestingManifestations,
                failedManifestations = detailState.downloadActions.failedManifestations,
                readableCacheReadiness = detailState.readableCacheReadiness,
                onBack = navController::popBackStack,
                onStatusChange = { detailViewModel.onAction(PaperDetailAction.SetStatus(it)) },
                onRepairSavedPaper = { detailViewModel.onAction(PaperDetailAction.RepairSavedPaper) },
                onRequestDownload = { detailViewModel.onAction(PaperDetailAction.RequestDownload(it)) },
                onGetDownloadedPaper = detailViewModel::recordedPaper,
                onLoadReadablePaper = detailViewModel::loadReadablePaper,
                onReadReadableAsset = detailViewModel::readReadablePaperAsset,
                onDeleteDownload = detailViewModel::deleteDownload,
                onRemove = detailViewModel::remove,
                onSetCollections = detailViewModel::setCollections,
                tags = detailState.tags,
                onAddTag = detailViewModel::addTag,
                onRemoveTag = detailViewModel::removeTag,
                onSetPaperNote = detailViewModel::setPaperNote,
                onAddToReadLater = detailViewModel::addToReadLater,
                onRemoveFromReadLater = detailViewModel::removeFromReadLater,
                onRemoved = navController::popBackStack,
                showCitations = citationGraphAvailable,
                onOpenRelated = { relation -> navController.navigate(AppRoutes.related(workId, relation)) },
                openAccessPdf = openAccessPdf,
                onFindOpenAccessPdf = { detailViewModel.onAction(PaperDetailAction.FindOpenAccessPdf) },
            )
        }
        composable(
            AppRoutes.RELATED,
            arguments = listOf(
                navArgument("workId") { type = NavType.StringType },
                navArgument("relation") { type = NavType.StringType },
            ),
        ) { entry ->
            val workId = entry.arguments?.getString("workId").orEmpty()
            val relation = PaperRelation.entries.firstOrNull {
                it.name.equals(entry.arguments?.getString("relation"), ignoreCase = true)
            }
            if (relation == null) {
                LaunchedEffect(Unit) { navController.popBackStack() }
                return@composable
            }
            val relatedViewModel: RelatedPapersViewModel = viewModel(
                factory = remember(screenViewModelFactory, workId, relation) {
                    screenViewModelFactory.related(workId, relation)
                },
            )
            val relatedState by relatedViewModel.uiState.collectAsStateWithLifecycle()
            RelatedPapersScreen(
                state = relatedState,
                onAction = relatedViewModel::onAction,
                onOpenPaper = { navController.navigate(AppRoutes.detail(it)) },
                onBack = navController::popBackStack,
            )
        }
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.switchesPrimaryDestination(): Boolean =
    switchesRootTabs(initialState.destination.route, targetState.destination.route)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.routeEnterTransition(): EnterTransition =
    if (switchesPrimaryDestination()) EnterTransition.None else fadeIn(tween(180, easing = FastOutSlowInEasing))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.routeExitTransition(): ExitTransition =
    if (switchesPrimaryDestination()) ExitTransition.None else fadeOut(tween(140, easing = FastOutSlowInEasing))
