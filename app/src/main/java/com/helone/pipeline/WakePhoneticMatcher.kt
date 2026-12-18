package com.helone.pipeline

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight phonetic encoder & matcher for Stage 2 wake-phrase verification.
 */
object WakePhoneticMatcher {

    private val WAKE_TARGETS = listOf(
        "hey helone",
        "hey hello",
        "hey alone",
        "hey rider",
        "okay helone",
        "okay rider"
    )

    fun scoreWakePhrase(transcript: String): Float {
        val cleaned = transcript.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return 0f

        val words = cleaned.split(' ')
        val window = words.take(3).joinToString(" ")
        val windowKey = phoneticKey(window)

        var best = 0f
        for (target in WAKE_TARGETS) {
            val targetKey = phoneticKey(target)
            val sim = normalizedLevenshtein(windowKey, targetKey)
            if (sim > best) best = sim
        }
        return best
    }

    fun stripLeadingWakePhrase(transcript: String): String {
        val cleaned = transcript.trim()
        val lower = cleaned.lowercase(Locale.ROOT)
        val prefixes = listOf(
            "hey helone", "hey hello", "hey alone", "hey rider",
            "okay helone", "okay rider", "ok helone", "ok rider",
            "helone", "rider"
        )
        for (p in prefixes) {
            if (lower.startsWith(p)) {
                return cleaned.substring(p.length).trimStart(',', '.', ' ', '!', '?')
            }
        }
        return cleaned
    }

    private fun phoneticKey(input: String): String {
        return input.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z]"), "")
            .replace("ph", "f")
            .replace("ch", "k")
            .replace("sh", "s")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("ey", "i")
            .replace("y", "i")
            .replace("w", "v")
    }

    private fun normalizedLevenshtein(a: String, b: String): Float {
        if (a == b) return 1f
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 0f
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev; prev = curr; curr = tmp
        }
        return (1f - prev[b.length].toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }
}
