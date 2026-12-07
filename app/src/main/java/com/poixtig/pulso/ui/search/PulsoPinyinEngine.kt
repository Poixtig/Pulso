package com.poixtig.pulso.ui.search

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

object PulsoPinyinEngine {
    @Volatile
    private var loaded = false

    private val exactMap = HashMap<String, List<String>>(20000)
    private val sortedPinyins = ArrayList<String>(20000)

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                context.assets.open("pinyin_dict.txt").use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                        lines.forEach { line ->
                            val tab = line.indexOf('\t')
                            if (tab <= 0) return@forEach
                            val py = line.substring(0, tab)
                            val words = line.substring(tab + 1).split(',').filter { it.isNotBlank() }
                            if (words.isEmpty()) return@forEach
                            exactMap[py] = words
                            sortedPinyins.add(py)
                        }
                    }
                }
            }
            loaded = true
        }
    }

    fun lookupCandidates(context: Context, input: String, limit: Int = 12): List<String> {
        val clean = input.trim().lowercase()
        if (clean.isEmpty()) return emptyList()
        ensureLoaded(context)
        val out = LinkedHashSet<String>(limit)
        exactMap[clean]?.forEach { if (out.size < limit) out.add(it) }
        if (out.size < limit) {
            var idx = sortedPinyins.binarySearch(clean)
            if (idx < 0) idx = -idx - 1
            var scanned = 0
            while (idx < sortedPinyins.size && scanned < 36 && out.size < limit) {
                val py = sortedPinyins[idx]
                if (!py.startsWith(clean)) break
                if (py != clean) {
                    exactMap[py]?.take(3)?.forEach { if (out.size < limit) out.add(it) }
                }
                idx++
                scanned++
            }
        }
        return out.toList()
    }
}
