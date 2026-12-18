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
}
