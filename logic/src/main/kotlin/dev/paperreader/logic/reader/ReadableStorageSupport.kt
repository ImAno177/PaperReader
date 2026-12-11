package dev.paperreader.logic.reader

import java.util.Locale

internal fun String.normalizedMediaType(): String = substringBefore(';').trim().lowercase(Locale.ROOT)
