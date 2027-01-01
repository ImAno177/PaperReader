package dev.paperreader.logic.domain

import java.net.URI

fun String?.isSafeHttpsPdfUrl(): Boolean {
    val uri = this?.webUriOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null
}

fun String.safeWebUrlOrNull(): String? = takeIf { it.webUriOrNull() != null }

private fun String.webUriOrNull(): URI? {
    val uri = runCatching { URI(this) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank()) return null
    return uri.takeIf { it.port == -1 || it.port in 1..65_535 }
}
