package dev.paperreader.app.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.app.ui.model.toSearchPaperUi
import dev.paperreader.app.ui.screen.RelatedPapersAction
import dev.paperreader.app.ui.screen.RelatedPapersProblem
import dev.paperreader.app.ui.screen.RelatedPapersScreen
import dev.paperreader.app.ui.screen.RelatedPapersUiState
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.provider.PaperRelation
import dev.paperreader.logic.provider.RemotePaper
import dev.paperreader.logic.usecase.SearchResultCluster
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelatedPapersScreenTest {
    @get:Rule(order = Int.MIN_VALUE)
    val detectLeaks = DetectLeaksAfterTestSuccess()

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun listsRelatedPapersAndAsksForTheNextPage() {
        composeRule.enableAccessibilityChecks()
        val actions = mutableListOf<RelatedPapersAction>()
        val state = mutableStateOf(
            RelatedPapersUiState(
                relation = PaperRelation.CITATIONS,
                loading = false,
                results = listOf(result("c-1", "A citing paper")),
                providerName = "Semantic Scholar",
                canLoadMore = true,
            ),
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.WARM_PAPER) {
                RelatedPapersScreen(state = state.value, onAction = { actions += it }, onOpenPaper = {}, onBack = {})
            }
        }

        composeRule.onNodeWithText("Cited by").assertExists()
        composeRule.onNodeWithText("A citing paper").assertExists()
        composeRule.onNodeWithText("Load more").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(listOf(RelatedPapersAction.LoadMore), actions) }

        state.value = state.value.copy(canLoadMore = false)
        composeRule.onNodeWithText("From Semantic Scholar").performScrollTo().assertExists()
    }

    @Test
    fun explainsEmptyFailedAndUnresolvableStates() {
        val actions = mutableListOf<RelatedPapersAction>()
        val state = mutableStateOf(
            RelatedPapersUiState(PaperRelation.REFERENCES, loading = false, providerName = "Semantic Scholar"),
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                RelatedPapersScreen(state = state.value, onAction = { actions += it }, onOpenPaper = {}, onBack = {})
            }
        }

        composeRule.onNodeWithText("No references found").assertExists()
        state.value = state.value.copy(failure = ProviderFailureKind.RATE_LIMITED)
        composeRule.onNodeWithText("Semantic Scholar is busy.").assertExists()
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.runOnIdle { assertEquals(listOf(RelatedPapersAction.Retry), actions) }

        state.value = state.value.copy(failure = null, problem = RelatedPapersProblem.NO_IDENTIFIER)
        composeRule.onNodeWithText("This paper has no DOI, arXiv ID, PMID, or PMCID.").assertExists()
    }

    private fun result(id: String, title: String) =
        SearchResultCluster(listOf(RemotePaper("semanticscholar", id, title))).toSearchPaperUi()
}
