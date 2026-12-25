package dev.paperreader.logic.network

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfDownloaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun streamsVerifiedPdfWithIdentityAndProgress() = runTest {
        val server = MockWebServer()
        val bytes = "%PDF-1.7\nreal bytes".toByteArray()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/pdf")
                .setBody(okio.Buffer().write(bytes)),
        )
        server.start()
        try {
            val progress = mutableListOf<Double>()
            val output = PdfDownloader(
                client = OkHttpClient(),
                userAgent = "PaperReader/Test",
                contactEmail = "reader@example.test",
                maximumBytes = 1_024,
            ).download(
                url = server.url("/paper.pdf").toString(),
                destinationDirectory = temporaryFolder.root.toPath(),
                onProgress = progress::add,
            )

            val expectedHash = MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
            assertEquals(expectedHash, output.sha256)
            assertEquals(bytes.size.toLong(), output.byteLength)
            assertEquals(bytes.toList(), Files.readAllBytes(output.path).toList())
            assertTrue(progress.isNotEmpty())
            assertTrue(progress.zipWithNext().all { (first, second) -> second >= first })

            val request = server.takeRequest()
            assertEquals("PaperReader/Test", request.headers["User-Agent"])
            assertEquals("reader@example.test", request.headers["From"])
            assertEquals("application/pdf", request.headers["Accept"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rejectsBodyWithoutPdfMagicAndLeavesNoPartialFile() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("<html>not a PDF</html>"))
        server.start()
        val destination = temporaryFolder.newFolder("invalid").toPath()
        try {
            val error = runCatching {
                PdfDownloader(OkHttpClient(), "PaperReader/Test", null, 1_024)
                    .download(server.url("/paper.pdf").toString(), destination)
            }.exceptionOrNull()

            assertTrue(error is PdfDownloadException.InvalidPdf)
            Files.list(destination).use { files -> assertFalse(files.findAny().isPresent) }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rejectsDeclaredOversizedResponseBeforeWriting() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("%PDF-1.7\n1234567890"))
        server.start()
        try {
            val error = runCatching {
                PdfDownloader(OkHttpClient(), "PaperReader/Test", null, 5)
                    .download(server.url("/paper.pdf").toString(), temporaryFolder.root.toPath())
            }.exceptionOrNull()

            assertTrue(error is PdfDownloadException.TooLarge)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preservesRetryAfterForRateLimitedAndUnavailableResponses() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            for (status in listOf(429, 503)) {
                server.enqueue(MockResponse().setResponseCode(status).setHeader("Retry-After", "9"))
                val error = runCatching {
                    PdfDownloader(OkHttpClient(), "PaperReader/Test", null, 1_024)
                        .download(server.url("/paper.pdf").toString(), temporaryFolder.root.toPath())
                }.exceptionOrNull()

                assertTrue(error is PdfDownloadException.RetryableHttp)
                assertEquals(status, (error as PdfDownloadException.RetryableHttp).statusCode)
                assertEquals(9_000L, error.retryAfterMillis)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun mapsRetryableAndPermanentHttpStatuses() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(408))
        server.enqueue(MockResponse().setResponseCode(425))
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(404))
        server.start()
        try {
            val downloader = PdfDownloader(
                OkHttpClient.Builder().retryOnConnectionFailure(false).build(),
                "PaperReader/Test",
                null,
                1_024,
            )
            listOf(408, 425, 503).forEach { status ->
                val error = runCatching {
                    downloader.download(server.url("/status").toString(), temporaryFolder.root.toPath())
                }.exceptionOrNull()
                assertTrue(error is PdfDownloadException.RetryableHttp)
                assertEquals(status, (error as PdfDownloadException.RetryableHttp).statusCode)
            }
            val permanent = runCatching {
                downloader.download(server.url("/status").toString(), temporaryFolder.root.toPath())
            }.exceptionOrNull()
            assertTrue(permanent is PdfDownloadException.Http)
            assertEquals(404, (permanent as PdfDownloadException.Http).statusCode)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rejectsEmptyAndStreamingOversizedBodies() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(""))
        server.enqueue(MockResponse().setChunkedBody("%PDF-1.7\n123456789", 2))
        server.start()
        try {
            val downloader = PdfDownloader(OkHttpClient(), "PaperReader/Test", null, 8)
            val empty = runCatching {
                downloader.download(server.url("/body").toString(), temporaryFolder.root.toPath())
            }.exceptionOrNull()
            assertTrue(empty is PdfDownloadException.InvalidPdf)
            val large = runCatching {
                downloader.download(server.url("/body").toString(), temporaryFolder.root.toPath())
            }.exceptionOrNull()
            assertTrue(large is PdfDownloadException.TooLarge)
            Files.list(temporaryFolder.root.toPath()).use { files ->
                assertTrue(files.noneMatch { it.fileName.toString().startsWith(".paper-download-") })
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rejectsInvalidDownloaderConfiguration() {
        assertThrows(IllegalArgumentException::class.java) {
            PdfDownloader(OkHttpClient(), " ", null, 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PdfDownloader(OkHttpClient(), "PaperReader/Test", null, 0)
        }
    }

    @Test
    fun resumesInterruptedDownloadWithRangeAndIfRange() = runTest {
        val server = MockWebServer()
        val bytes = resumablePdf()
        server.enqueue(truncatedResponse(bytes, RESUME_CUT_BYTES, "\"v1\""))
        server.enqueue(partialResponse(bytes, RESUME_CUT_BYTES, "\"v1\""))
        server.start()
        try {
            val downloader = resumableDownloader()
            val directory = temporaryFolder.newFolder("resume").toPath()
            val url = server.url("/paper.pdf").toString()
            interruptedDownload(downloader, url, directory)
            assertTrue(directory.fileNames().any { it.endsWith(".resume") })

            val progress = mutableListOf<Double>()
            val output = downloader.download(url, directory, progress::add)

            assertEquals(sha256Hex(bytes), output.sha256)
            assertEquals(bytes.size.toLong(), output.byteLength)
            assertEquals(bytes.toList(), Files.readAllBytes(output.path).toList())
            assertEquals(listOf("${sha256Hex(bytes)}.pdf"), directory.fileNames())
            assertTrue(progress.first() >= 0.5)
            server.takeRequest()
            val resumed = server.takeRequest()
            assertEquals("bytes=$RESUME_CUT_BYTES-", resumed.headers["Range"])
            assertEquals("\"v1\"", resumed.headers["If-Range"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun restartsCleanlyWhenServerAnswersRangeRequestWithFullBody() = runTest {
        val server = MockWebServer()
        val bytes = resumablePdf()
        server.enqueue(truncatedResponse(bytes, RESUME_CUT_BYTES, "\"v1\""))
        server.enqueue(fullResponse(bytes, "\"v2\""))
        server.start()
        try {
            val downloader = resumableDownloader()
            val directory = temporaryFolder.newFolder("full-body").toPath()
            val url = server.url("/paper.pdf").toString()
            interruptedDownload(downloader, url, directory)

            val output = downloader.download(url, directory)

            assertEquals(sha256Hex(bytes), output.sha256)
            assertEquals(bytes.toList(), Files.readAllBytes(output.path).toList())
            server.takeRequest()
            assertEquals("bytes=$RESUME_CUT_BYTES-", server.takeRequest().headers["Range"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun restartsWhenRangeDoesNotSupplyTheCompleteRemainder() = runTest {
        val server = MockWebServer()
        val bytes = resumablePdf() + ByteArray(12_000)
        val end = bytes.lastIndex
        val start = RESUME_CUT_BYTES
        val complete = "bytes $start-$end/${bytes.size}"
        fun chunked(range: String, body: ByteArray) = MockResponse()
            .setResponseCode(206)
            .setHeader("Content-Range", range)
            .setHeader("ETag", "\"v1\"")
            .setChunkedBody(okio.Buffer().write(body), 512)

        val remainder = bytes.copyOfRange(start, bytes.size)
        val responses = listOf(
            "wrong start" to chunked("bytes 0-$end/${bytes.size}", bytes),
            "invalid end" to chunked("bytes $start-$end/$end", remainder),
            "partial range" to chunked("bytes $start-${end - 1}/${bytes.size}", remainder.copyOf(remainder.size - 1)),
            "unknown total" to chunked("bytes $start-$end/*", remainder),
            "short body" to chunked(complete, remainder.copyOf(remainder.size - 1)),
            "long body" to chunked(complete, remainder + 1.toByte()),
            "conflicting length" to partialResponse(bytes, start, "\"v1\"")
                .setHeader("Content-Length", remainder.size + 1)
                .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END),
        )
        server.start()
        try {
            val downloader = resumableDownloader(maximumBytes = bytes.size + 1L)
            val url = server.url("/paper.pdf").toString()
            responses.forEachIndexed { index, (scenario, response) ->
                server.enqueue(truncatedResponse(bytes, start, "\"v1\""))
                server.enqueue(response)
                server.enqueue(fullResponse(bytes, "\"v1\""))
                val directory = temporaryFolder.newFolder("mismatch-$index").toPath()
                interruptedDownload(downloader, url, directory)

                var progress = 0.0
                val output = downloader.download(url, directory) {
                    assertTrue(scenario, it >= progress)
                    progress = it
                }

                assertEquals(scenario, 3 * (index + 1), server.requestCount)
                assertEquals(scenario, sha256Hex(bytes), output.sha256)
                assertTrue(scenario, Files.readAllBytes(output.path).contentEquals(bytes))
                assertEquals(listOf("${output.sha256}.pdf"), directory.fileNames())
                server.takeRequest()
                assertEquals("bytes=$start-", server.takeRequest().headers["Range"])
                assertNull(server.takeRequest().headers["Range"])
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun restartsWhenResumedResponseCarriesAnotherValidator() = runTest {
        val server = MockWebServer()
        val original = resumablePdf()
        val changed = resumablePdf().also { it[100] = 7 }
        server.enqueue(truncatedResponse(original, RESUME_CUT_BYTES, "\"v1\""))
        server.enqueue(partialResponse(changed, RESUME_CUT_BYTES, "\"v2\""))
        server.enqueue(fullResponse(changed, "\"v2\""))
        server.start()
        try {
            val downloader = resumableDownloader()
            val directory = temporaryFolder.newFolder("changed").toPath()
            val url = server.url("/paper.pdf").toString()
            interruptedDownload(downloader, url, directory)

            val output = downloader.download(url, directory)

            assertEquals(sha256Hex(changed), output.sha256)
            assertEquals(changed.toList(), Files.readAllBytes(output.path).toList())
            server.takeRequest()
            assertEquals("bytes=$RESUME_CUT_BYTES-", server.takeRequest().headers["Range"])
            assertNull(server.takeRequest().headers["Range"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun retriesWithoutRangeWhenResumePointIsNotSatisfiable() = runTest {
        val server = MockWebServer()
        val bytes = resumablePdf()
        server.enqueue(truncatedResponse(bytes, RESUME_CUT_BYTES, "\"v1\""))
        server.enqueue(MockResponse().setResponseCode(416))
        server.enqueue(fullResponse(bytes, "\"v1\""))
        server.start()
        try {
            val downloader = resumableDownloader()
            val directory = temporaryFolder.newFolder("unsatisfiable").toPath()
            val url = server.url("/paper.pdf").toString()
            interruptedDownload(downloader, url, directory)

            val output = downloader.download(url, directory)

            assertEquals(sha256Hex(bytes), output.sha256)
            assertEquals(bytes.toList(), Files.readAllBytes(output.path).toList())
            server.takeRequest()
            server.takeRequest()
            assertNull(server.takeRequest().headers["Range"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun neverResumesWithoutValidator() = runTest {
        val server = MockWebServer()
        val bytes = resumablePdf()
        server.enqueue(truncatedResponse(bytes, RESUME_CUT_BYTES, null))
        server.enqueue(fullResponse(bytes, null))
        server.start()
        try {
            val downloader = resumableDownloader()
            val directory = temporaryFolder.newFolder("no-validator").toPath()
            val url = server.url("/paper.pdf").toString()
            interruptedDownload(downloader, url, directory)
            assertTrue(directory.fileNames().isEmpty())

            val output = downloader.download(url, directory)

            assertEquals(sha256Hex(bytes), output.sha256)
            server.takeRequest()
            val fresh = server.takeRequest()
            assertNull(fresh.headers["Range"])
            assertNull(fresh.headers["If-Range"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rejectsResumedResponseLargerThanMaximumBytes() = runTest {
        val server = MockWebServer()
        val bytes = resumablePdf()
        server.enqueue(truncatedResponse(bytes, RESUME_CUT_BYTES, "\"v1\""))
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes $RESUME_CUT_BYTES-${bytes.size - 1}/${bytes.size * 2}")
                .setHeader("ETag", "\"v1\"")
                .setBody(okio.Buffer().write(bytes, RESUME_CUT_BYTES, bytes.size - RESUME_CUT_BYTES)),
        )
        server.start()
        try {
            val downloader = resumableDownloader(maximumBytes = bytes.size.toLong())
            val directory = temporaryFolder.newFolder("too-large").toPath()
            val url = server.url("/paper.pdf").toString()
            interruptedDownload(downloader, url, directory)

            val error = runCatching { downloader.download(url, directory) }.exceptionOrNull()

            assertTrue(error is PdfDownloadException.TooLarge)
            assertTrue(directory.fileNames().isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun removesPartialWhenRestartedBodyIsNotPdf() = runTest {
        val server = MockWebServer()
        val bytes = resumablePdf()
        server.enqueue(truncatedResponse(bytes, RESUME_CUT_BYTES, "\"v1\""))
        server.enqueue(MockResponse().setBody("<html>not a PDF</html>").setHeader("ETag", "\"v2\""))
        server.start()
        try {
            val downloader = resumableDownloader()
            val directory = temporaryFolder.newFolder("resume-invalid").toPath()
            val url = server.url("/paper.pdf").toString()
            interruptedDownload(downloader, url, directory)

            val error = runCatching { downloader.download(url, directory) }.exceptionOrNull()

            assertTrue(error is PdfDownloadException.InvalidPdf)
            assertTrue(directory.fileNames().isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun removesPartialsOlderThanSevenDaysFromEveryPaperDirectoryWhenDownloadStarts() = runTest {
        val server = MockWebServer()
        server.enqueue(fullResponse(resumablePdf(), null))
        server.start()
        try {
            val papers = temporaryFolder.newFolder("papers").toPath()
            val directory = Files.createDirectory(papers.resolve("current"))
            val removedPaper = Files.createDirectory(papers.resolve("removed"))
            val stale = Files.write(directory.resolve(".paper-download-stale.part"), byteArrayOf(1, 2, 3))
            val recent = Files.write(directory.resolve(".paper-download-recent.part"), byteArrayOf(1, 2, 3))
            val abandoned = Files.write(removedPaper.resolve(".paper-download-old.part"), byteArrayOf(1, 2, 3))
            val storedPdf = Files.write(removedPaper.resolve("kept.pdf"), byteArrayOf(1, 2, 3))
            val old = FileTime.from(Instant.now().minus(Duration.ofDays(8)))
            listOf(stale, abandoned, storedPdf).forEach { Files.setLastModifiedTime(it, old) }

            resumableDownloader().download(server.url("/paper.pdf").toString(), directory)

            assertFalse(Files.exists(stale))
            assertFalse(Files.exists(abandoned))
            assertTrue(Files.exists(recent))
            assertTrue(Files.exists(storedPdf))
        } finally {
            server.shutdown()
        }
    }

    private fun resumableDownloader(maximumBytes: Long = 8_192) = PdfDownloader(
        OkHttpClient.Builder().retryOnConnectionFailure(false).build(),
        "PaperReader/Test",
        null,
        maximumBytes,
    )

    private suspend fun interruptedDownload(downloader: PdfDownloader, url: String, directory: Path) {
        val error = runCatching { downloader.download(url, directory) }.exceptionOrNull()
        assertTrue(error is IOException)
    }

    private fun resumablePdf(): ByteArray = "%PDF-1.7\n".toByteArray(Charsets.US_ASCII) +
        ByteArray(4_000) { (it % 251).toByte() }

    private fun fullResponse(bytes: ByteArray, validator: String?): MockResponse = MockResponse()
        .setBody(okio.Buffer().write(bytes))
        .apply { validator?.let { setHeader("ETag", it) } }

    private fun truncatedResponse(bytes: ByteArray, cut: Int, validator: String?): MockResponse = MockResponse()
        .setBody(okio.Buffer().write(bytes, 0, cut))
        .setHeader("Content-Length", bytes.size.toString())
        .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END)
        .apply { validator?.let { setHeader("ETag", it) } }

    private fun partialResponse(bytes: ByteArray, from: Int, validator: String?): MockResponse = MockResponse()
        .setResponseCode(206)
        .setHeader("Content-Range", "bytes $from-${bytes.size - 1}/${bytes.size}")
        .setBody(okio.Buffer().write(bytes, from, bytes.size - from))
        .apply { validator?.let { setHeader("ETag", it) } }

    private fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

    private fun Path.fileNames(): List<String> = Files.list(this).use { files ->
        files.iterator().asSequence().map { it.fileName.toString() }.sorted().toList()
    }

    private companion object {
        const val RESUME_CUT_BYTES = 2_000
    }
}
