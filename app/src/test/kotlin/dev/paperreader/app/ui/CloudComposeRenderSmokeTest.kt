package dev.paperreader.app.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import dev.paperreader.app.ui.model.ManifestationUi
import dev.paperreader.app.ui.model.PaperCollectionUi
import dev.paperreader.app.ui.model.PaperUi
import dev.paperreader.app.ui.screen.LibraryScreen
import dev.paperreader.app.ui.screen.LibraryUiState
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperReaderTheme
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.domain.IdentifierType
import dev.paperreader.logic.domain.ManifestationType
import dev.paperreader.logic.domain.PaperIdentifier
import dev.paperreader.logic.domain.ReadingStatus
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CloudComposeRenderSmokeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun rendersLibraryScreenInLightAndDarkModesAndCapturesPng() {
        val state = LibraryUiState(
            papers = LoadState.Ready(
                listOf(
                    PaperUi(
                        id = "work-1",
                        title = "Attention Is All You Need",
                        authors = listOf("Ashish Vaswani", "Noam Shazeer"),
                        savedAt = Instant.parse("2026-11-01T12:00:00Z"),
                        updatedAt = Instant.parse("2026-11-01T12:00:00Z"),
                        publishedDate = LocalDate.of(2017, 6, 12),
                        publicationYear = 2017,
                        sources = listOf("arxiv"),
                        primaryIdentifier = PaperIdentifier(IdentifierType.ARXIV, "1706.03762v7"),
                        identifiers = listOf(PaperIdentifier(IdentifierType.ARXIV, "1706.03762v7")),
                        abstractText = "The dominant sequence transduction models are based on complex recurrent or convolutional neural networks.",
                        progress = 0.45f,
                        status = ReadingStatus.READING,
                        subjects = listOf("cs.CL"),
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
                                localCopy = null,
                            ),
                        ),
                    ),
                ),
            ),
            collections = LoadState.Ready(listOf(PaperCollectionUi(1L, "Transformers"))),
        )

        verifyCaptureForMode(state, PaperThemeMode.LIGHT, "library-light.png")
    }

    @Test
    fun rendersLibraryScreenInDarkModeAndCapturesPng() {
        val state = LibraryUiState(
            papers = LoadState.Ready(
                listOf(
                    PaperUi(
                        id = "work-2",
                        title = "Deep Residual Learning for Image Recognition",
                        authors = listOf("Kaiming He"),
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
                ),
            ),
            collections = LoadState.Ready(emptyList()),
        )

        verifyCaptureForMode(state, PaperThemeMode.DARK, "library-dark.png")
    }

    private fun verifyCaptureForMode(
        state: LibraryUiState,
        mode: PaperThemeMode,
        filename: String,
    ) {
        composeRule.setContent {
            PaperReaderTheme(
                preset = PaperThemePreset.NEOBRUTALISM,
                themeMode = mode,
            ) {
                LibraryScreen(
                    state = state,
                    onAction = {},
                    onOpenPaper = {},
                    onDiscover = {},
                )
            }
        }

        composeRule.waitForIdle()
        val firstPaperTitle = (state.papers as LoadState.Ready).value.first().title
        composeRule.onNodeWithText(firstPaperTitle).assertIsDisplayed()

        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        assertTrue(bitmap.width > 0)
        assertTrue(bitmap.height > 0)

        val outputFile = temporaryFolder.newFile(filename)
        FileOutputStream(outputFile).use { stream ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        val bytes = outputFile.length()
        assertTrue("Expected non-zero PNG for $mode", bytes > 0L)
        println("ROBOLECTRIC_SCREENSHOT mode=${mode.name} width=${bitmap.width} height=${bitmap.height} bytes=$bytes")
    }
}
