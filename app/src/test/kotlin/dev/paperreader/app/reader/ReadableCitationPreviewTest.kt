package dev.paperreader.app.reader

import android.app.Activity
import android.app.Application
import android.app.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import dev.paperreader.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReadableCitationPreviewTest {
    @Test
    fun `citation script reads only the verified bibliography entry`() {
        val script = readableCitationTextScript("bib.bib12")

        assertTrue(script.contains("document.getElementById('bib.bib12')"))
        assertTrue(script.contains("textContent"))
        assertTrue(script.contains("querySelectorAll('annotation, annotation-xml')"))
        assertFalse(script.contains("innerHTML"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `citation script rejects an anchor outside the bibliography`() {
        readableCitationTextScript("S3');alert(1);('")
    }

    @Test
    fun `script result becomes bounded plain text or nothing`() {
        assertEquals("Vaswani et al. Attention is all you need.", readableCitationTextFromScriptResult("\"Vaswani et al. Attention is all you need.\""))
        assertNull(readableCitationTextFromScriptResult(null))
        assertNull(readableCitationTextFromScriptResult("null"))
        assertNull(readableCitationTextFromScriptResult("\"   \""))
        assertNull(readableCitationTextFromScriptResult("42"))
        val clipped = readableCitationTextFromScriptResult("\"" + "a".repeat(4000) + "\"")
        assertEquals(1500, clipped?.length)
        assertTrue(clipped!!.endsWith("\u2026"))
        assertEquals("a".repeat(1500), readableCitationTextFromScriptResult("\"" + "a".repeat(1500) + "\""))
    }

    @Test
    fun `a reader dialog closes when its activity is destroyed`() {
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle get() = registry
        }
        owner.registry.currentState = Lifecycle.State.RESUMED
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialog = Dialog(activity).dismissOnDestroy(owner)
        dialog.show()
        assertTrue(dialog.isShowing)

        owner.registry.currentState = Lifecycle.State.DESTROYED

        assertFalse(dialog.isShowing)
    }

    @Test
    fun reopeningAndDismissingPreviewsReturnsTheLifecycleObserversToBaseline() {
        val owner = TestOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        val controller = Robolectric.buildActivity(Activity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_PaperReader_PdfReader) }
        controller.setup()
        val baseline = owner.registry.observerCount

        repeat(5) {
            val dialog = showReadableCitationPreview(activity, "Vaswani et al. Attention is all you need.") {}
                .dismissOnDestroy(owner)
            assertTrue(dialog.isShowing)
            dialog.dismiss()
            ShadowLooper.idleMainLooper()
        }

        assertEquals(baseline, owner.registry.observerCount)
    }

    private class TestOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle get() = registry
    }
}
