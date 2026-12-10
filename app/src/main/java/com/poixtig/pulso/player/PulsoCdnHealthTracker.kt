package com.poixtig.pulso.player

object PulsoCdnHealthTracker {
    const val PENALTY_TTL_MS: Long = 5L * 60L * 1000L
    private data class Entry(val score: Int, val lastFailMs: Long)
    private val entries = java.util.concurrent.ConcurrentHashMap<String, Entry>()
    private val avgFirstFrameMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        return runCatching { java.net.URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
    }

    fun recordFailure(url: String, nowMs: Long = System.currentTimeMillis()) {
        val host = extractHost(url)
        if (host.isBlank()) return
        entries.compute(host) { _, old ->
            val base = if (old != null && nowMs - old.lastFailMs <= PENALTY_TTL_MS) old.score else 0
            Entry((base + 1).coerceAtMost(5), nowMs)
        }
    }

    fun recordSuccess(url: String) {
        val host = extractHost(url)
        if (host.isNotBlank()) entries.remove(host)
    }

    fun recordFirstFrameLatency(url: String, latencyMs: Long) {
        val host = extractHost(url)
        if (host.isBlank() || latencyMs <= 0L) return
        val clamped = latencyMs.coerceIn(50L, 12_000L)
        avgFirstFrameMs.compute(host) { _, old ->
            if (old == null) clamped else ((old * 7L + clamped * 3L) / 10L)
        }
    }

    fun avgLatencyMs(url: String): Long {
        val host = extractHost(url)
        if (host.isBlank()) return 2500L
        return avgFirstFrameMs[host] ?: 2500L
    }

    fun penaltyScore(url: String, nowMs: Long = System.currentTimeMillis()): Int {
        val host = extractHost(url)
        if (host.isBlank()) return 0
        val e = entries[host] ?: return 0
        if (nowMs - e.lastFailMs > PENALTY_TTL_MS) {
            entries.remove(host, e)
            return 0
        }
        return e.score
    }

    fun rankUrls(urls: List<String>, nowMs: Long = System.currentTimeMillis()): List<String> {
        val clean = urls.filter { it.isNotBlank() }.distinct()
        if (clean.size <= 1) return clean
        return clean.withIndex()
            .sortedWith(
                compareBy<IndexedValue<String>> { penaltyScore(it.value, nowMs) }
                    .thenBy { avgLatencyMs(it.value) }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    fun reset() { entries.clear(); avgFirstFrameMs.clear() }
}

