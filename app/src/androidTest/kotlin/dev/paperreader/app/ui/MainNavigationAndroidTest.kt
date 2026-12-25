package dev.paperreader.app.ui

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.app.MainActivity
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainNavigationAndroidTest {
    @get:Rule(order = Int.MIN_VALUE)
    val detectLeaks = DetectLeaksAfterTestSuccess()

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun everyPrimaryDestinationRemainsReachableAcrossRepeatedTabPermutations() {
        waitForScreenTitle("Library")

        composeRule.onNodeWithText("More").performClick()
        waitForScreenTitle("More")
        composeRule.onNodeWithText("Library").performClick()
        waitForScreenTitle("Library")

        val destinations = listOf(
            "library" to "Library",
            "discover" to "Search",
            "updates" to "Updates",
            "history" to "History",
            "more" to "More",
        )

        destinations.forEach { outerDestination ->
            navigateToPrimaryDestination(outerDestination)
            destinations.forEach(::navigateToPrimaryDestination)
        }
    }

    @Test
    fun switchingRootTabsReplacesTheScreenWithinAFewFrames() {
        waitForScreenTitle("Library")
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.onNodeWithTag("${PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX}history").performClick()
            repeat(5) { composeRule.mainClock.advanceTimeByFrame() }

            assertEquals(1, composeRule.onAllNodesWithText("Library").fetchSemanticsNodes().size)
            assertEquals(2, composeRule.onAllNodesWithText("History").fetchSemanticsNodes().size)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun everyMoreBranchHidesPrimaryNavigationAndReturnsToTheHub() {
        waitForScreenTitle("Library")
        composeRule.onNodeWithText("More").performClick()
        waitForScreenTitle("More")
        waitForPrimaryNavigation(visible = true)
        composeRule.onNode(hasText("More") and hasClickAction()).assertIsSelected()

        listOf(
            "Appearance",
            "Collections",
            "Import PDF",
            "Background updates",
            "Backup",
            "Sources",
            "Marketplace",
        ).forEach { branch ->
            composeRule
                .onNode(hasScrollToIndexAction())
                .performScrollToNode(hasText(branch))
            composeRule.onNodeWithText(branch).performClick()
            waitForPrimaryNavigation(visible = false)
            composeRule.onNodeWithText(branch).assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Back").performClick()
            waitForScreenTitle("More")
            waitForPrimaryNavigation(visible = true)
            composeRule.onNode(hasText("More") and hasClickAction()).assertIsSelected()
        }
    }

    @Test
    fun rootTabsRestoreSearchQueryAndMoreScrollPosition() {
        waitForScreenTitle("Library")
        navigateToPrimaryDestination("discover" to "Search")

        val query = "navigation state check"
        composeRule.onNode(hasSetTextAction()).performTextInput(query)

        navigateToPrimaryDestination("more" to "More")
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("About"))

        navigateToPrimaryDestination("discover" to "Search")
        composeRule.onNodeWithText(query).assertIsDisplayed()

        navigateToPrimaryDestination("more" to "More")
        composeRule.onNodeWithText("About").assertIsDisplayed()
    }

    @Test
    fun bottomNavigationKeepsTheVisualTileInsideItsLargerTouchTarget() {
        waitForScreenTitle("Library")

        val hitBounds = composeRule
            .onAllNodesWithTag("${PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX}library", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .single()
            .boundsInRoot
        val visualBounds = composeRule
            .onAllNodesWithTag("${PRIMARY_NAVIGATION_ITEM_VISUAL_TEST_TAG_PREFIX}library", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .single()
            .boundsInRoot

        assertTrue(visualBounds.left > hitBounds.left)
        assertTrue(visualBounds.right < hitBounds.right)
        assertTrue(hitBounds.width > visualBounds.width)
        assertTrue(hitBounds.height > visualBounds.height)
    }

    @Test
    fun navigationRailStaysNarrowOnWideLayouts() {
        composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(PRIMARY_NAVIGATION_TEST_TAG)
                .fetchSemanticsNodes()
                .singleOrNull()
                ?.boundsInRoot
                ?.let { bounds -> bounds.height > bounds.width } == true
        }

        val railBounds = composeRule.onAllNodesWithTag(PRIMARY_NAVIGATION_TEST_TAG)
            .fetchSemanticsNodes()
            .single()
            .boundsInRoot
        val itemBounds = composeRule
            .onAllNodesWithTag("${PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX}library", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .single()
            .boundsInRoot

        assertTrue(railBounds.height > railBounds.width)
        assertTrue(itemBounds.width <= railBounds.width)
        assertTrue(itemBounds.width < railBounds.height)
        listOf("library", "discover", "updates", "history", "more").forEach { route ->
            val item = composeRule
                .onNodeWithTag("$PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX$route")
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
            assertTrue("$route starts outside the rail", item.top >= railBounds.top)
            assertTrue("$route ends outside the rail", item.bottom <= railBounds.bottom)
        }
    }

    private fun waitForScreenTitle(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size >= 2
        }
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun navigateToPrimaryDestination(destination: Pair<String, String>) {
        val (route, title) = destination
        composeRule
            .onNodeWithTag("$PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX$route")
            .performClick()
        if (route == "discover") {
            waitForText(title)
        } else {
            waitForScreenTitle(title)
        }
        composeRule
            .onNodeWithTag("$PRIMARY_NAVIGATION_ITEM_HIT_TEST_TAG_PREFIX$route")
            .assertIsSelected()
    }

    private fun waitForPrimaryNavigation(visible: Boolean) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag(PRIMARY_NAVIGATION_TEST_TAG)
                .fetchSemanticsNodes()
                .isNotEmpty() == visible
        }
    }
}
