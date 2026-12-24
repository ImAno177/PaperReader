package dev.paperreader.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.app.ui.model.TagSummaryUi
import dev.paperreader.app.ui.screen.TagsScreen
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.domain.PaperTag
import dev.paperreader.logic.domain.TagId
import dev.paperreader.logic.domain.repository.DeleteTagResult
import dev.paperreader.logic.domain.repository.RenameTagResult
import java.time.Instant
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TagsScreenTest {
    @get:Rule(order = Int.MIN_VALUE)
    val detectLeaks = DetectLeaksAfterTestSuccess()

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun renameAndDeleteRequireTheirDialogsAndReportTheChosenTag() {
        composeRule.enableAccessibilityChecks()
        val renamed = mutableListOf<Pair<Long, String>>()
        val deleted = mutableListOf<Long>()
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                TagsScreen(
                    tags = LoadState.Ready(listOf(TagSummaryUi(1L, "Methods", 2))),
                    onRenameTag = { id, name ->
                        renamed += id to name
                        RenameTagResult.Renamed(PaperTag(TagId(id), name, Instant.EPOCH))
                    },
                    onDeleteTag = { id ->
                        deleted += id
                        DeleteTagResult.Deleted
                    },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Methods").assertExists()
        composeRule.onNodeWithText("2 papers").assertExists()

        composeRule.onNodeWithContentDescription("Rename tag Methods").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Reviewed")
        composeRule.onNodeWithText("Save").performClick()
        composeRule.runOnIdle { assertEquals(listOf(1L to "Reviewed"), renamed) }

        composeRule.onNodeWithContentDescription("Delete tag Methods").performClick()
        composeRule.onNodeWithText("Delete tag?").assertExists()
        composeRule.runOnIdle { assertEquals(emptyList<Long>(), deleted) }
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.runOnIdle { assertEquals(listOf(1L), deleted) }
    }

    @Test
    fun emptyAndFailedStatesHaveExplicitCopy() {
        composeRule.enableAccessibilityChecks()
        var state by mutableStateOf<LoadState<List<TagSummaryUi>>>(LoadState.Loading)
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.WARM_PAPER) {
                TagsScreen(
                    tags = state,
                    onRenameTag = { _, _ -> RenameTagResult.NotFound },
                    onDeleteTag = { _ -> DeleteTagResult.NotFound },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Loading tags").assertExists()
        composeRule.runOnIdle { state = LoadState.Ready(emptyList()) }
        composeRule.onNodeWithText("No tags yet").assertExists()
        composeRule.runOnIdle { state = LoadState.Failed }
        composeRule.onNodeWithText("Tags unavailable").assertExists()
    }
}
