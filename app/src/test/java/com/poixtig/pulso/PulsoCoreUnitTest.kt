package com.poixtig.pulso

import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.player.PulsoCdnHealthTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PulsoCoreUnitTest {
    @Test
    fun sanitizeMasksSensitiveCookiesAndTokens() {
        val raw = "GET /feed sessionid=secret123; ttwid=abc_xyz token=ghp_1234567890abcdef"
        val clean = PulsoDiagnostics.sanitize(raw)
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
        val summary = PulsoDiagnostics.computeQoeSummary(sampleLogs)
        assertTrue(summary.contains("avgFirstFrame=666ms"))
        assertTrue(summary.contains("preloadHit=66%"))
        assertTrue(summary.contains("http403=1"))
        assertTrue(summary.contains("http429=0"))
        assertTrue(summary.contains("codecResets=0"))
    }

    @Test
    fun qoeSummaryHandlesEmptyLogsGracefully() {
        val summary = PulsoDiagnostics.computeQoeSummary(emptyList())
        assertEquals("samples=0", summary)
    }

    @Test
    fun cdnHealthTrackerDemotesFailedHostAndRecoversAfterTtlOrSuccess() {
        PulsoCdnHealthTracker.reset()
        val u1 = "https://bad-cdn.example.com/v1.mp4"
        val u2 = "https://good-cdn.example.com/v1.mp4"
        val t0 = 1_000_000L

        assertEquals(listOf(u1, u2), PulsoCdnHealthTracker.rankUrls(listOf(u1, u2), t0))

        PulsoCdnHealthTracker.recordFailure(u1, t0)
        assertEquals(listOf(u2, u1), PulsoCdnHealthTracker.rankUrls(listOf(u1, u2), t0 + 1_000L))

        // Recovers automatically after 5-minute TTL
        assertEquals(listOf(u1, u2), PulsoCdnHealthTracker.rankUrls(listOf(u1, u2), t0 + PulsoCdnHealthTracker.PENALTY_TTL_MS + 1L))

        // Recovers immediately on success
        PulsoCdnHealthTracker.recordFailure(u1, t0)
        assertEquals(1, PulsoCdnHealthTracker.penaltyScore(u1, t0 + 500L))
        PulsoCdnHealthTracker.recordSuccess(u1)
        assertEquals(0, PulsoCdnHealthTracker.penaltyScore(u1, t0 + 600L))
        PulsoCdnHealthTracker.reset()
    }

    @Test
    fun danmakuCleanerReplacesEmoticonsAndMergesDuplicates() {
        val raw = listOf(
            com.poixtig.pulso.data.api.TimelineDanmaku("1", 1_000L, "太好笑了[笑哭]!!!"),
            com.poixtig.pulso.data.api.TimelineDanmaku("2", 2_500L, "太好笑了[笑哭]"),
            com.poixtig.pulso.data.api.TimelineDanmaku("3", 3_000L, "[未知标签]"),
            com.poixtig.pulso.data.api.TimelineDanmaku("4", 9_000L, "太好笑了[笑哭]")
        )
        val cleaned = com.poixtig.pulso.ui.feed.DanmakuCleaner.cleanTimeline(raw, dedupEnabled = true, mergeCount = true)
        assertEquals(2, cleaned.size)
        assertTrue(cleaned[0].text.contains("\uD83D\uDE02"))
        assertTrue(cleaned[0].text.endsWith("×2"))
        assertFalse(cleaned[1].text.endsWith("×2"))
    }

    @Test
    fun qoeSummaryTracks429AndCodecResets() {
        val logs = listOf(
            "04:01:00.100 [Explore] fail 120ms HTTP 429",
            "04:01:05.200 [Player] First-frame 5.5s stall -> reset MediaCodec reload",
            "04:01:10.300 [Player] firstFrame=300ms preloaded=true"
        )
        val summary = PulsoDiagnostics.computeQoeSummary(logs)
        assertTrue(summary.contains("http429=1"))
        assertTrue(summary.contains("codecResets=1"))
        assertTrue(summary.contains("avgFirstFrame=300ms"))
        assertTrue(summary.contains("preloadHit=100%"))
    }
}
