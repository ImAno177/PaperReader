package dev.paperreader.app.reader

import android.app.Application
import android.net.Uri
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import dev.paperreader.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfReaderContentsControllerTest {
    @Test
    fun contentsShowLoadingThenTheOutlineResultOnlyWhenFirstOpened() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_PaperReader_PdfReader) }
        controller.setup()
        val contents = PdfReaderContentsController(activity, Uri.parse("content://dev.paperreader.test/missing.pdf")) {}
        ShadowLooper.idleMainLooper()

        assertNull(ShadowDialog.getLatestDialog())

        contents.showContents()
        assertEquals(activity.getString(R.string.reader_contents_loading), latestMessage())

        awaitMessage(activity.getString(R.string.reader_contents_unreadable))
    }

    private fun awaitMessage(expected: String) {
        repeat(500) {
            ShadowLooper.idleMainLooper()
            if (latestMessage() == expected) return
            Thread.sleep(10)
        }
        assertEquals(expected, latestMessage())
    }

    private fun latestMessage(): String? =
        ShadowDialog.getLatestDialog()?.findViewById<TextView>(android.R.id.message)?.text?.toString()
}
