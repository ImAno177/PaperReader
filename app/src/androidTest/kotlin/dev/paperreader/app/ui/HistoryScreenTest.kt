package dev.paperreader.app.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performTextInput
import dev.paperreader.app.ui.state.LoadState
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.app.ui.model.ReadingHistoryUi
import dev.paperreader.app.ui.screen.HistoryScreen
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperThemePreset
import java.time.Duration
import java.time.Instant
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryScreenTest {
    @get:Rule(order = Int.MIN_VALUE)
    val detectLeaks = DetectLeaksAfterTestSuccess()

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun openAndRemoveAreSeparateActionsAndRemovalRequiresConfirmation() {
        composeRule.enableAccessibilityChecks()
        var openedId: String? = null
        var removedId: String? = null
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                HistoryScreen(
                    state = LoadState.Ready(listOf(historyEntry())),
                    onOpenPaper = { openedId = it },
                    onRemove = { removedId = it },
                )
            }
        }

        composeRule.onNodeWithText(PAPER_TITLE).performClick()
        composeRule.runOnIdle { assertEquals(WORK_ID, openedId) }

        composeRule.onNodeWithContentDescription("Remove $PAPER_TITLE from history").performClick()
        composeRule.onNodeWithText("Remove from reading history?").assertExists()
        composeRule.onNodeWithText(
            "Remove “$PAPER_TITLE” from History? The saved paper remains available in Library.",
        ).assertExists()
        composeRule.runOnIdle { assertNull(removedId) }

        composeRule.onNodeWithText("Remove").performClick()
        composeRule.runOnIdle { assertEquals(WORK_ID, removedId) }
    }

    @Test
    fun removingTheLastEntryWhileSearchingClosesSearchAndReleasesBack() {
        var history by mutableStateOf<LoadState<List<ReadingHistoryUi>>>(LoadState.Ready(listOf(historyEntry())))
        var outerBacks = 0
        lateinit var dispatcher: OnBackPressedDispatcher
        composeRule.setContent {
            dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            BackHandler { outerBacks++ }
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                HistoryScreen(state = history, onOpenPaper = {}, onRemove = {})
            }
        }

        composeRule.onNodeWithContentDescription("Search reading history").performClick()
        composeRule.onNodeWithText("Search by title").performTextInput("attention")
        composeRule.runOnIdle { history = LoadState.Ready(emptyList()) }
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(1, outerBacks) }

        composeRule.runOnIdle { history = LoadState.Ready(listOf(historyEntry())) }
        composeRule.onNodeWithText("Search by title").assertDoesNotExist()
        composeRule.onNodeWithText(PAPER_TITLE).assertExists()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(2, outerBacks) }
    }

    @Test
    fun backLeavesTheScreenWhileHistoryReloadsAndSearchReturnsAfterward() {
        var history by mutableStateOf<LoadState<List<ReadingHistoryUi>>>(LoadState.Ready(listOf(historyEntry())))
        var outerBacks = 0
        lateinit var dispatcher: OnBackPressedDispatcher
        composeRule.setContent {
            dispatcher = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            BackHandler { outerBacks++ }
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                HistoryScreen(state = history, onOpenPaper = {}, onRemove = {})
            }
        }

        composeRule.onNodeWithContentDescription("Search reading history").performClick()
        composeRule.onNodeWithText("Search by title").performTextInput("attention")
        composeRule.runOnIdle { history = LoadState.Loading }
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(1, outerBacks) }

        composeRule.runOnIdle { history = LoadState.Ready(listOf(historyEntry())) }
        composeRule.onNodeWithText("attention").assertExists()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(1, outerBacks) }
        composeRule.onNodeWithText("Search by title").assertDoesNotExist()
    }

    private fun historyEntry() = ReadingHistoryUi(
        workId = WORK_ID,
        title = PAPER_TITLE,
        lastReadAt = Instant.parse("2026-08-21T08:00:00Z"),
        totalReadDuration = Duration.ofMinutes(18),
        sessionCount = 2,
        progression = 0.42f,
    )

    private companion object {
        const val WORK_ID = "work-attention"
        const val PAPER_TITLE = "Attention Is All You Need"
    }
}
