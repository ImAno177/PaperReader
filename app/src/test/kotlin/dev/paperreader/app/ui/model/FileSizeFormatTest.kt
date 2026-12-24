package dev.paperreader.app.ui.model

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FileSizeFormatTest {
    @Test
    fun `formatFileSize renders bytes, kilobytes, and megabytes consistently`() {
        assertEquals("0 B", formatFileSize(0L, Locale.US))
        assertEquals("512 B", formatFileSize(512L, Locale.US))
        assertEquals("1023 B", formatFileSize(1023L, Locale.US))
        assertEquals("1.0 KB", formatFileSize(1024L, Locale.US))
        assertEquals("2.5 KB", formatFileSize(2560L, Locale.US))
        assertEquals("1.0 MB", formatFileSize(1024L * 1024L, Locale.US))
        assertEquals("3.5 MB", formatFileSize((3.5 * 1024.0 * 1024.0).toLong(), Locale.US))
    }
}
