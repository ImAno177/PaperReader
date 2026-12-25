package dev.paperreader.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.paperreader.app.ui.model.MetadataBackupSummaryUi
import dev.paperreader.app.ui.model.MetadataBackupUiState
import dev.paperreader.app.ui.model.MetadataRestorePreviewUi
import dev.paperreader.app.ui.model.MetadataRestoreIssueUi
import dev.paperreader.app.ui.model.MetadataRestoreReportUi
import dev.paperreader.app.ui.screen.DataBackupScreen
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperThemePreset
import java.time.Instant
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MetadataBackupScreenTest {
    @get:Rule(order = Int.MIN_VALUE)
    val detectLeaks = DetectLeaksAfterTestSuccess()

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun metadataBackupActionsAreExplicitAndDoNotClaimPdfCoverage() {
        composeRule.enableAccessibilityChecks()
        var exportRequested = false
        var importRequested = false
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                DataBackupScreen(
                    state = MetadataBackupUiState.Idle,
                    onRequestExport = { exportRequested = true },
                    onRequestImport = { importRequested = true },
                    onConfirmRestore = {},
                    onDismissState = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Create backup"))
        composeRule.onNodeWithText("Create backup").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Restore from backup").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithText(
            "PDFs, downloads, caches, extensions, and credentials stay on this device.",
            substring = true,
        ).assertExists()

        composeRule.runOnIdle {
            assertTrue(exportRequested)
            assertTrue(importRequested)
        }
    }

    @Test
    fun restoreRequiresReviewAndExplicitConfirmation() {
        var restoreConfirmed = false
        val preview = MetadataRestorePreviewUi(
            createdAt = Instant.parse("2026-08-12T00:00:00Z"),
            summary = summary(),
            newWorks = 2,
            mergedWorks = 1,
            skippedWorks = 1,
            conflicts = listOf(MetadataRestoreIssueUi("alias_conflict", "w-conflict")),
            missingProviders = listOf("community.example"),
            dormantReadingStates = 1,
            dormantBookmarks = 1,
            dormantAnnotations = 0,
            skippedRecords = 2,
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                DataBackupScreen(
                    state = MetadataBackupUiState.Preview(preview),
                    onRequestExport = {},
                    onRequestImport = {},
                    onConfirmRestore = { restoreConfirmed = true },
                    onDismissState = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Restore this metadata backup?").assertIsDisplayed()
        composeRule.onNodeWithText("local PDFs and downloads stay unchanged.", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Restore").performClick()

        composeRule.runOnIdle { assertTrue(restoreConfirmed) }
    }

    @Test
    fun backupActionsAreLockedWhileAnArchiveIsBeingWritten() {
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                DataBackupScreen(
                    state = MetadataBackupUiState.Exporting,
                    onRequestExport = {},
                    onRequestImport = {},
                    onConfirmRestore = {},
                    onDismissState = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Create backup"))
        composeRule.onNodeWithText("Create backup").assertIsNotEnabled()
        composeRule.onNodeWithText("Restore from backup").assertIsNotEnabled()
    }

    @Test
    fun completionStatusReportsSavedSearchCoverage() {
        val report = MetadataRestoreReportUi(
            summary = summary(),
            appliedWorks = 3,
            skippedWorks = 1,
            appliedBookmarks = 1,
            appliedAnnotations = 0,
            skippedRecords = 2,
            appliedSavedSearches = 2,
            appliedSavedSearchHits = 4,
            skippedTags = 2,
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                DataBackupScreen(
                    state = MetadataBackupUiState.Restored(report),
                    onRequestExport = {},
                    onRequestImport = {},
                    onConfirmRestore = {},
                    onDismissState = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("saved searches 2 · saved-search results 4", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("2 tags were not added", substring = true).assertIsDisplayed()
    }

    @Test
    fun restorePreviewReportsEverySectionAndMakesTruncationExplicit() {
        val preview = MetadataRestorePreviewUi(
            createdAt = Instant.parse("2026-08-12T00:00:00Z"),
            summary = summary(),
            newWorks = 2,
            mergedWorks = 0,
            skippedWorks = 1,
            conflicts = (1..5).map { index ->
                MetadataRestoreIssueUi("annotation_conflict", "annotation-$index")
            },
            missingProviders = (1..5).map { "provider-$it" },
            dormantReadingStates = 1,
            dormantBookmarks = 1,
            dormantAnnotations = 1,
            skippedRecords = 4,
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                DataBackupScreen(
                    state = MetadataBackupUiState.Preview(preview),
                    onRequestExport = {},
                    onRequestImport = {},
                    onConfirmRestore = {},
                    onDismissState = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("3 papers · 3 versions · 1 collection", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("2 reading states · 2 history entries", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("2 saved searches · 4 saved-search results", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("skipped papers 1 · skipped related records 4", substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("5 unavailable providers", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Show more details").performClick()
        composeRule.onNodeWithText("provider-5", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("annotation-5", substring = true).assertIsDisplayed()
    }

    @Test
    fun aNewRestorePreviewStartsWithDetailsCollapsed() {
        fun preview(createdAt: Instant) = MetadataRestorePreviewUi(
            createdAt = createdAt,
            summary = summary(),
            newWorks = 2,
            mergedWorks = 0,
            skippedWorks = 1,
            conflicts = (1..5).map { MetadataRestoreIssueUi("annotation_conflict", "annotation-$it") },
            missingProviders = (1..5).map { "provider-$it" },
            dormantReadingStates = 0,
            dormantBookmarks = 0,
            dormantAnnotations = 0,
            skippedRecords = 1,
        )
        var state by mutableStateOf<MetadataBackupUiState>(
            MetadataBackupUiState.Preview(preview(Instant.parse("2026-08-12T00:00:00Z"))),
        )
        composeRule.setContent {
            PaperReaderTheme(PaperThemePreset.NEOBRUTALISM) {
                DataBackupScreen(
                    state = state,
                    onRequestExport = {},
                    onRequestImport = {},
                    onConfirmRestore = {},
                    onDismissState = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Show more details").performClick()
        composeRule.onNodeWithText("provider-5", substring = true).assertIsDisplayed()
        composeRule.runOnIdle {
            state = MetadataBackupUiState.Preview(preview(Instant.parse("2026-08-13T00:00:00Z")))
        }

        composeRule.onNodeWithText("Show more details").assertIsDisplayed()
        composeRule.onNodeWithText("provider-5", substring = true).assertDoesNotExist()
    }

    private fun summary() = MetadataBackupSummaryUi(
        works = 3,
        collections = 1,
        manifestations = 3,
        readingStates = 2,
        bookmarks = 1,
        annotations = 0,
        historyEntries = 2,
        savedSearches = 2,
        savedSearchHits = 4,
    )
}
