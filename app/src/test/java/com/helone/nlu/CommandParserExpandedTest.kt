package com.helone.nlu

import com.helone.core.VoiceIntent
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class CommandParserExpandedTest {

    private lateinit var parser: CommandParser

    @Before
    fun setUp() {
        val emptyProvider = object : InstalledAppProvider {
            override fun getInstalledApps(): List<InstalledApp> = emptyList()
        }
        parser = CommandParser(FuzzyAliasMatcher(emptyProvider))
    }

    @Test
    fun parsesVolumeUpVariants() {
        listOf(
            "volume up",
            "increase volume",
            "increase the volume",
            "louder",
            "hey helone turn up volume please"
        ).forEach { phrase ->
            assertEquals("Expected VolumeUp for '$phrase'", VoiceIntent.VolumeUp, parser.parse(phrase))
        }
    }

    @Test
    fun parsesVolumeDownVariants() {
        listOf(
            "volume down",
            "lower volume",
            "decrease volume",
            "quieter",
            "softer",
            "turn volume down please"
        ).forEach { phrase ->
            assertEquals("Expected VolumeDown for '$phrase'", VoiceIntent.VolumeDown, parser.parse(phrase))
        }
    }

    @Test
    fun parsesMuteMediaVariants() {
        listOf("mute", "mute media", "mute audio", "mute volume", "silent").forEach { phrase ->
            assertEquals("Expected MuteMedia for '$phrase'", VoiceIntent.MuteMedia, parser.parse(phrase))
        }
    }

    @Test
    fun parsesBatteryStatusVariants() {
        listOf(
            "battery",
            "battery status",
            "battery percentage",
            "what's the battery",
            "how much battery"
        ).forEach { phrase ->
            assertEquals("Expected BatteryStatus for '$phrase'", VoiceIntent.BatteryStatus, parser.parse(phrase))
        }
    }

    @Test
    fun parsesCurrentTimeVariants() {
        listOf(
            "what's the time",
            "tell me the time",
            "what time is it",
            "current time"
        ).forEach { phrase ->
            assertEquals("Expected CurrentTime for '$phrase'", VoiceIntent.CurrentTime, parser.parse(phrase))
        }
    }

    @Test
    fun parsesNavigateToVariants() {
        assertEquals(VoiceIntent.NavigateTo("home"), parser.parse("navigate to home"))
        assertEquals(VoiceIntent.NavigateTo("home"), parser.parse("Take me home"))
        assertEquals(VoiceIntent.NavigateTo("home"), parser.parse("take me to home"))
        assertEquals(VoiceIntent.NavigateTo("home"), parser.parse("go home"))
        assertEquals(VoiceIntent.NavigateTo("home"), parser.parse("navigate home"))
        assertEquals(VoiceIntent.NavigateTo("college"), parser.parse("take me to college"))
        assertEquals(VoiceIntent.NavigateTo("work"), parser.parse("drive to work"))
        assertEquals(VoiceIntent.NavigateTo("work"), parser.parse("go to work"))
        assertEquals(VoiceIntent.NavigateTo("home"), parser.parse("head home"))
        assertEquals(VoiceIntent.NavigateTo("mg road"), parser.parse("directions to MG Road"))
        assertEquals(VoiceIntent.NavigateTo("nearest petrol pump"), parser.parse("take me to nearest petrol pump please"))
        assertEquals(VoiceIntent.NavigateTo("office"), parser.parse("route to office"))
    }

    @Test
    fun parsesOpenGeminiVariants() {
        listOf(
            "open gemini",
            "ask gemini",
            "ask gemini what is the weather",
            "launch gemini",
            "hey gemini"
        ).forEach { phrase ->
            assertEquals("Expected OpenGemini for '$phrase'", VoiceIntent.OpenGemini, parser.parse(phrase))
        }
    }

    @Test
    fun parsesFlashlightToggleVariants() {
        listOf("flashlight on", "torch on", "turn on flashlight", "switch on torch").forEach { phrase ->
            assertEquals(
                "Expected ToggleFlashlight(true) for '$phrase'",
                VoiceIntent.ToggleFlashlight(true),
                parser.parse(phrase)
            )
        }
        listOf("flashlight off", "torch off", "turn off the flashlight", "switch off torch").forEach { phrase ->
            assertEquals(
                "Expected ToggleFlashlight(false) for '$phrase'",
                VoiceIntent.ToggleFlashlight(false),
                parser.parse(phrase)
            )
        }
    }

    @Test
    fun parsesEndCallExpandedVariants() {
        listOf("cut the call", "cut call", "disconnect", "drop the call", "hang up the call").forEach { phrase ->
            assertEquals("Expected EndCall for '$phrase'", VoiceIntent.EndCall, parser.parse(phrase))
        }
    }

    @Test
    fun parsesCallbackLastCallerVariants() {
        listOf("call back", "callback", "redial", "call last caller").forEach { phrase ->
            assertEquals("Expected CallbackLastCaller for '$phrase'", VoiceIntent.CallbackLastCaller, parser.parse(phrase))
        }
    }

    @Test
    fun parsesReadLastNotificationVariants() {
        listOf("read message", "read notification", "what did they say").forEach { phrase ->
            assertEquals("Expected ReadLastNotification for '$phrase'", VoiceIntent.ReadLastNotification, parser.parse(phrase))
        }
    }

    @Test
    fun parsesSetAlarmVariants() {
        assertEquals(VoiceIntent.SetAlarm(7, 0), parser.parse("set alarm for 7 am"))
        assertEquals(VoiceIntent.SetAlarm(6, 30), parser.parse("wake me up at 6:30 am"))
        assertEquals(VoiceIntent.SetAlarm(20, 0), parser.parse("alarm 8 pm"))
        assertEquals(VoiceIntent.SetAlarm(0, 15), parser.parse("set alarm for 12:15 am"))
    }

    @Test
    fun parsesReplyMessageVariants() {
        assertEquals(
            VoiceIntent.ReplyMessage("whatsapp", "on my way"),
            parser.parse("reply to whatsapp on my way")
        )
        assertEquals(
            VoiceIntent.ReplyMessage("", "reaching in 10 minutes"),
            parser.parse("reply reaching in 10 minutes")
        )
    }

    @Test
    fun expandsCommandAliasesBeforeParsing() {
        val aliases = mapOf("heading home" to "navigate to home")
        assertEquals(VoiceIntent.NavigateTo("home"), parser.parse("heading home", aliases))
    }
}
