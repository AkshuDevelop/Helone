package com.helone.nlu

import com.helone.actions.ContactEntry
import com.helone.actions.ContactProvider
import com.helone.actions.ContactResolver
import com.helone.core.VoiceIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CommandParserTest {

    private lateinit var appProvider: FakeInstalledAppProvider
    private lateinit var matcher: FuzzyAliasMatcher
    private lateinit var parser: CommandParser

    @Before
    fun setUp() {
        appProvider = FakeInstalledAppProvider(
            listOf(
                InstalledApp(packageName = "com.google.android.apps.maps.morphe", label = "Maps"),
                InstalledApp(packageName = "com.example.bitchord", label = "BitChord"),
                InstalledApp(packageName = "com.example.mochy", label = "Mochy Music"),
                InstalledApp(packageName = "com.instagram.android", label = "Instagram"),
                InstalledApp(packageName = "com.whatsapp", label = "WhatsApp"),
                InstalledApp(packageName = "com.google.android.apps.nbu.paisa.user", label = "GPay"),
                InstalledApp(packageName = "com.grofers.customerapp", label = "Blinkit")
            )
        )
        matcher = FuzzyAliasMatcher(appProvider)
        parser = CommandParser(matcher)
    }

    @Test
    fun `open moki resolves to Mochy Music`() {
        assertEquals(
            VoiceIntent.OpenApp("com.example.mochy", "Mochy Music"),
            parser.parse("open moki")
        )
    }

    @Test
    fun `open bichord resolves to BitChord`() {
        assertEquals(
            VoiceIntent.OpenApp("com.example.bitchord", "BitChord"),
            parser.parse("open bichord")
        )
    }

    @Test
    fun `open maps resolves to Google Maps`() {
        assertEquals(
            VoiceIntent.OpenApp("com.google.android.apps.maps.morphe", "Maps"),
            parser.parse("open maps")
        )
    }

    @Test
    fun `launch and start verbs and phonetic variants resolve accurately`() {
        val mochy = VoiceIntent.OpenApp("com.example.mochy", "Mochy Music")
        val bitChord = VoiceIntent.OpenApp("com.example.bitchord", "BitChord")
        val maps = VoiceIntent.OpenApp("com.google.android.apps.maps.morphe", "Maps")

        assertEquals(mochy, parser.parse("launch moki"))
        assertEquals(mochy, parser.parse("open mochy"))
        assertEquals(mochy, parser.parse("open mochi"))
        assertEquals(mochy, parser.parse("open mokey"))
        assertEquals(mochy, parser.parse("open mokee"))
        assertEquals(mochy, parser.parse("open mocha"))
        assertEquals(mochy, parser.parse("open moshi"))
        assertEquals(mochy, parser.parse("can you open mochi for me"))

        assertEquals(bitChord, parser.parse("start bit chord"))
        assertEquals(bitChord, parser.parse("open be chord"))
        assertEquals(bitChord, parser.parse("open bit chard"))
        assertEquals(bitChord, parser.parse("Open Bitcoin."))
        assertEquals(bitChord, parser.parse("Open Big Card."))
        assertEquals(bitChord, parser.parse("open bitchute"))
        assertEquals(bitChord, parser.parse("hey please open bit short"))

        assertEquals(
            VoiceIntent.OpenApp("com.instagram.android", "Instagram"),
            parser.parse("Open Instagram for me")
        )
        assertEquals(
            VoiceIntent.OpenApp("com.whatsapp", "WhatsApp"),
            parser.parse("switch to WhatsApp please")
        )
        assertEquals(
            VoiceIntent.OpenApp("com.google.android.apps.nbu.paisa.user", "GPay"),
            parser.parse("open g pay")
        )
        assertEquals(
            VoiceIntent.OpenApp("com.grofers.customerapp", "Blinkit"),
            parser.parse("open blanket")
        )

        assertEquals(maps, parser.parse("open google maps"))
        assertEquals(maps, parser.parse("Open Maps!"))
    }

    @Test
    fun `stop and cancel commands take strict priority`() {
        assertEquals(VoiceIntent.Cancel, parser.parse("stop"))
        assertEquals(VoiceIntent.Cancel, parser.parse("cancel"))
        assertEquals(VoiceIntent.Cancel, parser.parse("open maps stop"))
        assertEquals(VoiceIntent.Cancel, parser.parse("open maps, cancel!"))
        assertEquals(VoiceIntent.Cancel, parser.parse("never mind"))
        assertEquals(VoiceIntent.Cancel, parser.parse("nevermind"))
        assertEquals(VoiceIntent.Cancel, parser.parse("abort"))
    }

    @Test
    fun `substring stop inside another word does not trigger cancel`() {
        assertEquals(VoiceIntent.Unknown, parser.parse("open stopwatch"))
    }

    @Test
    fun `call control commands map to expected intents`() {
        assertEquals(VoiceIntent.AnswerCall, parser.parse("answer"))
        assertEquals(VoiceIntent.AnswerCall, parser.parse("answer call"))
        assertEquals(VoiceIntent.AnswerCall, parser.parse("answer the call"))
        assertEquals(VoiceIntent.AnswerCall, parser.parse("pick up"))
        assertEquals(VoiceIntent.AnswerCall, parser.parse("accept"))
        assertEquals(VoiceIntent.AnswerCall, parser.parse("accept call"))

        assertEquals(VoiceIntent.DeclineCall, parser.parse("decline"))
        assertEquals(VoiceIntent.DeclineCall, parser.parse("decline call"))
        assertEquals(VoiceIntent.DeclineCall, parser.parse("reject"))
        assertEquals(VoiceIntent.DeclineCall, parser.parse("reject call"))
        assertEquals(VoiceIntent.DeclineCall, parser.parse("ignore"))
        assertEquals(VoiceIntent.DeclineCall, parser.parse("ignore call"))

        assertEquals(VoiceIntent.EndCall, parser.parse("end call"))
        assertEquals(VoiceIntent.EndCall, parser.parse("hang up"))
        assertEquals(VoiceIntent.EndCall, parser.parse("cut call"))
        assertEquals(VoiceIntent.EndCall, parser.parse("disconnect"))
    }

    @Test
    fun `gibberish and blank inputs return Unknown`() {
        assertEquals(VoiceIntent.Unknown, parser.parse("open zxqpwrt"))
        assertEquals(VoiceIntent.Unknown, parser.parse("asdfghjkl"))
        assertEquals(VoiceIntent.Unknown, parser.parse(""))
        assertEquals(VoiceIntent.Unknown, parser.parse("   "))
        assertEquals(VoiceIntent.Unknown, parser.parse("open"))
    }

    @Test
    fun `fuzzy matcher enforces minimum confidence and indexes general apps`() {
        val mokiMatch = matcher.match("moki")
        assertNotNull(mokiMatch)
        assertEquals("com.example.mochy", mokiMatch?.app?.packageName)
        assertTrue((mokiMatch?.confidence ?: 0.0) >= FuzzyAliasMatcher.DEFAULT_MIN_CONFIDENCE)

        val bichordMatch = matcher.match("bichord")
        assertNotNull(bichordMatch)
        assertEquals("com.example.bitchord", bichordMatch?.app?.packageName)
        assertTrue((bichordMatch?.confidence ?: 0.0) >= FuzzyAliasMatcher.DEFAULT_MIN_CONFIDENCE)

        assertNull(matcher.match("zxqpwrt"))
        assertNull(matcher.match(""))

        val generalMatcher = FuzzyAliasMatcher(
            FakeInstalledAppProvider(
                listOf(InstalledApp(packageName = "com.spotify.music", label = "Spotify"))
            )
        )
        val spotifyMatch = generalMatcher.match("spotifi")
        assertNotNull(spotifyMatch)
        assertEquals("com.spotify.music", spotifyMatch?.app?.packageName)
        assertNull(generalMatcher.match("unrelated"))
    }

    @Test
    fun `media playback seek and song search commands parse accurately`() {
        assertEquals(VoiceIntent.NextTrack, parser.parse("change song for me"))
        assertEquals(VoiceIntent.NextTrack, parser.parse("play the next song for me"))
        assertEquals(VoiceIntent.NextTrack, parser.parse("change this entire song"))
        assertEquals(VoiceIntent.NextTrack, parser.parse("play a different song"))
        assertEquals(VoiceIntent.PreviousTrack, parser.parse("previous song"))
        assertEquals(VoiceIntent.PauseMedia, parser.parse("pause music"))
        assertEquals(VoiceIntent.PauseMedia, parser.parse("stop music"))
        assertEquals(VoiceIntent.ResumeMedia, parser.parse("resume music"))
        assertEquals(VoiceIntent.SeekRelative(-10), parser.parse("rewind 10 seconds"))
        assertEquals(VoiceIntent.SeekRelative(10), parser.parse("forward 10 seconds"))
        assertEquals(VoiceIntent.SeekRelative(-15), parser.parse("skip back 15 seconds"))
        assertEquals(VoiceIntent.SeekRelative(10), parser.parse("fast forward"))
        assertEquals(VoiceIntent.PlayQuery("hindi song"), parser.parse("play some Hindi song"))
        assertEquals(VoiceIntent.PlayQuery("punjabi song"), parser.parse("play Punjabi song"))
    }

    @Test
    fun `contact calling parses and resolves Indian contact names`() {
        assertEquals(VoiceIntent.CallContact("gunjan"), parser.parse("call Gunjan"))
        assertEquals(VoiceIntent.CallContact("vrinda"), parser.parse("call Vrinda please"))

        val resolver = ContactResolver(
            object : ContactProvider {
                override fun getContacts(): List<ContactEntry> = listOf(
                    ContactEntry("Gunjan Sharma", "+919811111111"),
                    ContactEntry("Vrinda", "+919822222222"),
                    ContactEntry("Hargun", "+919833333333"),
                    ContactEntry("Beeras", "+919844444444"),
                    ContactEntry("Jasmin", "+919855555555")
                )
            }
        )

        assertEquals("Gunjan Sharma", resolver.resolve("Gunjun")?.contact?.displayName)
        assertEquals("Vrinda", resolver.resolve("Brinda")?.contact?.displayName)
        assertEquals("Hargun", resolver.resolve("Hargoon")?.contact?.displayName)
        assertEquals("Beeras", resolver.resolve("Veeras")?.contact?.displayName)
        assertEquals("Jasmin", resolver.resolve("Jasmine")?.contact?.displayName)
        assertNull(resolver.resolve("zxqpwrt"))
    }

    private class FakeInstalledAppProvider(
        private val apps: List<InstalledApp>
    ) : InstalledAppProvider {
        override fun getInstalledApps(): List<InstalledApp> = apps
    }
}
