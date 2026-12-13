package dev.paperreader.app.ui.model

import java.util.Locale

internal fun formatFileSize(byteLength: Long): String = when {
    byteLength >= 1024L * 1024L -> String.format(Locale.ENGLISH, "%.1f MB", byteLength / (1024.0 * 1024.0))
    byteLength >= 1024L -> String.format(Locale.ENGLISH, "%.1f KB", byteLength / 1024.0)
    else -> "$byteLength B"
}
