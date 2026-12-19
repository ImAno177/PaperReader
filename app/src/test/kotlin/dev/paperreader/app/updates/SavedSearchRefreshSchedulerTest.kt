package dev.paperreader.app.updates

import androidx.work.BackoffPolicy
import androidx.work.NetworkType
import dev.paperreader.logic.usecase.RefreshAllSavedSearchesResult
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSearchRefreshSchedulerTest {
    @Test
    fun `a complete temporary outage gets one retry while automatic refresh is enabled`() {
        val outage = RefreshAllSavedSearchesResult(2, 0, 2, 0, allAttemptsTransientlyFailed = true)
        assertTrue(outage.shouldRetry(enabled = true, attempt = 0))
        assertFalse(outage.shouldRetry(enabled = true, attempt = 1))
        assertFalse(outage.shouldRetry(enabled = false, attempt = 0))
        assertFalse(RefreshAllSavedSearchesResult(2, 1, 1, 1).shouldRetry(enabled = true, attempt = 0))
        assertFalse(RefreshAllSavedSearchesResult(0, 0, 0, 0).shouldRetry(enabled = true, attempt = 0))
    }

    @Test
    fun `periodic request is unique daily network constrained work with bounded retry`() {
        val request = SavedSearchRefreshScheduler.periodicRequest()
        val spec = request.workSpec

        assertEquals(TimeUnit.HOURS.toMillis(24), spec.intervalDuration)
        assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
        assertEquals(BackoffPolicy.EXPONENTIAL, spec.backoffPolicy)
        assertEquals(TimeUnit.MINUTES.toMillis(30), spec.backoffDelayDuration)
        assertTrue(SavedSearchRefreshScheduler.WORK_TAG in request.tags)
    }
}
