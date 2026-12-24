package dev.paperreader.app.ui

import dev.paperreader.app.ui.state.LoadState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.LibraryLayout
import dev.paperreader.app.ui.model.LibrarySortOrder
import dev.paperreader.app.ui.model.LibraryStatusFilter
import dev.paperreader.app.ui.screen.LibraryUiState
import dev.paperreader.app.ui.screen.LibraryAction
import dev.paperreader.app.ui.screen.LibraryScreen
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.domain.ReadingStatus
import java.time.Instant
import java.time.LocalDate
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryScreenTest {
    @get:Rule(order = Int.MIN_VALUE)
    val detectLeaks = DetectLeaksAfterTestSuccess()

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun savedPaperSearchFiltersRealPresentationFields() {
        composeRule.enableAccessibilityChecks()
        var query by mutableStateOf("")
        val papers = listOf(
            paper("attention", "Attention Is All You Need", listOf("Ashish Vaswani")),
            paper("engine", "Analytical Engine", listOf("Ada Lovelace")),
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(
                    state = LibraryUiState(papers = LoadState.Ready(papers), query = query),
                    onAction = {
                        if (it is LibraryAction.SetQuery) query = it.query
                        if (it == LibraryAction.ClearFilters) query = ""
                    },
                    onOpenPaper = {},
                    onDiscover = {},
                    onImportPdf = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Search saved papers").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("Lovelace")

        composeRule.onNodeWithText("Analytical Engine").assertExists()
        composeRule.onNodeWithText("Attention Is All You Need").assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextInput(" missing")
        composeRule.onNodeWithText("Reset filters").performClick()
        composeRule.onNodeWithText("Attention Is All You Need").assertExists()
    }

    @Test
    fun largeLibraryRestoresBrowsingPositionOnlyAfterLastFilterClears() {
        val papers = List(150) { index ->
            val title = "Paper " + index.toString().padStart(3, '0')
            val status = if (index < 2) ReadingStatus.READING else ReadingStatus.UNREAD
            paper(index.toString(), title, emptyList()).copy(status = status)
        }
        var state by mutableStateOf(
            LibraryUiState(papers = LoadState.Ready(papers), collections = LoadState.Ready(emptyList())),
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(state = state, onAction = {}, onOpenPaper = {}, onDiscover = {}, onImportPdf = {})
            }
        }
        fun awaitText(text: String) {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        }

        awaitText("Papers")
        composeRule.onNode(
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
        ).performScrollToIndex(101)
        composeRule.onNodeWithText("Paper 100").assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(query = "Paper 001") }
        awaitText("1 of 150")
        composeRule.runOnIdle { state = state.copy(query = "") }
        composeRule.onNodeWithText("Paper 100").assertIsDisplayed()

        composeRule.runOnIdle { state = state.copy(query = "Paper 001", statusFilter = LibraryStatusFilter.READING) }
        awaitText("1 of 150")
        composeRule.runOnIdle { state = state.copy(query = "") }
        awaitText("2 of 150")
        composeRule.onNodeWithText("Paper 000").assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(statusFilter = LibraryStatusFilter.ALL) }
        composeRule.onNodeWithText("Paper 100").assertIsDisplayed()
    }

    @Test
    fun changingSortShowsTheNewFirstPaperInListAndGrid() {
        val papers = List(150) { index ->
            val title = "Paper " + index.toString().padStart(3, '0')
            paper(index.toString(), title, emptyList()).copy(savedAt = Instant.ofEpochSecond(index.toLong()))
        }
        var state by mutableStateOf(
            LibraryUiState(
                papers = LoadState.Ready(papers),
                collections = LoadState.Ready(emptyList()),
                sortOrder = LibrarySortOrder.RECENTLY_SAVED,
            ),
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(state = state, onAction = {}, onOpenPaper = {}, onDiscover = {}, onImportPdf = {})
            }
        }
        val scrollable = hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        fun awaitDisplayed(text: String) {
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText(text).assertIsDisplayed()
        }

        awaitDisplayed("Paper 149")
        composeRule.onNode(scrollable).performScrollToIndex(101)
        composeRule.onNodeWithText("Paper 000").assertDoesNotExist()
        composeRule.runOnIdle { state = state.copy(sortOrder = LibrarySortOrder.TITLE) }
        awaitDisplayed("Paper 000")

        composeRule.runOnIdle { state = state.copy(layout = LibraryLayout.GRID) }
        composeRule.onNode(scrollable).performScrollToIndex(101)
        composeRule.onNodeWithText("Paper 149").assertDoesNotExist()
        composeRule.runOnIdle { state = state.copy(sortOrder = LibrarySortOrder.RECENTLY_SAVED) }
        awaitDisplayed("Paper 149")
    }

    @Test
    fun collectionChipFiltersByPersistedAssignment() {
        composeRule.enableAccessibilityChecks()
        var selectedCollectionId by mutableStateOf<Long?>(null)
        val papers = listOf(
            paper("assigned", "Assigned paper", emptyList()).copy(collectionIds = setOf(5L)),
            paper("outside", "Outside paper", emptyList()),
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(
                    state = LibraryUiState(
                        papers = LoadState.Ready(papers),
                        collections = LoadState.Ready(listOf(PaperCollectionUi(5L, "Methods"))),
                        selectedCollectionId = selectedCollectionId,
                    ),
                    onAction = { if (it is LibraryAction.SetCollection) selectedCollectionId = it.id },
                    onOpenPaper = {},
                    onDiscover = {},
                    onImportPdf = {},
                )
            }
        }

        composeRule.onNodeWithText("Methods").performClick()

        composeRule.onNodeWithText("Assigned paper").assertExists()
        composeRule.onNodeWithText("Outside paper").assertDoesNotExist()
    }

    @Test
    fun layoutToggleRequestsTheOppositePersistedLayout() {
        var requested: LibraryLayout? = null
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(
                    state = LibraryUiState(papers = LoadState.Ready(listOf(paper("paper", "Paper", emptyList())))),
                    onAction = { if (it is LibraryAction.SetLayout) requested = it.layout },
                    onOpenPaper = {},
                    onDiscover = {},
                    onImportPdf = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Show grid").performClick()
        composeRule.runOnIdle { assertEquals(LibraryLayout.GRID, requested) }
    }

    @Test
    fun listHeaderShowsThePapersTitleAndCount() {
        composeRule.enableAccessibilityChecks()
        val papers = listOf(paper("engine", "Analytical Engine", listOf("Ada Lovelace")))
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(
                    state = LibraryUiState(papers = LoadState.Ready(papers)),
                    onAction = {},
                    onOpenPaper = {},
                    onDiscover = {},
                    onImportPdf = {},
                )
            }
        }

        composeRule.onNodeWithText("Papers").assertIsDisplayed()
        composeRule.onNodeWithText("1 saved paper").assertIsDisplayed()
    }

    @Test
    fun gridCardKeepsTheCompleteColonSeparatedTitle() {
        val title = "CGP-Tuning: Structure-aware optimization"
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(
                    state = LibraryUiState(
                        papers = LoadState.Ready(listOf(paper("paper", title, emptyList()))),
                        layout = LibraryLayout.GRID,
                    ),
                    onAction = {},
                    onOpenPaper = {},
                    onDiscover = {},
                    onImportPdf = {},
                )
            }
        }

        composeRule.onNodeWithText(title).assertExists()
    }

    @Test
    fun continueReadingResumesTheLatestPaperAndHidesWhileFiltering() {
        val inProgress = paper("reading", "Reading paper", emptyList()).copy(
            status = ReadingStatus.READING,
            progress = 0.3f,
            lastReadAt = Instant.parse("2026-02-03T00:00:00Z"),
        )
        val papers = listOf(paper("other", "Other paper", emptyList()), inProgress)
        var state by mutableStateOf(LibraryUiState(papers = LoadState.Ready(papers)))
        val read = mutableListOf<String>()
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(state = state, onAction = {}, onOpenPaper = {}, onDiscover = {}, onImportPdf = {}, onReadPaper = { read += it.id })
            }
        }

        composeRule.onNodeWithText("Continue reading").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(listOf("reading"), read) }
        composeRule.runOnIdle { state = state.copy(query = "Other") }
        composeRule.onAllNodesWithText("Continue reading").assertCountEquals(0)
    }

    @Test
    fun tappingAPaperReadsItAndDetailsStayOneTapAway() {
        var read = 0
        val opened = mutableListOf<String>()
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(
                    state = LibraryUiState(papers = LoadState.Ready(listOf(paper("paper", "Paper", emptyList())))),
                    onAction = {},
                    onOpenPaper = { opened += it },
                    onDiscover = {},
                    onImportPdf = {},
                    onReadPaper = { read += 1 },
                )
            }
        }

        composeRule.onNodeWithText("Paper").performClick()
        composeRule.runOnIdle { assertEquals(1, read); assertTrue(opened.isEmpty()) }
        composeRule.onNodeWithContentDescription("Paper details").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.runOnIdle { assertEquals(listOf("paper"), opened); assertEquals(1, read) }
        composeRule.onNodeWithText("Paper").performTouchInput { longClick() }
        composeRule.runOnIdle { assertEquals(listOf("paper", "paper"), opened); assertEquals(1, read) }
    }

    @Test
    fun emptyLibraryKeepsTheMessageActionableWithoutAContentCard() {
        var discover = false
        var importPdf = false
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                LibraryScreen(
                    state = LibraryUiState(papers = LoadState.Ready(emptyList())),
                    onAction = {},
                    onOpenPaper = {},
                    onDiscover = { discover = true },
                    onImportPdf = { importPdf = true },
                )
            }
        }

        composeRule.onNodeWithText("Your library is empty").assertExists()
        composeRule.onNodeWithText("Search for a paper or import a PDF.").assertExists()
        composeRule.onNodeWithText("Import PDF").performClick()
        composeRule.runOnIdle { assertTrue(importPdf) }
        composeRule.onNodeWithText("Find a paper").performClick()
        composeRule.runOnIdle { assertTrue(discover) }
    }

    private fun paper(id: String, title: String, authors: List<String>) = PaperUi(
        id = id,
        title = title,
        authors = authors,
        savedAt = Instant.parse("2026-08-11T00:00:00Z"),
        updatedAt = Instant.parse("2026-08-11T00:00:00Z"),
        publishedDate = LocalDate.of(2026, 8, 11),
        sources = listOf("arxiv"),
        primaryIdentifier = null,
        identifiers = emptyList(),
        abstractText = null,
        progress = 0f,
        status = ReadingStatus.UNREAD,
        subjects = emptyList(),
        manifestations = emptyList(),
    )
}
