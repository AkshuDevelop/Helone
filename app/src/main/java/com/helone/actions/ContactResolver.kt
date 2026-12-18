package com.helone.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Contact phone entry resolved from Android Contacts or test providers.
 */
data class ContactEntry(
    val displayName: String,
    val number: String,
    val starred: Boolean = false,
    val timesContacted: Int = 0
)

/**
 * Abstraction over Android ContactsProvider for deterministic JVM unit testing.
 */
interface ContactProvider {
    fun getContacts(): List<ContactEntry>
}

/**
 * Reads phone contacts from [ContactsContract.CommonDataKinds.Phone].
 */
class AndroidContactProvider(private val context: Context) : ContactProvider {

    override fun getContacts(): List<ContactEntry> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.STARRED,
            ContactsContract.CommonDataKinds.Phone.TIMES_CONTACTED
        )

        val entries = ArrayList<ContactEntry>()
        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val starIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
                val countIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TIMES_CONTACTED)

                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                    val number = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                    if (name.isEmpty() || number.isEmpty()) continue
                    val starred = starIdx >= 0 && cursor.getInt(starIdx) == 1
                    val count = if (countIdx >= 0) cursor.getInt(countIdx) else 0
                    entries.add(ContactEntry(name, number, starred, count))
                }
            }
        } catch (_: SecurityException) {
            return emptyList()
        }

        return entries.distinctBy { "${it.displayName.lowercase(Locale.ROOT)}|${it.number}" }
    }
}

/**
 * Result of fuzzy Indian-English contact name matching.
 */
data class ContactMatch(
    val contact: ContactEntry,
    val confidence: Double
)

/**
 * Resolves spoken Indian and English contact names (e.g. Gunjan, Vrinda, Hargun, Beeras, Jasmin)
 * against device contacts using token matching + Indian-English phonetic Levenshtein similarity.
 */
class ContactResolver(
    private val contactProvider: ContactProvider,
    private val minConfidence: Double = DEFAULT_MIN_CONFIDENCE
) {

    fun resolve(query: String): ContactMatch? {
        val queryNorm = normalizeText(query)
        val queryCompact = normalizeCompact(queryNorm)
        if (queryNorm.isEmpty() || queryCompact.isEmpty()) return null

        val queryPhoneticPrimary = phoneticPrimary(queryCompact)
        val queryPhoneticSecondary = phoneticSecondary(queryCompact)

        var best: ContactMatch? = null
        for (contact in contactProvider.getContacts()) {
            val score = scoreContact(
                queryNorm = queryNorm,
                queryCompact = queryCompact,
                queryPhoneticPrimary = queryPhoneticPrimary,
                queryPhoneticSecondary = queryPhoneticSecondary,
                contact = contact
            )
            if (score >= minConfidence) {
                val currentBest = best
                if (currentBest == null ||
                    score > currentBest.confidence + 0.001 ||
                    (kotlin.math.abs(score - currentBest.confidence) <= 0.001 &&
                        tieBreakScore(contact) > tieBreakScore(currentBest.contact))
                ) {
                    best = ContactMatch(contact, score)
                }
            }
        }
        return best
    }

    private fun scoreContact(
        queryNorm: String,
        queryCompact: String,
        queryPhoneticPrimary: String,
        queryPhoneticSecondary: String,
        contact: ContactEntry
    ): Double {
        val nameNorm = normalizeText(contact.displayName)
        if (nameNorm.isEmpty()) return 0.0

        val candidates = buildList {
            add(nameNorm)
            addAll(nameNorm.split(' ').filter { it.length >= 2 })
        }.distinct()

        var best = 0.0
        for (cand in candidates) {
            val candCompact = normalizeCompact(cand)
            if (candCompact.isEmpty()) continue
            if (queryNorm == cand || queryCompact == candCompact) return 1.0

            val direct = normalizedLevenshtein(queryCompact, candCompact)
            val p1 = normalizedLevenshtein(queryPhoneticPrimary, phoneticPrimary(candCompact)) * PHONETIC_WEIGHT
            val p2 = normalizedLevenshtein(queryPhoneticSecondary, phoneticSecondary(candCompact)) * SECONDARY_PHONETIC_WEIGHT
            val score = max(direct, max(p1, p2))
            if (score > best) best = score
        }
        return best
    }

    private fun tieBreakScore(contact: ContactEntry): Int {
        return (if (contact.starred) 1000 else 0) + contact.timesContacted
    }

    private fun normalizeText(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace(NON_ALNUM_SPACE_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    private fun normalizeCompact(input: String): String =
        input.lowercase(Locale.ROOT).replace(NON_ALNUM_REGEX, "")

    private fun phoneticPrimary(compact: String): String {
        return compact
            .replace("ph", "f")
            .replace("bh", "b")
            .replace("dh", "d")
            .replace("th", "t")
            .replace("gh", "g")
            .replace("kh", "k")
            .replace("ch", "c")
            .replace("sh", "s")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("aa", "a")
            .replace("ae", "e")
            .replace("ai", "e")
            .replace("ey", "i")
            .replace("y", "i")
            .replace("w", "v")
            .replace("z", "j")
    }

    private fun phoneticSecondary(compact: String): String {
        // Collapses Indian b/v/w interchangeability (e.g. Vrinda/Brinda, Beeras/Veeras)
        return phoneticPrimary(compact).replace("b", "v")
    }

    private fun normalizedLevenshtein(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 0.0
        val dist = levenshteinDistance(a, b)
        return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val aChar = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (aChar == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    companion object {
        const val DEFAULT_MIN_CONFIDENCE = 0.72
        private const val PHONETIC_WEIGHT = 0.96
        private const val SECONDARY_PHONETIC_WEIGHT = 0.93
        private val NON_ALNUM_SPACE_REGEX = Regex("[^a-z0-9\\s]")
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]")
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
