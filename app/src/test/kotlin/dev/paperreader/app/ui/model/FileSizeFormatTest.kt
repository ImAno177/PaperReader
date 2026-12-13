package dev.paperreader.app.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FileSizeFormatTest {
    @Test
    fun `formatFileSize renders bytes, kilobytes, and megabytes consistently`() {
        assertEquals("0 B", formatFileSize(0L))
        assertEquals("512 B", formatFileSize(512L))
        assertEquals("1023 B", formatFileSize(1023L))
        assertEquals("1.0 KB", formatFileSize(1024L))
        assertEquals("2.5 KB", formatFileSize(2560L))
        assertEquals("1.0 MB", formatFileSize(1024L * 1024L))
        assertEquals("3.5 MB", formatFileSize((3.5 * 1024.0 * 1024.0).toLong()))
    }
}
