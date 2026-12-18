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

    fun resolve(
        query: String,
        customAliases: Map<String, String> = emptyMap()
    ): ContactMatch? = resolveCandidates(
        query = query,
        limit = 1,
        customAliases = customAliases
    ).firstOrNull()

    fun resolveCandidates(
        query: String,
        limit: Int = 3,
        customAliases: Map<String, String> = emptyMap()
    ): List<ContactMatch> {
        val rawNorm = normalizeText(query)
        if (rawNorm.isEmpty()) return emptyList()

        val queryNorm = resolveCustomAlias(rawNorm, customAliases)
            ?.let { normalizeText(it) }
            ?: expandAlias(rawNorm)
        val queryCompact = normalizeCompact(queryNorm)
        if (queryNorm.isEmpty() || queryCompact.isEmpty()) return emptyList()

        val queryTokens = queryNorm.split(' ').filter { it.isNotEmpty() }
        val queryPhoneticPrimary = indianPhoneticNormalize(queryCompact)
        val queryPhoneticTrimmed = stripTrailingVowels(queryPhoneticPrimary)
        val queryPhoneticSecondary = phoneticSecondary(queryCompact)

        val matches = ArrayList<ContactMatch>()
        for (contact in contactProvider.getContacts()) {
            val score = scoreContact(
                queryNorm = queryNorm,
                queryCompact = queryCompact,
                queryTokens = queryTokens,
                queryPhoneticPrimary = queryPhoneticPrimary,
                queryPhoneticTrimmed = queryPhoneticTrimmed,
                queryPhoneticSecondary = queryPhoneticSecondary,
                contact = contact
            )
            if (score >= minConfidence) {
                matches.add(ContactMatch(contact, score))
            }
        }

        return matches
            .sortedWith { a, b ->
                val diff = b.confidence - a.confidence
                when {
                    kotlin.math.abs(diff) <= 0.001 ->
                        tieBreakScore(b.contact).compareTo(tieBreakScore(a.contact))
                    diff > 0 -> 1
                    else -> -1
                }
            }
            .take(limit.coerceAtLeast(1))
    }

    private fun resolveCustomAlias(
        queryNorm: String,
        customAliases: Map<String, String>
    ): String? {
        if (customAliases.isEmpty()) return null
        for ((key, value) in customAliases) {
            if (normalizeText(key) == queryNorm && value.isNotBlank()) {
                return value
            }
        }
        return null
    }

    private fun scoreContact(
        queryNorm: String,
        queryCompact: String,
        queryTokens: List<String>,
        queryPhoneticPrimary: String,
        queryPhoneticTrimmed: String,
        queryPhoneticSecondary: String,
        contact: ContactEntry
    ): Double {
        val nameNorm = normalizeText(contact.displayName)
        if (nameNorm.isEmpty()) return 0.0

        val nameTokens = nameNorm.split(' ').filter { it.length >= 2 }
        val candidates = buildList {
            add(nameNorm)
            addAll(nameTokens)
        }.distinct()

        var best = 0.0
        for (cand in candidates) {
            val candCompact = normalizeCompact(cand)
            if (candCompact.isEmpty()) continue
            if (queryNorm == cand || queryCompact == candCompact) return 1.0

            val candPhoneticPrimary = indianPhoneticNormalize(candCompact)
            val candPhoneticTrimmed = stripTrailingVowels(candPhoneticPrimary)
            val candPhoneticSecondary = phoneticSecondary(candCompact)

            val phoneticExact = if (queryPhoneticPrimary == candPhoneticPrimary) {
                PHONETIC_EXACT_SCORE
            } else {
                0.0
            }
            val trimmedExact = if (queryPhoneticTrimmed.length >= 3 &&
                queryPhoneticTrimmed == candPhoneticTrimmed
            ) {
                TRIMMED_PHONETIC_EXACT_SCORE
            } else {
                0.0
            }
            val secondaryExact = if (queryPhoneticSecondary == candPhoneticSecondary) {
                SECONDARY_PHONETIC_EXACT_SCORE
            } else {
                0.0
            }

            val direct = normalizedLevenshtein(queryCompact, candCompact)
            val p1 = normalizedLevenshtein(queryPhoneticPrimary, candPhoneticPrimary) * PHONETIC_WEIGHT
            val pTrim = if (queryPhoneticTrimmed.length >= 3 && candPhoneticTrimmed.length >= 3) {
                normalizedLevenshtein(queryPhoneticTrimmed, candPhoneticTrimmed) * TRIMMED_PHONETIC_WEIGHT
            } else {
                0.0
            }
            val p2 = normalizedLevenshtein(queryPhoneticSecondary, candPhoneticSecondary) * SECONDARY_PHONETIC_WEIGHT
            val prefixScore = max(
                prefixOverlapScore(queryCompact, candCompact),
                prefixOverlapScore(queryPhoneticPrimary, candPhoneticPrimary)
            )

            val score = maxOf(
                direct,
                phoneticExact,
                trimmedExact,
                secondaryExact,
                p1,
                pTrim,
                p2,
                prefixScore
            )
            if (score > best) best = score
        }

        if (queryTokens.size > 1 && nameTokens.isNotEmpty()) {
            val tokenOverlap = tokenOverlapScore(queryTokens, nameTokens)
            if (tokenOverlap > best) best = tokenOverlap
        }

        return best
    }

    private fun prefixOverlapScore(a: String, b: String): Double {
        val minLen = min(a.length, b.length)
        val maxLen = max(a.length, b.length)
        if (minLen < 4 || maxLen == 0) return 0.0
        val ratio = minLen.toDouble() / maxLen.toDouble()
        if (ratio < MIN_PREFIX_RATIO) return 0.0
        return if (a.startsWith(b) || b.startsWith(a)) {
            (ratio * PREFIX_WEIGHT).coerceIn(0.0, 0.92)
        } else {
            0.0
        }
    }

    private fun tokenOverlapScore(queryTokens: List<String>, nameTokens: List<String>): Double {
        var matched = 0.0
        for (qt in queryTokens) {
            val qtPhon = indianPhoneticNormalize(qt)
            var bestTokenScore = 0.0
            for (nt in nameTokens) {
                val ntPhon = indianPhoneticNormalize(nt)
                val sim = max(
                    normalizedLevenshtein(qt, nt),
                    normalizedLevenshtein(qtPhon, ntPhon)
                )
                if (sim > bestTokenScore) bestTokenScore = sim
            }
            if (bestTokenScore >= TOKEN_MATCH_THRESHOLD) {
                matched += bestTokenScore
            }
        }
        return (matched / queryTokens.size.toDouble()) * TOKEN_OVERLAP_WEIGHT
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

    private fun phoneticSecondary(compact: String): String {
        // Collapses Indian b/v/w interchangeability (e.g. Vrinda/Brinda, Beeras/Veeras, Vikram/Bikram)
        return indianPhoneticNormalize(compact).replace("b", "v")
    }

    companion object {
        const val DEFAULT_MIN_CONFIDENCE = 0.72
        private const val PHONETIC_EXACT_SCORE = 0.97
        private const val TRIMMED_PHONETIC_EXACT_SCORE = 0.94
        private const val SECONDARY_PHONETIC_EXACT_SCORE = 0.93
        private const val PHONETIC_WEIGHT = 0.96
        private const val TRIMMED_PHONETIC_WEIGHT = 0.92
        private const val SECONDARY_PHONETIC_WEIGHT = 0.93
        private const val PREFIX_WEIGHT = 0.90
        private const val MIN_PREFIX_RATIO = 0.65
        private const val TOKEN_MATCH_THRESHOLD = 0.78
        private const val TOKEN_OVERLAP_WEIGHT = 0.95
        private val NON_ALNUM_SPACE_REGEX = Regex("[^a-z0-9\\s]")
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]")
        private val WHITESPACE_REGEX = Regex("\\s+")

        /**
         * Pure-Kotlin Indian-English phonetic normalization for noisy ASR transcripts.
         * Covers common Indic/English substitutions: bh->b, ph->f, dh->d, th->t, kh->k,
         * gh->g, jh->j, sh->s, ch->c, v/w->v, ee/ii->i, oo/uu->u, aa->a, ae/ai/ay->e,
         * y/i equivalence, z/j equivalence, and double-letter collapsing.
         */
        fun indianPhoneticNormalize(input: String): String {
            val compact = input.lowercase(Locale.ROOT).replace(NON_ALNUM_REGEX, "")
            if (compact.isEmpty()) return ""

            val substituted = compact
                .replace("bh", "b")
                .replace("ph", "f")
                .replace("dh", "d")
                .replace("th", "t")
                .replace("kh", "k")
                .replace("gh", "g")
                .replace("jh", "j")
                .replace("sh", "s")
                .replace("ch", "c")
                .replace("ee", "i")
                .replace("ii", "i")
                .replace("oo", "u")
                .replace("uu", "u")
                .replace("aa", "a")
                .replace("ae", "e")
                .replace("ai", "e")
                .replace("ay", "e")
                .replace('w', 'v')
                .replace('y', 'i')
                .replace('z', 'j')

            return collapseDuplicates(substituted)
        }

        /**
         * Strips trailing vowels for strings longer than 3 characters to tolerate
         * Indian-English schwa/vowel drop or addition (e.g. Priya/Priy, Gunjan/Gunjana).
         */
        fun stripTrailingVowels(normalized: String): String {
            if (normalized.length <= 3) return normalized
            var end = normalized.length
            while (end > 3 && normalized[end - 1] in "aeiou") {
                end--
            }
            return normalized.substring(0, end)
        }

        private fun collapseDuplicates(input: String): String {
            if (input.length <= 1) return input
            val sb = StringBuilder(input.length)
            var prev = input[0]
            sb.append(prev)
            for (i in 1 until input.length) {
                val curr = input[i]
                if (curr != prev) {
                    sb.append(curr)
                    prev = curr
                }
            }
            return sb.toString()
        }

        fun normalizedLevenshtein(a: String, b: String): Double {
            if (a == b) return 1.0
            val maxLen = max(a.length, b.length)
            if (maxLen == 0) return 0.0
            val dist = levenshteinDistance(a, b)
            return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
        }

        /**
         * Explicit Indian-accent ASR mis-transcription aliases mapped to canonical contact keywords
         * pulled from the user's phonebook (same strategy used for Mochy & BitChord).
         */
        val CONTACT_ALIAS_MAP: Map<String, String> = mapOf(
            // Gungun
            "gunjan" to "gungun", "gun gun" to "gungun", "gungoon" to "gungun", "goon goon" to "gungun", "gungan" to "gungun",
            // Berus (Abhijeet)
            "beeras" to "berus", "beerus" to "berus", "verus" to "berus", "beras" to "berus", "birus" to "berus",
            "abijeet" to "abhijeet", "abhijit" to "abhijeet", "avijeet" to "abhijeet", "abi jeet" to "abhijeet",
            // Hargun
            "hargoon" to "hargun", "har gun" to "hargun", "argun" to "hargun", "hair gun" to "hargun", "hargon" to "hargun",
            // Vrinda Sharma
            "brinda" to "vrinda", "vrenda" to "vrinda", "vrindaa" to "vrinda", "bhrinda" to "vrinda", "v rinda" to "vrinda",
            // Sunayana Anand (Jasmine)
            "jasmin" to "jasmine", "jazmin" to "jasmine", "jazmine" to "jasmine", "yasmin" to "jasmine",
            "sunaina" to "sunayana", "sunayna" to "sunayana", "sunayanaa" to "sunayana",
            // Uranium (Bhavesh)
            "bavesh" to "bhavesh", "bhawesh" to "bhavesh", "baves" to "bhavesh",
            // Other high-confusion Indian names from phonebook
            "bavlin" to "bavleen", "bhavleen" to "bavleen", "vavleen" to "bavleen",
            "divprit" to "divpreet", "devpreet" to "divpreet", "div preet" to "divpreet",
            "sahajpreet" to "sehajpreet", "sehaj prit" to "sehajpreet", "sajpreet" to "sehajpreet",
            "prabjot" to "prabhjot", "prab jot" to "prabhjot", "prabjyot" to "prabhjot",
            "toshani" to "toushanni", "toushani" to "toushanni", "tushani" to "toushanni",
            "shresth" to "shersth", "sresth" to "shersth", "shrest" to "shersth",
            "sudiksha" to "sudeeksha", "sudeksha" to "sudeeksha", "sudeeksa" to "sudeeksha",
            "rudraksi" to "rudrakshi", "rudraksh" to "rudrakshi",
            "samadrit" to "samadrita", "samadreet" to "samadrita",
            "sanskar" to "sanskaar", "sans car" to "sanskaar",
            "shwetansu" to "shwetanshu", "swetanshu" to "shwetanshu",
            "shubangi" to "shubhangi", "subhangi" to "shubhangi",
            "prashoon" to "prashun", "prasun" to "prashun",
            "pratyoosh" to "pratyush", "pratiyush" to "pratyush",
            "rhythm" to "ridham", "ridam" to "ridham",
            "sayansh" to "saiansh", "sai ansh" to "saiansh",
            "sambav" to "sambhav", "sambhava" to "sambhav",
            "suhan" to "suhaan", "soohan" to "suhaan",
            "udaant" to "udant", "udanth" to "udant",
            "ujwal" to "ujjwal", "ujjal" to "ujjwal",
            "vyome" to "vyom", "viom" to "vyom", "biyot" to "vyom",
            "gitangi" to "geetangi", "gitanjali" to "geetangi", "geetangy" to "geetangi",
            "dairya" to "dhairya", "dhairia" to "dhairya", "dheriya" to "dhairya",
            "dhruve" to "dhruv", "dhruw" to "dhruv", "druv" to "dhruv",
            "neelaksha" to "neelaksh", "nilaksh" to "neelaksh", "nilax" to "neelaksh",
            "mitanshee" to "mitanshi", "mitansi" to "mitanshi",
            "lovelin" to "loveleen", "lovleen" to "loveleen", "love leen" to "loveleen",
            "lavia" to "lavya", "labya" to "lavya",
            "lakshya" to "lakshay", "lakshy" to "lakshay", "laxay" to "lakshay",
            "kartikeya" to "kartikay", "kartike" to "kartikay", "karthikay" to "kartikay",
            "devesh" to "divesh", "diwesh" to "divesh",
            "deepinder" to "deepender", "dipender" to "deepender", "dipendar" to "deepender",
            "atharwa" to "atharva", "atarva" to "atharva", "atharv" to "atharva",
            "atishay" to "atishya", "atisya" to "atishya",
            "gurpreet" to "gurarpit", "gurarpeet" to "gurarpit"
        )

        fun expandAlias(query: String): String {
            val normalized = query.lowercase(Locale.ROOT).trim()
            return CONTACT_ALIAS_MAP[normalized] ?: normalized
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
    }
}
