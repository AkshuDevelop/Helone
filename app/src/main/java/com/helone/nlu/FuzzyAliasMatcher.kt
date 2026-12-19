package com.helone.nlu

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Represents a launchable application installed on the device.
 */
data class InstalledApp(
    val packageName: String,
    val label: String
)

/**
 * Provides the list of launchable applications installed on the device.
 */
interface InstalledAppProvider {
    fun getInstalledApps(): List<InstalledApp>
}

/**
 * Queries Android [PackageManager] for launchable applications.
 */
class PackageManagerAppProvider(
    private val context: Context
) : InstalledAppProvider {

    override fun getInstalledApps(): List<InstalledApp> {
        val packageManager = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }

        return resolveInfos
            .mapNotNull { resolveInfo ->
                val packageName = resolveInfo.activityInfo?.packageName ?: return@mapNotNull null
                val rawLabel = resolveInfo.loadLabel(packageManager).toString().trim()
                InstalledApp(
                    packageName = packageName,
                    label = rawLabel.ifEmpty { packageName }
                )
            }
            .distinctBy { it.packageName }
    }
}

/**
 * Result of a fuzzy application lookup containing the matched [app] and similarity [confidence].
 */
data class MatchResult(
    val app: InstalledApp,
    val confidence: Double
)

/**
 * Resolves spoken app queries to installed apps using Normalized Levenshtein similarity
 * combined with phonetic normalization and core app alias sets.
 *
 * Returns `null` whenever the best confidence score falls below [minConfidence].
 */
class FuzzyAliasMatcher(
    private val appProvider: InstalledAppProvider,
    private val minConfidence: Double = DEFAULT_MIN_CONFIDENCE
) {

    /**
     * Matches [query] against installed apps and returns the highest-scoring [MatchResult]
     * meeting [minConfidence], or `null` if no candidate reaches the threshold.
     */
    fun match(query: String): MatchResult? {
        val rawNorm = normalizeText(query)
        val queryNorm = stripTrailingFillers(rawNorm)
        val queryCompact = normalizeCompact(queryNorm)
        if (queryNorm.isEmpty() || queryCompact.isEmpty()) {
            return null
        }
        val queryPhonetic = phoneticNormalize(queryNorm)

        var bestResult: MatchResult? = null
        for (app in appProvider.getInstalledApps()) {
            val aliases = aliasesFor(app)
            var bestAppScore = 0.0
            for (alias in aliases) {
                val score = scoreAlias(queryNorm, queryCompact, queryPhonetic, alias)
                if (score > bestAppScore) {
                    bestAppScore = score
                }
                if (bestAppScore >= 1.0) break
            }

            if (bestAppScore >= minConfidence && (bestResult == null || bestAppScore > bestResult.confidence)) {
                bestResult = MatchResult(app = app, confidence = bestAppScore)
            }
        }

        return bestResult
    }

    private fun stripTrailingFillers(normalized: String): String {
        var tokens = normalized.split(' ').filter { it.isNotEmpty() }
        while (tokens.size > 1) {
            val lastTwo = if (tokens.size >= 2) "${tokens[tokens.size - 2]} ${tokens.last()}" else ""
            if (lastTwo in TRAILING_FILLER_PHRASES) {
                tokens = tokens.dropLast(2)
            } else if (tokens.last() in TRAILING_FILLER_WORDS) {
                tokens = tokens.dropLast(1)
            } else {
                break
            }
        }
        return tokens.joinToString(" ")
    }

    private fun aliasesFor(app: InstalledApp): List<String> {
        val lowerLabel = app.label.lowercase(Locale.ROOT)
        val pkg = app.packageName.lowercase(Locale.ROOT)
        val coreAliases = when {
            pkg == GOOGLE_MAPS_PACKAGE ||
                pkg == GOOGLE_MAPS_MORPHE_PACKAGE ||
                pkg.startsWith("$GOOGLE_MAPS_PACKAGE.") ||
                lowerLabel.contains("google maps") -> MAPS_ALIASES
            lowerLabel.contains("bitchord") || pkg == "com.music.bitchord" -> BITCHORD_ALIASES
            lowerLabel.contains("mochy") || lowerLabel.contains("mochi") || pkg == "com.mochy.mochymusic" -> MOCHY_ALIASES
            else -> PACKAGE_ALIASES[pkg].orEmpty()
        }
        return (coreAliases + app.label).distinct()
    }

    private fun scoreAlias(
        queryNorm: String,
        queryCompact: String,
        queryPhonetic: String,
        alias: String
    ): Double {
        val aliasNorm = normalizeText(alias)
        val aliasCompact = normalizeCompact(alias)
        val aliasPhonetic = phoneticNormalize(alias)

        if (aliasCompact.isEmpty()) return 0.0
        if (queryNorm == aliasNorm || queryCompact == aliasCompact) return 1.0

        val spacedSimilarity = normalizedLevenshtein(queryNorm, aliasNorm)
        val compactSimilarity = normalizedLevenshtein(queryCompact, aliasCompact)
        val phoneticSimilarity = if (queryPhonetic.isNotEmpty() && aliasPhonetic.isNotEmpty()) {
            normalizedLevenshtein(queryPhonetic, aliasPhonetic) * PHONETIC_WEIGHT
        } else {
            0.0
        }

        return max(max(spacedSimilarity, compactSimilarity), phoneticSimilarity)
    }

    internal fun normalizeText(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace(NON_ALNUM_SPACE_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    internal fun normalizeCompact(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace(NON_ALNUM_REGEX, "")

    internal fun phoneticNormalize(input: String): String {
        val compact = normalizeCompact(input)
        if (compact.isEmpty()) return ""
        return compact
            .replace("ch", "k")
            .replace("sh", "s")
            .replace("ph", "f")
            .replace("ck", "k")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("bh", "b")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("ey", "i")
            .replace("y", "i")
            .replace("w", "v")
    }

    internal fun normalizedLevenshtein(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 0.0
        val distance = levenshteinDistance(a, b)
        return (1.0 - distance.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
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
                val substitutionCost = if (aChar == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + substitutionCost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }

        return prev[b.length]
    }

    companion object {
        const val DEFAULT_MIN_CONFIDENCE = 0.72
        private const val PHONETIC_WEIGHT = 0.95
        private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val GOOGLE_MAPS_MORPHE_PACKAGE = "com.google.android.apps.maps.morphe"

        private val NON_ALNUM_SPACE_REGEX = Regex("[^a-z0-9\\s]")
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]")
        private val WHITESPACE_REGEX = Regex("\\s+")

        private val MAPS_ALIASES = listOf(
            "maps", "google maps", "map", "google map", "navigation", "max", "maths"
        )
        private val BITCHORD_ALIASES = listOf(
            "bitchord", "bichord", "bitcord", "bit chord", "be chord", "bit chard",
            "bitcoin", "bitchute", "bit chute", "bit short", "bit shot",
            "bit code", "bit cord", "bit card", "pit card", "bit chart", "big chord",
            "big card", "beat chord", "bet chord", "bichat"
        )
        private val MOCHY_ALIASES = listOf(
            "mochy", "mochi", "moki", "maki", "mokey", "mokee", "mochy music",
            "mochi music", "machi", "maachi", "moji", "moti", "muchy",
            "muchi", "mokshi", "moshy", "moshi", "mosi", "moci",
            "mitchie", "mochee", "mochie", "mocha", "mooch", "moochy",
            "moochi", "mukhi", "mooki", "mooky", "marchi", "morchi"
        )
        private val PACKAGE_ALIASES: Map<String, List<String>> = mapOf(
            "app.morphe.android.youtube" to listOf("youtube", "you tube", "utube", "u tube", "yt", "yootube"),
            "com.google.android.youtube" to listOf("youtube", "you tube", "utube", "u tube", "yt", "yootube"),
            "com.whatsapp" to listOf("whatsapp", "whats app", "what's app", "whats up", "watts up", "watsapp", "wats app", "watts app", "whatsap"),
            "com.instagram.android" to listOf("instagram", "insta", "instagraam", "insta gram", "instagarm"),
            "com.exteragram.messenger" to listOf("telegram", "exteragram", "extera", "extra gram", "tele gram"),
            "com.discord" to listOf("discord", "dis cord", "discod", "this cord"),
            "com.snapchat.android" to listOf("snapchat", "snap chat", "snap"),
            "com.reddit.frontpage" to listOf("reddit", "red it", "read it", "redit"),
            "com.oplus.dialer" to listOf("odialer", "o dialer", "dialer", "phone"),
            "com.truecaller" to listOf("truecaller", "true caller", "tru caller", "true color"),
            "com.google.android.apps.nbu.paisa.user" to listOf("gpay", "g pay", "google pay", "tez", "ji pay", "j pay"),
            "com.phonepe.app" to listOf("phonepe", "phone pe", "phone pay", "fonpe", "phone p"),
            "net.one97.paytm" to listOf("paytm", "pay tm", "pay team", "pay time", "patiem"),
            "com.grofers.customerapp" to listOf("blinkit", "blink it", "grofers", "blanket", "blink et"),
            "com.zeptoconsumerapp" to listOf("zepto", "zep to", "septo", "zeptow"),
            "com.application.zomato" to listOf("zomato", "zo mato", "tomato", "zomatto"),
            "in.swiggy.android" to listOf("swiggy", "swigy", "sweegy", "swigi"),
            "in.swiggy.android.instamart" to listOf("instamart", "insta mart", "swiggy instamart"),
            "com.ubercab" to listOf("uber", "oober", "ubar"),
            "com.rapido.passenger" to listOf("rapido", "ra pido", "rapedo", "rapid o"),
            "in.amazon.mshop.android.shopping" to listOf("amazon", "amezon", "amazen"),
            "com.flipkart.android" to listOf("flipkart", "flip kart", "flipcart", "flip card"),
            "com.myntra.android" to listOf("myntra", "mintra", "mantra"),
            "com.bigbasket.mobileapp" to listOf("bigbasket", "big basket", "bb"),
            "com.netflix.mediaclient" to listOf("netflix", "net flix", "netflicks"),
            "in.startv.hotstar" to listOf("hotstar", "hot star", "jiohotstar", "jio hotstar", "disney hotstar"),
            "com.stremio.one" to listOf("stremio", "streamio", "stream io", "stremo"),
            "org.videolan.vlc" to listOf("vlc", "vlc player", "v l c", "we l c"),
            "com.android.chrome" to listOf("chrome", "google chrome", "crome", "krome"),
            "com.brave.browser" to listOf("brave", "brave browser", "braive"),
            "com.google.android.gm" to listOf("gmail", "g mail", "mail", "email", "ji mail"),
            "com.oplus.camera" to listOf("camera", "camra", "cam"),
            "com.agc.gcam91" to listOf("gcam", "g cam", "google camera"),
            "com.coloros.gallery3d" to listOf("gallery", "photos"),
            "app.morphe.android.apps.photos" to listOf("photos", "google photos"),
            "com.coloros.alarmclock" to listOf("clock", "alarm", "alarms", "timer"),
            "com.coloros.calculator" to listOf("calculator", "calc", "calci"),
            "com.coloros.weather2" to listOf("weather", "whether"),
            "com.android.settings" to listOf("settings", "setting"),
            "com.anthropic.claude" to listOf("claude", "cloud", "claud"),
            "com.openai.chatgpt" to listOf("chatgpt", "chat gpt", "gpt"),
            "com.google.android.apps.bard" to listOf("gemini", "gemeni", "jimini"),
            "com.deepseek.chat" to listOf("deepseek", "deep seek"),
            "com.digilocker.android" to listOf("digilocker", "digi locker"),
            "com.nic.mparivahan" to listOf("mparivahan", "parivahan", "m parivahan"),
            "com.tvsm.connect" to listOf("tvs", "tvs connect", "t v s"),
            "com.hero.iot" to listOf("hero", "hero app")
        )
        private val TRAILING_FILLER_PHRASES = setOf(
            "for me", "right now", "on my phone", "on phone"
        )
        private val TRAILING_FILLER_WORDS = setOf(
            "please", "now", "app", "application", "bro", "buddy", "man"
        )
    }
}
