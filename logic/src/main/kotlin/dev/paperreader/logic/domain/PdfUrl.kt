package dev.paperreader.logic.domain

import java.net.URI
import java.util.Locale

fun String?.isSafeHttpsPdfUrl(): Boolean {
    if (this == null) return false
    return runCatching {
        val uri = URI(this)
        uri.scheme?.lowercase(Locale.ROOT) == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)
}
