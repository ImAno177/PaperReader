package dev.paperreader.logic.network

import java.net.InetAddress
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpSupportTest {
    @Test
    fun `parseRetryAfter handles seconds dates negatives and malformed strings`() {
        assertNull(parseRetryAfter("not-a-date", 0L))
        assertEquals(0L, parseRetryAfter("-3", 0L))
        assertEquals(7_000L, parseRetryAfter("7", 0L))
        assertEquals(5_000L, parseRetryAfter("Tue, 14 Nov 2023 22:13:25 GMT", 1_700_000_000_000L))
        assertEquals(0L, parseRetryAfter("Tue, 14 Nov 2023 22:13:25 GMT", 1_700_000_010_000L))
        assertNotNull(parseRetryAfter("Tue, 14 Nov 2023 22:13:25 GMT", 1_699_999_000_000L))
    }

    @Test
    fun `isPublicInetAddress rejects loopback private cgnat link-local ula and accepts public addresses`() {
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))))
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1))))
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(172.toByte(), 16, 0, 1))))
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 1))))
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 1, 1))))
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(100, 64, 0, 1))))
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(100, 127, 255.toByte(), 254.toByte()))))
        assertFalse(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(0, 0, 0, 1))))
        assertFalse(isPublicInetAddress(InetAddress.getByName("::1")))
        assertFalse(isPublicInetAddress(InetAddress.getByName("fc00::1")))
        assertFalse(isPublicInetAddress(InetAddress.getByName("fd12:3456:789a::1")))
        assertFalse(isPublicInetAddress(InetAddress.getByName("fe80::1")))

        assertTrue(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(100, 128.toByte(), 0, 1))))
        assertTrue(isPublicInetAddress(InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))))
        assertTrue(isPublicInetAddress(InetAddress.getByName("2606:4700:4700::1111")))
    }

    @Test
    fun `awaitResponse returns response body cleanly and cancels in-flight calls`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        server.enqueue(MockResponse().setResponseCode(200).setHeadersDelay(5, java.util.concurrent.TimeUnit.SECONDS).setBody("late"))
        server.start()
        try {
            val client = OkHttpClient()
            val body = client.newCall(Request.Builder().url(server.url("/ok")).build()).awaitResponse().use {
                it.body.string()
            }
            assertEquals("ok", body)

            val pending = async {
                client.newCall(Request.Builder().url(server.url("/slow")).build()).awaitResponse().use {
                    it.body.string()
                }
            }
            delay(50)
            pending.cancel()
        } finally {
            server.shutdown()
        }
    }
}
