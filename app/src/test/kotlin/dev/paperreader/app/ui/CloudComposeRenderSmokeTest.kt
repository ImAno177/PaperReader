package dev.paperreader.app.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import dev.paperreader.app.ui.components.PaperPrimaryButton
import dev.paperreader.app.ui.components.PaperProgress
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.model.LocalCopyUi
import dev.paperreader.app.ui.model.ManifestationUi
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.SearchCitationMetricsUi
import dev.paperreader.app.ui.model.SearchManifestationUi
import dev.paperreader.app.ui.model.SearchPaperUi
import dev.paperreader.app.ui.screen.AppearanceScreen
import dev.paperreader.app.ui.screen.DetailScreen
import dev.paperreader.app.ui.screen.DiscoverScreen
import dev.paperreader.app.ui.screen.LibraryAction
import dev.paperreader.app.ui.screen.LibraryScreen
import dev.paperreader.app.ui.screen.LibraryUiState
import dev.paperreader.app.ui.screen.MarketplaceScreen
import dev.paperreader.app.ui.screen.MoreScreen
import dev.paperreader.app.ui.screen.MoreUiState
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.ReadingStatus
import dev.paperreader.logic.domain.repository.RemovePaperResult
import dev.paperreader.logic.plugin.ExtensionReleaseKind
import dev.paperreader.logic.plugin.ExtensionStoreRecord
import dev.paperreader.logic.plugin.ExtensionStoreRegistryState
import dev.paperreader.logic.plugin.VerifiedExtensionRelease
import dev.paperreader.logic.plugin.VerifiedExtensionStoreIndex
import dev.paperreader.logic.reader.ReadablePaperCacheReadiness
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CloudComposeRenderSmokeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun rendersLibraryListInLightModeAndCapturesPng() {
        val state = sampleLibraryState(LibraryLayout.LIST)
        captureInShell(AppRoutes.LIBRARY, PaperThemeMode.LIGHT, "library-list-light.png") {
            LibraryScreen(
                state = state,
                onAction = {},
                onOpenPaper = {},
                onDiscover = {},
                onImportPdf = {},
            )
        }
        composeRule.onNodeWithText("Attention Is All You Need").assertIsDisplayed()
        composeRule.onNodeWithText("Deep Residual Learning for Image Recognition").assertIsDisplayed()
    }

    @Test
    fun rendersLibraryListInDarkModeAndCapturesPng() {
        val state = sampleLibraryState(LibraryLayout.LIST)
        captureInShell(AppRoutes.LIBRARY, PaperThemeMode.DARK, "library-list-dark.png") {
            LibraryScreen(
                state = state,
                onAction = {},
                onOpenPaper = {},
                onDiscover = {},
                onImportPdf = {},
            )
        }
        composeRule.onNodeWithText("Attention Is All You Need").assertIsDisplayed()
        composeRule.onNodeWithText("Deep Residual Learning for Image Recognition").assertIsDisplayed()
    }

    @Test
    fun rendersLibraryGridInLightModeAndCapturesPng() {
        val state = sampleLibraryState(LibraryLayout.GRID)
        captureInShell(AppRoutes.LIBRARY, PaperThemeMode.LIGHT, "library-grid-light.png") {
            LibraryScreen(
                state = state,
                onAction = {},
                onOpenPaper = {},
                onDiscover = {},
                onImportPdf = {},
            )
        }
        composeRule.onNodeWithText("Attention Is All You Need").assertIsDisplayed()
    }

    @Test
    fun resetFiltersActionClearsQueryStatusAndCollection() {
        val actions = mutableListOf<LibraryAction>()
        composeRule.setContent {
            PaperReaderTheme(preset = PaperThemePreset.NEOBRUTALISM, themeMode = PaperThemeMode.LIGHT) {
                LibraryScreen(
                    state = sampleLibraryState(LibraryLayout.LIST).copy(
                        query = "nonexistent-topic",
                        statusFilter = LibraryStatusFilter.FINISHED,
                        selectedCollectionId = 1L,
                    ),
                    onAction = { actions.add(it) },
                    onOpenPaper = {},
                    onDiscover = {},
                    onImportPdf = {},
                )
            }
        }
        composeRule.onNodeWithText("No saved papers match").assertIsDisplayed()
        composeRule.onNodeWithText("Reset filters").performClick()
        composeRule.runOnIdle {
            assertEquals(listOf<LibraryAction>(LibraryAction.ClearFilters), actions)
        }
    }

    @Test
    fun progressShowsClampedPercentageOnlyWhenLabelledOrRequested() {
        composeRule.setContent {
            PaperReaderTheme(preset = PaperThemePreset.NEOBRUTALISM, themeMode = PaperThemeMode.LIGHT) {
                Column {
                    PaperProgress(progress = 0.426f, label = "Reading")
                    PaperProgress(progress = 1.7f, showPercentage = true)
                    PaperProgress(progress = 0.33f)
                }
            }
        }
        composeRule.onNodeWithText("Reading").assertIsDisplayed()
        composeRule.onNodeWithText("42%").assertIsDisplayed()
        composeRule.onNodeWithText("100%").assertIsDisplayed()
        composeRule.onNodeWithText("33%").assertDoesNotExist()
    }

    @Test
    fun rendersDiscoverInLightModeAndCapturesPng() {
        val searchState = sampleSearchState()
        captureInShell(AppRoutes.DISCOVER, PaperThemeMode.LIGHT, "discover-light.png") {
            DiscoverScreen(
                state = searchState,
                onSearch = {},
                onClear = {},
                onSave = {},
                onOpenPaper = {},
            )
        }
        composeRule.onNodeWithText("LoRA: Low-Rank Adaptation of Large Language Models").assertIsDisplayed()
        composeRule.onNodeWithText("All sources").assertIsDisplayed()
    }

    @Test
    fun rendersDiscoverInDarkModeAndCapturesPng() {
        val searchState = sampleSearchState()
        captureInShell(AppRoutes.DISCOVER, PaperThemeMode.DARK, "discover-dark.png") {
            DiscoverScreen(
                state = searchState,
                onSearch = {},
                onClear = {},
                onSave = {},
                onOpenPaper = {},
            )
        }
        composeRule.onNodeWithText("LoRA: Low-Rank Adaptation of Large Language Models").assertIsDisplayed()
        composeRule.onNodeWithText("All sources").assertIsDisplayed()
    }

    @Test
    fun rendersDetailInLightModeAndCapturesPng() {
        val paper = samplePapers().first().copy(collectionIds = setOf(1L, 2L))
        val collections = LoadState.Ready(
            listOf(PaperCollectionUi(1L, "Transformers"), PaperCollectionUi(2L, "Core Reading")),
        )
        val readiness = mapOf("m-1" to ReadablePaperCacheReadiness(cached = true, keptForOffline = true))
        captureStandalone(PaperThemeMode.LIGHT, "detail-light.png") {
            DetailScreen(
                state = LoadState.Ready(paper),
                collections = collections,
                readableCacheReadiness = readiness,
                onBack = {},
                onStatusChange = {},
                onRemove = { RemovePaperResult.Removed },
                onRemoved = {},
            )
        }
        composeRule.onNodeWithText("Attention Is All You Need").assertIsDisplayed()
        composeRule.onNodeWithText("Reading status").assertIsDisplayed()
    }

    @Test
    fun rendersDetailInDarkModeAndCapturesPng() {
        val paper = samplePapers().first().copy(collectionIds = setOf(1L, 2L))
        val collections = LoadState.Ready(
            listOf(PaperCollectionUi(1L, "Transformers"), PaperCollectionUi(2L, "Core Reading")),
        )
        val readiness = mapOf("m-1" to ReadablePaperCacheReadiness(cached = true, keptForOffline = true))
        captureStandalone(PaperThemeMode.DARK, "detail-dark.png") {
            DetailScreen(
                state = LoadState.Ready(paper),
                collections = collections,
                readableCacheReadiness = readiness,
                onBack = {},
                onStatusChange = {},
                onRemove = { RemovePaperResult.Removed },
                onRemoved = {},
            )
        }
        composeRule.onNodeWithText("Attention Is All You Need").assertIsDisplayed()
        composeRule.onNodeWithText("Reading status").assertIsDisplayed()
    }

    @Test
    fun rendersAppearanceScreenInLightModeAndCapturesPng() {
        captureStandalone(PaperThemeMode.LIGHT, "appearance-light.png") {
            AppearanceScreen(
                selectedThemeKey = PaperThemePreset.NEOBRUTALISM.storageKey,
                communityThemes = emptyList(),
                communityThemesLoading = false,
                communityThemeIssues = emptyList(),
                selectedThemeMode = PaperThemeMode.LIGHT,
                onThemeChange = {},
                onThemeModeChange = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithText("Neobrutalism").assertIsDisplayed()
    }

    @Test
    fun rendersMoreScreenInLightModeAndCapturesPng() {
        captureInShell(AppRoutes.MORE, PaperThemeMode.LIGHT, "more-light.png") {
            MoreScreen(
                state = MoreUiState(
                    savedPaperCount = LoadState.Ready(12),
                    activeDownloadCount = LoadState.Ready(1),
                    failedDownloadCount = LoadState.Ready(0),
                    collectionCount = LoadState.Ready(3),
                    installedProviderCount = 3,
                    automaticRefreshEnabled = true,
                ),
                selectedPreset = PaperThemePreset.NEOBRUTALISM,
            )
        }
        composeRule.onNodeWithText("Appearance").assertIsDisplayed()
        composeRule.onNodeWithText("Collections").assertIsDisplayed()
    }

    @Test
    fun marketplaceFiltersReleasesAndRequestsInstall() {
        val requested = mutableListOf<String>()
        captureStandalone(PaperThemeMode.LIGHT, "marketplace-light.png") {
            MarketplaceScreen(
                extensionStores = sampleMarketplaceState(),
                refreshing = false,
                installedVersions = mapOf("dev.example.arxiv" to 2L),
                blockedPackages = emptySet(),
                installStates = emptyMap(),
                onInstallExtension = { requested += it.packageName },
                onDismissInstallState = {},
                onRefresh = {},
                onManageStores = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithText("arXiv").assertIsDisplayed()
        composeRule.onNodeWithText("Installed").assertIsDisplayed()
        composeRule.onNodeWithText("Themes").performClick()
        composeRule.onNodeWithText("arXiv").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Install extension, Sepia").performClick()
        composeRule.runOnIdle { assertEquals(listOf("dev.example.sepia"), requested) }
    }

    @Test
    fun navigationBarHidesVisibleLabelsAtLargeFontScaleWhilePreservingContentDescriptions() {
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(currentDensity.density, fontScale = 1.4f)) {
                PaperReaderTheme(preset = PaperThemePreset.NEOBRUTALISM, themeMode = PaperThemeMode.LIGHT) {
                    AdaptiveAppShell(
                        destinations = AppDestination.entries,
                        currentRoute = AppRoutes.LIBRARY,
                        tabletUiMode = TabletUiMode.COMPACT,
                        showPrimaryNavigation = true,
                        onNavigate = {},
                    ) { _ ->
                        Text("Content")
                    }
                }
            }
        }
        composeRule.onNodeWithText("Library").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Library").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Search").assertIsDisplayed()
    }

    @Test
    fun togglingShowPrimaryNavigationPreservesContentStateInCompactAndWideShells() {
        var showPrimary by mutableStateOf(true)
        var tabletMode by mutableStateOf(TabletUiMode.COMPACT)
        composeRule.setContent {
            PaperReaderTheme(
                preset = PaperThemePreset.NEOBRUTALISM,
                themeMode = PaperThemeMode.LIGHT,
            ) {
                AdaptiveAppShell(
                    destinations = AppDestination.entries,
                    currentRoute = AppRoutes.LIBRARY,
                    tabletUiMode = tabletMode,
                    showPrimaryNavigation = showPrimary,
                    onNavigate = {},
                ) { _ ->
                    var count by remember { mutableIntStateOf(0) }
                    Column {
                        Text("counter=$count")
                        Button(onClick = { count += 1 }) {
                            Text("Increment")
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag(PRIMARY_NAVIGATION_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("counter=0").assertIsDisplayed()
        composeRule.onNodeWithText("Increment").performClick()
        composeRule.onNodeWithText("counter=1").assertIsDisplayed()

        showPrimary = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PRIMARY_NAVIGATION_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("counter=1").assertIsDisplayed()

        showPrimary = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PRIMARY_NAVIGATION_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("counter=1").assertIsDisplayed()

        tabletMode = TabletUiMode.WIDE
        showPrimary = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PRIMARY_NAVIGATION_TEST_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Increment").performClick()
        composeRule.onNodeWithText("counter=1").assertIsDisplayed()

        showPrimary = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PRIMARY_NAVIGATION_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("counter=1").assertIsDisplayed()
    }

    @Test
    fun staticAndClickableSurfacesWithDrawPhaseAnimationsRenderAndRespond() {
        composeRule.setContent {
            PaperReaderTheme(
                preset = PaperThemePreset.NEOBRUTALISM,
                themeMode = PaperThemeMode.LIGHT,
            ) {
                var surfaceClicks by remember { mutableIntStateOf(0) }
                var buttonClicks by remember { mutableIntStateOf(0) }
                Column {
                    PaperSurface {
                        Text("Static card")
                    }
                    PaperSurface(onClick = { surfaceClicks += 1 }) {
                        Text("Clickable card")
                        Text("Surface clicks: $surfaceClicks")
                    }
                    PaperPrimaryButton(onClick = { buttonClicks += 1 }) {
                        Text("Action button")
                    }
                    Text("Button clicks: $buttonClicks")
                }
            }
        }

        composeRule.onNodeWithText("Static card").assertIsDisplayed()
        composeRule.onNodeWithText("Clickable card").performClick()
        composeRule.onNodeWithText("Action button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Surface clicks: 1").assertIsDisplayed()
        composeRule.onNodeWithText("Button clicks: 1").assertIsDisplayed()

        saveRootScreenshot("draw-phase-surfaces.png", PaperThemeMode.LIGHT)
    }

    private fun captureInShell(
        route: String,
        mode: PaperThemeMode,
        filename: String,
        screen: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        composeRule.setContent {
            PaperReaderTheme(
                preset = PaperThemePreset.NEOBRUTALISM,
                themeMode = mode,
            ) {
                AdaptiveAppShell(
                    destinations = AppDestination.entries,
                    currentRoute = route,
                    tabletUiMode = TabletUiMode.COMPACT,
                    showPrimaryNavigation = true,
                    onNavigate = {},
                ) {
                    screen()
                }
            }
        }
        saveRootScreenshot(filename, mode)
    }

    private fun captureStandalone(
        mode: PaperThemeMode,
        filename: String,
        screen: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        composeRule.setContent {
            PaperReaderTheme(
                preset = PaperThemePreset.NEOBRUTALISM,
                themeMode = mode,
            ) {
                screen()
            }
        }
        saveRootScreenshot(filename, mode)
    }

    private fun saveRootScreenshot(filename: String, mode: PaperThemeMode) {
        composeRule.waitForIdle()
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertTrue(bitmap.width > 0)
        assertTrue(bitmap.height > 0)
        val configuredDir = (System.getProperty("paperreader.screenshotDir")
            ?: System.getenv("PAPERREADER_SCREENSHOT_DIR"))
            ?.takeIf(String::isNotBlank)
            ?.let(::File)
            ?.apply { mkdirs() }
        val outputFile = if (configuredDir != null) {
            File(configuredDir, filename)
        } else {
            temporaryFolder.newFile(filename)
        }
        FileOutputStream(outputFile).use { stream ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        val bytes = outputFile.length()
        assertTrue("Expected non-zero PNG for $mode", bytes > 0L)
        println(
            "ROBOLECTRIC_SCREENSHOT file=${outputFile.absolutePath} mode=${mode.name} " +
                "width=${bitmap.width} height=${bitmap.height} bytes=$bytes",
        )
    }

    private fun sampleMarketplaceState() = ExtensionStoreRegistryState(
        stores = listOf(
            ExtensionStoreRecord(
                indexUrl = "https://example.org/index.json",
                pinned = true,
                index = VerifiedExtensionStoreIndex(
                    storeId = "example.store",
                    displayName = "Example store",
                    websiteUrl = "https://example.org",
                    sequence = 1,
                    generatedAt = Instant.parse("2026-11-01T12:00:00Z"),
                    publicKeySha256 = "ab".repeat(32),
                    signedPayloadSha256 = "ef".repeat(32),
                    releases = listOf(
                        sampleRelease(ExtensionReleaseKind.SOURCE, "arxiv", "arXiv"),
                        sampleRelease(ExtensionReleaseKind.THEME, "sepia", "Sepia"),
                    ),
                ),
            ),
        ),
    )

    private fun sampleRelease(kind: ExtensionReleaseKind, id: String, name: String) = VerifiedExtensionRelease(
        kind = kind,
        packageName = "dev.example.$id",
        serviceClassName = "dev.example.$id.Service",
        displayName = name,
        versionCode = 2,
        minimumVersionCode = 1,
        versionName = "1.1.0",
        signerSha256 = "cd".repeat(32),
        minimumHostApi = 2,
        maximumHostApi = 2,
        installUrl = "https://example.org/$id.apk",
        apkSha256 = "01".repeat(32),
        apkSizeBytes = 1_024,
        license = "Apache-2.0",
        privacyUrl = null,
    )

    private fun sampleLibraryState(layout: LibraryLayout): LibraryUiState = LibraryUiState(
        papers = LoadState.Ready(samplePapers()),
        collections = LoadState.Ready(
            listOf(
                PaperCollectionUi(1L, "Transformers"),
                PaperCollectionUi(2L, "Core Reading"),
                PaperCollectionUi(3L, "Optimization"),
            ),
        ),
        layout = layout,
    )

    private fun samplePapers(): List<PaperUi> = listOf(
        PaperUi(
            id = "work-1",
            title = "Attention Is All You Need",
            authors = listOf("Ashish Vaswani", "Noam Shazeer", "Niki Parmar"),
            savedAt = Instant.parse("2026-11-01T12:00:00Z"),
            updatedAt = Instant.parse("2026-11-01T12:00:00Z"),
            publishedDate = LocalDate.of(2017, 6, 12),
            publicationYear = 2017,
            sources = listOf("arxiv"),
            primaryIdentifier = PaperIdentifier(IdentifierType.ARXIV, "1706.03762v7"),
            identifiers = listOf(
                PaperIdentifier(IdentifierType.ARXIV, "1706.03762v7"),
                PaperIdentifier(IdentifierType.DOI, "10.48550/arXiv.1706.03762"),
            ),
            abstractText = "The dominant sequence transduction models are based on complex recurrent or convolutional neural networks that include an encoder and a decoder.",
            progress = 0.45f,
            status = ReadingStatus.READING,
            annotationCount = 3,
            subjects = listOf("cs.CL", "cs.LG"),
            manifestations = listOf(
                ManifestationUi(
                    id = "m-1",
                    type = ManifestationType.PREPRINT,
                    source = "arxiv",
                    version = "v7",
                    publishedDate = LocalDate.of(2017, 6, 12),
                    landingPageUrl = "https://arxiv.org/abs/1706.03762v7",
                    pdfUrl = "https://arxiv.org/pdf/1706.03762v7",
                    license = null,
                    localCopy = LocalCopyUi("a".repeat(64), 2_215_144L, Instant.parse("2026-11-01T12:05:00Z")),
                ),
            ),
        ),
        PaperUi(
            id = "work-2",
            title = "Deep Residual Learning for Image Recognition",
            authors = listOf("Kaiming He", "Xiangyu Zhang"),
            savedAt = Instant.parse("2026-11-02T12:00:00Z"),
            updatedAt = Instant.parse("2026-11-02T12:00:00Z"),
            publishedDate = LocalDate.of(2015, 12, 10),
            publicationYear = 2015,
            sources = listOf("arxiv"),
            primaryIdentifier = PaperIdentifier(IdentifierType.ARXIV, "1512.03385v1"),
            identifiers = listOf(PaperIdentifier(IdentifierType.ARXIV, "1512.03385v1")),
            abstractText = null,
            progress = 0f,
            status = ReadingStatus.UNREAD,
            subjects = listOf("cs.CV"),
            manifestations = emptyList(),
        ),
        PaperUi(
            id = "work-3",
            title = "Neural Ordinary Differential Equations",
            authors = listOf("Ricky T. Q. Chen"),
            savedAt = Instant.parse("2026-10-15T12:00:00Z"),
            updatedAt = Instant.parse("2026-10-15T12:00:00Z"),
            publishedDate = LocalDate.of(2018, 6, 19),
            publicationYear = 2018,
            sources = listOf("semanticscholar", "arxiv"),
            primaryIdentifier = PaperIdentifier(IdentifierType.ARXIV, "1806.07366"),
            identifiers = listOf(PaperIdentifier(IdentifierType.ARXIV, "1806.07366")),
            abstractText = null,
            progress = 1f,
            status = ReadingStatus.FINISHED,
            annotationCount = 1,
            subjects = listOf("cs.LG"),
            manifestations = emptyList(),
        ),
    )

    private fun sampleSearchState(): SearchUiState = SearchUiState(
        submittedQuery = "low-rank adaptation",
        providerCount = 2,
        providerIds = setOf("semanticscholar", "arxiv"),
        providerStates = listOf(
            ProviderSearchUiState("semanticscholar", "Semantic Scholar", ProviderSearchStatus.READY, resultCount = 12),
            ProviderSearchUiState("arxiv", "arXiv", ProviderSearchStatus.READY, resultCount = 8),
        ),
        results = listOf(
            SearchPaperUi(
                key = "k-1",
                title = "LoRA: Low-Rank Adaptation of Large Language Models",
                authors = listOf("Edward J. Hu", "Yelong Shen", "Phillip Wallis"),
                publishedDate = LocalDate.of(2021, 6, 17),
                sources = listOf("arxiv", "semanticscholar"),
                primaryIdentifier = PaperIdentifier(IdentifierType.ARXIV, "2106.09685v2"),
                identifiers = listOf(PaperIdentifier(IdentifierType.ARXIV, "2106.09685v2")),
                abstractText = "We propose Low-Rank Adaptation, or LoRA, which freezes pretrained model weights and injects trainable rank decomposition matrices.",
                subjects = listOf("cs.CL"),
                manifestations = listOf(
                    SearchManifestationUi(
                        source = "arxiv",
                        sourceDisplayName = "arXiv",
                        type = ManifestationType.PREPRINT,
                        version = "v2",
                        publishedDate = LocalDate.of(2021, 6, 17),
                        landingPageUrl = "https://arxiv.org/abs/2106.09685v2",
                        pdfUrl = "https://arxiv.org/pdf/2106.09685v2",
                        license = "CC BY 4.0",
                    ),
                ),
                citationMetrics = SearchCitationMetricsUi(8900, "Semantic Scholar", Instant.parse("2026-11-01T12:00:00Z")),
                records = emptyList(),
                publicationYear = 2021,
            ),
            SearchPaperUi(
                key = "k-2",
                title = "QLoRA: Efficient Finetuning of Quantized LLMs",
                authors = listOf("Tim Dettmers", "Artidoro Pagnoni"),
                publishedDate = LocalDate.of(2023, 5, 23),
                sources = listOf("arxiv"),
                primaryIdentifier = PaperIdentifier(IdentifierType.ARXIV, "2305.14314v1"),
                identifiers = listOf(PaperIdentifier(IdentifierType.ARXIV, "2305.14314v1")),
                abstractText = "QLoRA reduces memory usage enough to finetune a 65B parameter model on a single 48GB GPU.",
                subjects = listOf("cs.LG"),
                manifestations = emptyList(),
                citationMetrics = null,
                records = emptyList(),
                publicationYear = 2023,
            ),
        ),
        savedWorkIds = mapOf("k-1" to "work-lora"),
    )
}
