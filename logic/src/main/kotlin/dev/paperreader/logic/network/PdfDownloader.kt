package dev.paperreader.logic.network

import dev.paperreader.logic.storage.EmptyStreamReadException
import dev.paperreader.logic.storage.STREAM_BUFFER_BYTES
import dev.paperreader.logic.storage.moveAtomically
import dev.paperreader.logic.storage.toLowerHex
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class DownloadedPdf(
    val path: Path,
    val sha256: String,
    val byteLength: Long,
)

sealed class PdfDownloadException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class RetryableHttp(val statusCode: Int, val retryAfterMillis: Long?) :
        PdfDownloadException("Retryable HTTP $statusCode")

    class Http(val statusCode: Int) : PdfDownloadException("HTTP $statusCode")
    class TooLarge(val maximumBytes: Long) : PdfDownloadException("PDF exceeds $maximumBytes bytes")
    class InvalidPdf : PdfDownloadException("Response is not a PDF file")
}

internal class PdfDownloader(
    private val client: OkHttpClient,
    private val userAgent: String,
    private val contactEmail: String?,
    private val maximumBytes: Long,
) {
    init {
        require(userAgent.isNotBlank())
        require(maximumBytes > 0)
    }

    suspend fun download(
        url: String,
        destinationDirectory: Path,
        onProgress: suspend (Double) -> Unit = {},
    ): DownloadedPdf = withContext(Dispatchers.IO) {
        Files.createDirectories(destinationDirectory)
        deleteStalePartials(destinationDirectory.toAbsolutePath().parent ?: destinationDirectory)
        val transfer = Transfer(url, destinationDirectory)
        try {
            val resumeFrom = transfer.resumableOffset(maximumBytes)
            val downloaded = fetch(transfer, resumeFrom, onProgress)
                ?: checkNotNull(fetch(transfer, 0L, onProgress))
            Files.deleteIfExists(transfer.sidecar)
            downloaded
        } catch (error: Throwable) {
            transfer.keepOrDiscard(error)
            throw error
        }
    }

    suspend fun discardPartialDownloads(directory: Path): Unit = withContext(Dispatchers.IO) {
        if (!Files.isDirectory(directory)) return@withContext
        Files.list(directory).use { entries ->
            entries.filter { it.fileName.toString().startsWith(PARTIAL_PREFIX) }
                .forEach { entry -> runCatching { Files.deleteIfExists(entry) } }
        }
    }

    private suspend fun fetch(
        transfer: Transfer,
        offset: Long,
        onProgress: suspend (Double) -> Unit,
    ): DownloadedPdf? {
        val request = Request.Builder()
            .url(transfer.url)
            .header("Accept", "application/pdf")
            .header("User-Agent", userAgent)
            .apply {
                if (!contactEmail.isNullOrBlank()) header("From", contactEmail)
                if (offset > 0) {
                    header("Range", "bytes=$offset-")
                    header("If-Range", checkNotNull(transfer.validator))
                }
            }
            .build()
        return client.newCall(request).awaitResponse().use { response ->
            when {
                response.code == 429 -> throw PdfDownloadException.RetryableHttp(
                    statusCode = response.code,
                    retryAfterMillis = response.header("Retry-After")?.let(::parseRetryAfter),
                )

                response.code in setOf(408, 425) || response.code in 500..599 -> {
                    throw PdfDownloadException.RetryableHttp(response.code, null)
                }

                offset > 0 && response.code == 416 -> return@use null
                !response.isSuccessful -> throw PdfDownloadException.Http(response.code)
            }

            val range = if (response.code == 206) response.contentRange() else null
            val start = when {
                response.code != 206 -> 0L
                offset == 0L -> throw PdfDownloadException.Http(response.code)
                range == null || range.start != offset || response.validator() != transfer.validator -> return@use null
                else -> offset
            }

            val body = response.body
            val contentLength = body.contentLength()
            val expectedTotal = range?.total ?: contentLength.takeIf { it >= 0 }
            if (expectedTotal != null && expectedTotal > maximumBytes) {
                throw PdfDownloadException.TooLarge(maximumBytes)
            }
            if (range != null) {
                if (range.end != range.total - 1) return@use null
                if (contentLength >= 0 && contentLength != range.total - start) return@use null
            }

            transfer.validator = response.validator()

            val digest = MessageDigest.getInstance("SHA-256")
            if (start > 0) digest.updateFromFile(transfer.partial, start)
            var total = start
            body.byteStream().use { input ->
                openPartial(transfer.partial, append = start > 0).buffered().use { output ->
                    val buffer = ByteArray(STREAM_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) throw EmptyStreamReadException()
                        total += read
                        if (total > maximumBytes) throw PdfDownloadException.TooLarge(maximumBytes)
                        if (range != null && total > range.total) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        if (expectedTotal != null && expectedTotal > 0) {
                            val progress = (total.toDouble() / expectedTotal).coerceIn(0.0, 0.99)
                            if (progress - transfer.lastProgress >= 0.01) {
                                transfer.lastProgress = progress
                                onProgress(progress)
                            }
                        }
                    }
                }
            }
            if (range != null && total != range.total) {
                transfer.discard()
                return@use null
            }
            if (total <= 0 || !transfer.partial.hasPdfMagic()) throw PdfDownloadException.InvalidPdf()

            val sha256 = digest.digest().toLowerHex()
            val destination = transfer.directory.resolve("$sha256.pdf")
            moveAtomically(transfer.partial, destination)
            DownloadedPdf(destination, sha256, total)
        }
    }
}

private const val PARTIAL_PREFIX = ".paper-download-"
private val STALE_PARTIAL_AGE: Duration = Duration.ofDays(7)
private val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+)""")

private class Transfer(val url: String, val directory: Path) {
    private val stem = PARTIAL_PREFIX + MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray(Charsets.UTF_8))
        .toLowerHex()
    val partial: Path = directory.resolve("$stem.part")
    val sidecar: Path = directory.resolve("$stem.resume")
    var validator: String? = null
    var lastProgress = 0.0
}

private fun Transfer.resumableOffset(maximumBytes: Long): Long {
    val size = if (Files.isRegularFile(partial)) Files.size(partial) else 0L
    val storedValidator = runCatching { String(Files.readAllBytes(sidecar), Charsets.UTF_8).split('\n') }
        .getOrNull()
        ?.takeIf { lines -> lines.size >= 2 && lines[0] == url }
        ?.get(1)
        ?.takeIf(String::isNotBlank)
    if (storedValidator == null || size !in 1..maximumBytes) {
        discard()
        return 0L
    }
    validator = storedValidator
    return size
}

private fun Transfer.keepOrDiscard(error: Throwable) {
    val keep = when (error) {
        is PdfDownloadException.RetryableHttp -> true
        is PdfDownloadException -> false
        is CancellationException, is IOException -> true
        else -> false
    }
    runCatching { if (keep) retain() else discard() }
}

private fun Transfer.retain() {
    val current = validator
    if (current == null || !Files.isRegularFile(partial) || Files.size(partial) == 0L) {
        discard()
        return
    }
    Files.write(sidecar, "$url\n$current\n".toByteArray(Charsets.UTF_8))
}

private fun Transfer.discard() {
    Files.deleteIfExists(partial)
    Files.deleteIfExists(sidecar)
}

private fun deleteStalePartials(root: Path) {
    val cutoff = Instant.now().minus(STALE_PARTIAL_AGE)
    runCatching {
        Files.list(root).use { directories ->
            directories.filter(Files::isDirectory).forEach { directory ->
                runCatching {
                    Files.list(directory).use { entries ->
                        entries.filter { entry ->
                            entry.fileName.toString().startsWith(PARTIAL_PREFIX) &&
                                runCatching { Files.getLastModifiedTime(entry).toInstant().isBefore(cutoff) }
                                    .getOrDefault(false)
                        }.forEach { entry -> runCatching { Files.deleteIfExists(entry) } }
                    }
                }
            }
        }
    }
}

private fun openPartial(path: Path, append: Boolean) = if (append) {
    Files.newOutputStream(path, StandardOpenOption.WRITE, StandardOpenOption.APPEND)
} else {
    Files.newOutputStream(path, StandardOpenOption.WRITE, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)
}

private fun MessageDigest.updateFromFile(path: Path, length: Long) {
    Files.newInputStream(path).buffered().use { input ->
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var remaining = length
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (read < 0) throw IOException("Partial download is shorter than its recorded length")
            if (read == 0) throw EmptyStreamReadException()
            update(buffer, 0, read)
            remaining -= read
        }
    }
}

private fun Response.validator(): String? {
    val etag = header("ETag")
    if (etag != null && etag.startsWith("\"")) return etag
    return header("Last-Modified")?.takeIf(String::isNotBlank)
}

private data class ContentRange(val start: Long, val end: Long, val total: Long)

private fun Response.contentRange(): ContentRange? {
    val match = CONTENT_RANGE.matchEntire(header("Content-Range").orEmpty().trim()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val total = match.groupValues[3].toLongOrNull() ?: return null
    if (end < start || end >= total) return null
    return ContentRange(start, end, total)
}

private fun Path.hasPdfMagic(): Boolean {
    val prefix = ByteArray(5)
    return Files.newInputStream(this).use { input ->
        input.read(prefix) == prefix.size && prefix.contentEquals("%PDF-".toByteArray(Charsets.US_ASCII))
    }
}
