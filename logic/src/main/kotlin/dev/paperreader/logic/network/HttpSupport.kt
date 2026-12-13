package dev.paperreader.logic.network

import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.Response

internal fun parseRetryAfter(raw: String, nowMillis: Long = System.currentTimeMillis()): Long? {
    raw.trim().toLongOrNull()?.let { return (it * 1_000L).coerceAtLeast(0L) }
    return runCatching {
        val target = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant().toEpochMilli()
        Duration.ofMillis((target - nowMillis).coerceAtLeast(0L)).toMillis()
    }.getOrNull()
}

internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    val settled = AtomicBoolean(false)
    continuation.invokeOnCancellation {
        settled.set(true)
        cancel()
    }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (settled.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resumeWith(Result.failure(e))
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (settled.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(response) { _, value, _ -> value.close() }
                } else {
                    response.close()
                }
            }
        },
    )
}

internal object PublicAddressDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = Dns.SYSTEM.lookup(hostname)
        if (addresses.isEmpty() || addresses.any { !isPublicInetAddress(it) }) {
            throw UnknownHostException("Refused non-public address for $hostname")
        }
        return addresses
    }
}

internal fun isPublicInetAddress(address: InetAddress): Boolean {
    if (
        address.isLoopbackAddress ||
        address.isLinkLocalAddress ||
        address.isSiteLocalAddress ||
        address.isAnyLocalAddress ||
        address.isMulticastAddress
    ) {
        return false
    }
    val bytes = address.address
    if (address is Inet4Address && bytes.size == 4) {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        if (b0 == 0) return false
        if (b0 == 100 && (b1 and 0xC0) == 64) return false
        if (b0 == 192 && b1 == 0 && (bytes[2].toInt() and 0xFF) == 0) return false
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return false
        return true
    }
    if (address is Inet6Address && bytes.size == 16) {
        val b0 = bytes[0].toInt() and 0xFF
        if ((b0 and 0xFE) == 0xFC) return false
        return true
    }
    return false
}
