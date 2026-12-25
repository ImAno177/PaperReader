package dev.paperreader.app.reader

import android.app.Application
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import dev.paperreader.app.R
import dev.paperreader.app.ui.theme.PaperIconFamily
import dev.paperreader.app.ui.theme.PaperIconSet
import dev.paperreader.app.ui.theme.PaperThemeMode
import dev.paperreader.app.ui.theme.PaperThemePreset
import dev.paperreader.logic.domain.ManifestationId
import dev.paperreader.logic.domain.WorkId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfReaderBookmarkControllerTest {
    @Test
    fun bookmarkToggleStaysDisabledUntilTheArtifactIsVerified() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_PaperReader_PdfReader) }
        controller.setup()
        val toolbar = Toolbar(activity).apply { inflateMenu(R.menu.pdf_reader_actions) }
        val toggle = toolbar.menu.findItem(R.id.action_toggle_bookmark)
        var verified = false
        val bookmarks = PdfReaderBookmarkController(
            activity = activity,
            args = PdfReaderArgs(
                contentUri = Uri.parse("content://dev.paperreader.test/paper.pdf"),
                workId = WorkId("work-1"),
                manifestationId = ManifestationId("manifestation-1"),
                documentSha256 = "a".repeat(64),
                title = "Sample",
                themePreset = PaperThemePreset.WARM_PAPER,
                themeKey = "",
                themeMode = PaperThemeMode.SYSTEM,
            ),
            icons = PaperIconSet(PaperIconFamily.MATERIAL_SYMBOLS),
            toolbarProvider = { toolbar },
            documentLoaded = { true },
            writesAllowed = { verified },
            pageCount = { 3 },
            latestPosition = { ReaderPosition(pageIndex = 0, progression = 0.0) },
            onJumpToPage = {},
        )

        bookmarks.updateActions()
        assertFalse(toggle.isEnabled)

        verified = true
        bookmarks.updateActions()
        assertTrue(toggle.isEnabled)
    }
}
