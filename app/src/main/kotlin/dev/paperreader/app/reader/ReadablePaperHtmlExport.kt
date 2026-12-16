package dev.paperreader.app.reader

import android.content.ContentResolver
import android.net.Uri
import dev.paperreader.logic.reader.ReadablePaperAsset
import dev.paperreader.logic.reader.ReadablePaperDocument
import java.io.IOException
import java.io.OutputStream
import java.util.Base64
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ReadablePaperExportMetadata(
    val title: String,
    val sourceUrl: String,
    val sourceProvider: String,
    val sourceVersion: String,
    val license: String?,
    val retrievedAt: String,
    val sourceSha256: String,
    val documentSha256: String,
    val sanitizerPolicyVersion: String,
    val rendererContractVersion: String,
)

private val exportPalette = ReadablePaperPalette(
    background = "#FFFFFF",
    surface = "#F4F6F8",
    text = "#17202A",
    mutedText = "#52606D",
    border = "#8A96A3",
    link = "#0645AD",
    selection = "#DDEBFF",
)

private fun ReadablePaperDocument.exportMetadata() = ReadablePaperExportMetadata(
    title = title,
    sourceUrl = sourceUrl,
    sourceProvider = sourceProvider,
    sourceVersion = sourceVersion,
    license = license,
    retrievedAt = retrievedAt.toString(),
    sourceSha256 = sourceSha256,
    documentSha256 = documentSha256,
    sanitizerPolicyVersion = EXPORT_SANITIZER_POLICY_VERSION,
    rendererContractVersion = EXPORT_RENDERER_CONTRACT_VERSION,
)

internal fun renderReadablePaperExportHtml(
    document: ReadablePaperDocument,
    assetBytes: Map<String, ByteArray> = emptyMap(),
): String {
    val assetsById = document.assets.associateBy { it.id }
    return renderReadablePaperHtml(
        sanitizedBodyHtml = document.bodyHtml,
        palette = exportPalette,
        dark = false,
        rewriteCitationLinks = false,
        exportMetadata = document.exportMetadata(),
        assetUrlForId = { assetId ->
            val asset = checkNotNull(assetsById[assetId]) { "Readable asset metadata is missing" }
            val bytes = checkNotNull(assetBytes[assetId]) { "Readable asset bytes are missing" }
            "data:${asset.mediaType};base64,${Base64.getEncoder().encodeToString(bytes)}"
        },
    )
}

internal suspend fun writeReadablePaperExportHtml(
    document: ReadablePaperDocument,
    readAsset: suspend (ReadablePaperAsset) -> ByteArray?,
    output: OutputStream,
) = withContext(Dispatchers.IO) {
    val assetsById = document.assets.associateBy(ReadablePaperAsset::id)
    require(assetsById.size == document.assets.size) { "Readable asset metadata contains duplicates" }
    val buffer = output.buffered(64 * 1024)
    val limited = LimitedOutputStream(buffer, MAXIMUM_EXPORT_HTML_BYTES)
    val opening = readablePaperHtmlOpening(exportPalette, dark = false, exportMetadata = document.exportMetadata())
    limited.writeUtf8(opening)
    val body = document.bodyHtml
    val base64 = Base64.getEncoder()
    var cursor = 0
    for (match in READABLE_ASSET_SOURCE.findAll(body)) {
        currentCoroutineContext().ensureActive()
        val assetId = match.groupValues[2].lowercase()
        val asset = requireNotNull(assetsById[assetId]) { "Readable asset metadata is missing" }
        val bytes = checkNotNull(readAsset(asset)) { "Readable asset bytes are missing: $assetId" }
        require(bytes.size.toLong() == asset.byteLength) { "Readable asset size changed: $assetId" }
        limited.writeUtf8(body, cursor, match.range.first + match.groupValues[1].length)
        limited.writeUtf8("data:${asset.mediaType};base64,")
        if (bytes.size <= 12 * 1024) {
            limited.write(base64.encode(bytes))
        } else {
            base64.wrap(limited).use { it.write(bytes) }
        }
        cursor = match.range.last
    }
    limited.writeUtf8(body, cursor, body.length)
    limited.writeUtf8(READABLE_HTML_END)
    buffer.flush()
}

internal fun readablePaperHtmlFileName(document: ReadablePaperDocument): String {
    val title = document.title
        .trim()
        .replace(UNSAFE_FILENAME_CHARS, "_")
        .trim('_', '.', ' ')
        .take(MAX_FILENAME_TITLE_LENGTH)
        .ifBlank { "paper" }
    val version = document.sourceVersion
        .trim()
        .replace(UNSAFE_FILENAME_CHARS, "_")
        .trim('_', '.', ' ')
        .take(MAX_FILENAME_VERSION_LENGTH)
        .ifBlank { "latest" }
    return "$title-$version.html"
}

internal class ReadablePaperHtmlFileGateway(
    private val contentResolver: ContentResolver,
) {
    suspend fun write(uri: Uri, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        require(bytes.size.toLong() <= MAXIMUM_EXPORT_HTML_BYTES) {
            "Readable HTML export exceeds the safety limit"
        }
        val output = contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("The selected HTML destination could not be opened")
        output.use { writeFully(it, bytes) }
    }

    suspend fun write(uri: Uri, writeContent: suspend (OutputStream) -> Unit) {
        val output = contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("The selected HTML destination could not be opened")
        output.use { writeContent(it) }
    }
}

private fun writeFully(output: OutputStream, bytes: ByteArray) {
    output.write(bytes)
    output.flush()
}

private fun OutputStream.writeUtf8(value: String, start: Int = 0, end: Int = value.length) {
    var offset = start
    while (offset < end) {
        var next = minOf(end, offset + 16 * 1024)
        if (next < end && value[next - 1].isHighSurrogate()) next--
        write(value.encodeToByteArray(offset, next))
        offset = next
    }
}

private class LimitedOutputStream(
    private val delegate: OutputStream,
    private val maximumBytes: Long,
) : OutputStream() {
    private var writtenBytes = 0L

    override fun write(value: Int) {
        reserve(1)
        delegate.write(value)
        writtenBytes += 1
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        reserve(length.toLong())
        delegate.write(bytes, offset, length)
        writtenBytes += length
    }

    private fun reserve(length: Long) {
        require(length >= 0 && writtenBytes <= maximumBytes - length) {
            "Readable HTML export exceeds the safety limit"
        }
    }
}

internal fun ReadablePaperExportMetadata.toHeadMetadata(): String = buildString {
    appendMeta("paperreader-export-format", "sanitized-readable-html")
    appendMeta("paperreader-title", title)
    appendMeta("paperreader-source-provider", sourceProvider)
    appendMeta("paperreader-source-version", sourceVersion)
    appendMeta("paperreader-source-url", sourceUrl)
    appendMeta("paperreader-license", license ?: "not supplied")
    appendMeta("paperreader-retrieved-at", retrievedAt)
    appendMeta("paperreader-source-sha256", sourceSha256)
    appendMeta("paperreader-document-sha256", documentSha256)
    appendMeta("paperreader-sanitizer-policy-version", sanitizerPolicyVersion)
    appendMeta("paperreader-renderer-contract-version", rendererContractVersion)
}

internal fun ReadablePaperExportMetadata.toProvenanceMarkup(): String = """
    <aside class="paperreader-export-provenance" aria-label="Paper Reader provenance">
      <strong>Paper Reader HTML export</strong><br>
      Source: ${escapeHtml(sourceProvider)} ${escapeHtml(sourceVersion)} · ${escapeHtml(sourceUrl)}<br>
      Retrieved: ${escapeHtml(retrievedAt)} · License: ${escapeHtml(license ?: "not supplied")}<br>
      Document SHA-256: ${escapeHtml(documentSha256)}
    </aside>
""".trimIndent()

private fun StringBuilder.appendMeta(name: String, value: String) {
    append("<meta name=\"")
    append(escapeHtml(name))
    append("\" content=\"")
    append(escapeHtml(value))
    append("\">\n          ")
}

internal fun escapeHtml(value: String): String = buildString(value.length) {
    value.forEach { character ->
        when (character) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(character)
        }
    }
}

private const val MAXIMUM_EXPORT_HTML_BYTES = 64L * 1024L * 1024L
private const val MAX_FILENAME_TITLE_LENGTH = 80
private const val MAX_FILENAME_VERSION_LENGTH = 16
private const val EXPORT_SANITIZER_POLICY_VERSION = "arxiv-html-sanitizer-10"
private const val EXPORT_RENDERER_CONTRACT_VERSION = "mobile-html-7"
private val UNSAFE_FILENAME_CHARS = Regex("[^\\p{L}\\p{N}._-]+")
