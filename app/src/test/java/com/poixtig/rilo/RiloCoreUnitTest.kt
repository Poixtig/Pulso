package com.poixtig.rilo

import com.poixtig.rilo.diag.RiloDiagnostics
import com.poixtig.rilo.player.RiloCdnHealthTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiloCoreUnitTest {
    @Test
    fun sanitizeMasksSensitiveCookiesAndTokens() {
        val raw = "GET /feed sessionid=secret123; ttwid=abc_xyz token=ghp_1234567890abcdef"
        val clean = RiloDiagnostics.sanitize(raw)
        assertFalse(clean.contains("secret123"))
        assertFalse(clean.contains("abc_xyz"))
        assertFalse(clean.contains("1234567890abcdef"))
        assertTrue(clean.contains("sessionid=***"))
        assertTrue(clean.contains("ttwid=***"))
        assertTrue(clean.contains("ghp_***"))
    }

    @Test
    fun qoeSummaryComputesFirstFrameAndPreloadHitRate() {
        val sampleLogs = listOf(
            "20:09:04.124 [Player] firstFrame=400ms preloaded=true",
            "20:09:11.576 [Player] firstFrame=600ms preloaded=true",
            "20:09:20.000 [Player] firstFrame=1000ms preloaded=false",
            "20:09:25.000 [Preload] OK 120ms key=dy_123",
            "20:09:26.000 [Preload] FAIL 6000ms SocketTimeoutException",
            "20:09:30.000 [Player] Error ERROR_CODE_IO_BAD_HTTP_STATUS httpCode=403 httpExpired=true"
        )
        val summary = RiloDiagnostics.computeQoeSummary(sampleLogs)
        assertTrue(summary.contains("avgFirstFrame=666ms"))
        assertTrue(summary.contains("preloadHit=66%"))
        assertTrue(summary.contains("http403=1"))
    }

    @Test
    fun qoeSummaryHandlesEmptyLogsGracefully() {
        val summary = RiloDiagnostics.computeQoeSummary(emptyList())
        assertEquals("samples=0", summary)
    }

    @Test
    fun cdnHealthTrackerDemotesFailedHostAndRecoversAfterTtlOrSuccess() {
        RiloCdnHealthTracker.reset()
        val u1 = "https://bad-cdn.example.com/v1.mp4"
        val u2 = "https://good-cdn.example.com/v1.mp4"
        val t0 = 1_000_000L

        assertEquals(listOf(u1, u2), RiloCdnHealthTracker.rankUrls(listOf(u1, u2), t0))

        RiloCdnHealthTracker.recordFailure(u1, t0)
        assertEquals(listOf(u2, u1), RiloCdnHealthTracker.rankUrls(listOf(u1, u2), t0 + 1_000L))

        // Recovers automatically after 5-minute TTL
        assertEquals(listOf(u1, u2), RiloCdnHealthTracker.rankUrls(listOf(u1, u2), t0 + RiloCdnHealthTracker.PENALTY_TTL_MS + 1L))

        // Recovers immediately on success
        RiloCdnHealthTracker.recordFailure(u1, t0)
        assertEquals(1, RiloCdnHealthTracker.penaltyScore(u1, t0 + 500L))
        RiloCdnHealthTracker.recordSuccess(u1)
        assertEquals(0, RiloCdnHealthTracker.penaltyScore(u1, t0 + 600L))
        RiloCdnHealthTracker.reset()
    }
}
