package com.helone.nlu

import com.helone.core.CommandInterpreter
import com.helone.core.VoiceIntent
import java.util.Locale

/**
 * Deterministic grammar-based NLU parser mapping voice transcripts to [VoiceIntent].
 *
 * Enforces strict priority order:
 * 1. Media-stop phrases (`stop music` -> PauseMedia) vs hard `stop`/`cancel` -> Cancel
 * 2. Incoming/active call control (answer / decline / end call)
 * 3. Outgoing contact calling (`call <name>`)
 * 4. Relative media seeking (`rewind 10 seconds`, `forward 10 seconds`)
 * 5. Media track/playback controls (`next song`, `change song`, `previous song`, `pause`, `resume`)
 * 6. Song/genre search (`play some Hindi song`, `play Punjabi song`)
 * 7. App launch commands (`open`, `switch to`, `launch`, etc.) via [FuzzyAliasMatcher]
 * 8. Fallback to [VoiceIntent.Unknown]
 */
class CommandParser(
    private val aliasMatcher: FuzzyAliasMatcher
) : CommandInterpreter {

    override fun parse(transcript: String): VoiceIntent = parse(transcript, emptyMap())

    fun parse(transcript: String, commandAliases: Map<String, String> = emptyMap()): VoiceIntent {
        val cleaned = normalizeTranscript(transcript)
        if (cleaned.isEmpty()) {
            return VoiceIntent.Unknown
        }

        val normalizedRaw = stripLeadingFiller(cleaned)
        if (normalizedRaw.isEmpty()) {
            return VoiceIntent.Unknown
        }

        val normalized = if (commandAliases.isNotEmpty()) {
            val lookup = commandAliases.entries.firstOrNull { (k, _) ->
                normalizeTranscript(k) == normalizedRaw
            }?.value
            if (lookup != null) normalizeTranscript(lookup) else normalizedRaw
        } else {
            normalizedRaw
        }

        if (normalized in PAUSE_PHRASES) {
            return VoiceIntent.PauseMedia
        }

        val tokens = normalized.split(' ')
        if (normalized in CANCEL_PHRASES || tokens.any { it in CANCEL_WORDS }) {
            return VoiceIntent.Cancel
        }

        when (normalized) {
            in ANSWER_PHRASES -> return VoiceIntent.AnswerCall
            in DECLINE_PHRASES -> return VoiceIntent.DeclineCall
            in END_CALL_PHRASES -> return VoiceIntent.EndCall
            in CALLBACK_PHRASES -> return VoiceIntent.CallbackLastCaller
            in READ_NOTIFICATION_PHRASES -> return VoiceIntent.ReadLastNotification
        }

        parseSetAlarm(normalized)?.let { return it }
        parseReplyMessage(normalized)?.let { return it }

        val callTarget = CALL_COMMAND_REGEX.matchEntire(normalized)?.groupValues?.getOrNull(2)?.trim()
        if (!callTarget.isNullOrEmpty()) {
            val contactQuery = stripTrailingPolite(callTarget)
            if (contactQuery.isNotEmpty()) {
                return VoiceIntent.CallContact(contactQuery)
            }
        }

        parseSeekIntent(normalized)?.let { return it }

        val mediaClean = stripTrailingPolite(normalized)
        when (mediaClean) {
            "stay listening", "keep listening", "always listen" -> return VoiceIntent.StayListening
            "music mode", "hifi mode", "hi fi mode" -> return VoiceIntent.MusicMode
            in VOLUME_UP_PHRASES -> return VoiceIntent.VolumeUp
            in VOLUME_DOWN_PHRASES -> return VoiceIntent.VolumeDown
            in MUTE_PHRASES -> return VoiceIntent.MuteMedia
            in BATTERY_PHRASES -> return VoiceIntent.BatteryStatus
            in TIME_PHRASES -> return VoiceIntent.CurrentTime
            in FLASHLIGHT_ON_PHRASES -> return VoiceIntent.ToggleFlashlight(true)
            in FLASHLIGHT_OFF_PHRASES -> return VoiceIntent.ToggleFlashlight(false)
            in OPEN_GEMINI_PHRASES -> return VoiceIntent.OpenGemini
            in NEXT_TRACK_PHRASES -> return VoiceIntent.NextTrack
            in PREVIOUS_TRACK_PHRASES -> return VoiceIntent.PreviousTrack
            in PAUSE_PHRASES -> return VoiceIntent.PauseMedia
            in RESUME_PHRASES -> return VoiceIntent.ResumeMedia
            in PLAY_PAUSE_PHRASES -> return VoiceIntent.PlayPauseMedia
        }

        if (mediaClean.startsWith("ask gemini ")) {
            return VoiceIntent.OpenGemini
        }

        val navDestination = NAVIGATE_REGEX.matchEntire(mediaClean)?.groupValues?.getOrNull(1)?.trim()
        if (!navDestination.isNullOrEmpty()) {
            return VoiceIntent.NavigateTo(navDestination)
        }

        val playQueryRaw = PLAY_COMMAND_REGEX.matchEntire(normalized)?.groupValues?.getOrNull(1)?.trim()
        if (!playQueryRaw.isNullOrEmpty()) {
            val playClean = stripTrailingPolite(playQueryRaw)
                .removePrefix("some ")
                .removePrefix("a ")
                .removePrefix("me ")
                .trim()
            if (playClean in NEXT_TRACK_AFTER_PLAY) {
                return VoiceIntent.NextTrack
            }
            if (playClean in PREVIOUS_TRACK_AFTER_PLAY) {
                return VoiceIntent.PreviousTrack
            }
            if (playClean.isNotEmpty()) {
                val isMediaContent = MEDIA_CONTENT_HINTS.any { playClean.contains(it) }
                if (!isMediaContent) {
                    val appMatch = aliasMatcher.match(playClean)
                    if (appMatch != null && appMatch.confidence >= PLAY_APP_MIN_CONFIDENCE) {
                        return VoiceIntent.OpenApp(appMatch.app.packageName, appMatch.app.label)
                    }
                }
                return VoiceIntent.PlayQuery(playClean)
            }
        }

        val appQuery = OPEN_COMMAND_REGEX.matchEntire(normalized)?.groupValues?.getOrNull(2)?.trim()
        if (!appQuery.isNullOrEmpty()) {
            val match = aliasMatcher.match(appQuery)
            if (match != null && match.confidence >= FuzzyAliasMatcher.DEFAULT_MIN_CONFIDENCE) {
                return VoiceIntent.OpenApp(
                    packageName = match.app.packageName,
                    label = match.app.label
                )
            }
        }

        return VoiceIntent.Unknown
    }

    private fun parseSetAlarm(normalized: String): VoiceIntent.SetAlarm? {
        val match = ALARM_REGEX.matchEntire(normalized) ?: return null
        val hourRaw = match.groupValues.getOrNull(2)?.toIntOrNull() ?: return null
        val minuteRaw = match.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        val meridiem = match.groupValues.getOrNull(4)?.lowercase(Locale.ROOT).orEmpty()

        val hour = when {
            meridiem == "pm" && hourRaw in 1..11 -> hourRaw + 12
            meridiem == "am" && hourRaw == 12 -> 0
            hourRaw in 0..23 -> hourRaw
            else -> return null
        }
        if (minuteRaw !in 0..59) return null
        return VoiceIntent.SetAlarm(hour = hour, minute = minuteRaw)
    }

    private fun parseReplyMessage(normalized: String): VoiceIntent.ReplyMessage? {
        val withApp = REPLY_APP_REGEX.matchEntire(normalized)
        if (withApp != null) {
            val appHint = withApp.groupValues.getOrNull(1)?.trim().orEmpty()
            val text = withApp.groupValues.getOrNull(2)?.trim().orEmpty()
            if (text.isNotEmpty()) {
                return VoiceIntent.ReplyMessage(appHint = appHint, text = text)
            }
        }
        val plain = REPLY_PLAIN_REGEX.matchEntire(normalized)
        if (plain != null) {
            val text = plain.groupValues.getOrNull(1)?.trim().orEmpty()
            if (text.isNotEmpty()) {
                return VoiceIntent.ReplyMessage(appHint = "", text = text)
            }
        }
        return null
    }

    private fun parseSeekIntent(normalized: String): VoiceIntent.SeekRelative? {
        val rewindMatch = REWIND_REGEX.matchEntire(normalized)
        if (rewindMatch != null) {
            val seconds = rewindMatch.groupValues.getOrNull(2)?.toIntOrNull() ?: DEFAULT_SEEK_SECONDS
            return VoiceIntent.SeekRelative(-seconds.coerceIn(1, MAX_SEEK_SECONDS))
        }

        val forwardMatch = FORWARD_REGEX.matchEntire(normalized)
        if (forwardMatch != null) {
            val seconds = forwardMatch.groupValues.getOrNull(2)?.toIntOrNull() ?: DEFAULT_SEEK_SECONDS
            return VoiceIntent.SeekRelative(seconds.coerceIn(1, MAX_SEEK_SECONDS))
        }

        return null
    }

    private fun stripLeadingFiller(normalized: String): String {
        var current = normalized
        var changed = true
        while (changed) {
            changed = false
            for (prefix in LEADING_FILLERS) {
                if (current.startsWith("$prefix ")) {
                    current = current.removePrefix("$prefix ").trimStart()
                    changed = true
                }
            }
        }
        return current
    }

    private fun stripTrailingPolite(text: String): String {
        var current = text.trim()
        var changed = true
        while (changed) {
            changed = false
            for (suffix in TRAILING_POLITE) {
                if (current.endsWith(" $suffix")) {
                    current = current.removeSuffix(" $suffix").trimEnd()
                    changed = true
                }
            }
        }
        return current
    }

    private fun normalizeTranscript(transcript: String): String =
        transcript.lowercase(Locale.ROOT)
            .replace(NON_ALNUM_SPACE_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    companion object {
        private const val DEFAULT_SEEK_SECONDS = 10
        private const val MAX_SEEK_SECONDS = 300
        private const val PLAY_APP_MIN_CONFIDENCE = 0.85

        private val NON_ALNUM_SPACE_REGEX = Regex("[^a-z0-9\\s]")
        private val WHITESPACE_REGEX = Regex("\\s+")

        private val OPEN_COMMAND_REGEX = Regex(
            "^(open|launch|start|switch\\s+to|so\\s+it\\s+s\\s+to|so\\s+it\\s+s\\s+too|so\\s+its\\s+to|so\\s+its\\s+too|go\\s+to|take\\s+me\\s+to|bring\\s+up|show)\\s+(.+)$"
        )
        private val CALL_COMMAND_REGEX = Regex("^(call|phone|dial|ring)\\s+(.+)$")
        private val PLAY_COMMAND_REGEX = Regex("^(?:play|listen)\\s+(.+)$")
        private val NAVIGATE_REGEX = Regex(
            "^(?:navigate(?:\\s+to)?|directions(?:\\s+to)?|take\\s+me(?:\\s+to)?|route(?:\\s+to)?|map(?:\\s+to)?|drive(?:\\s+to)?|go(?:\\s+to)?|head(?:\\s+to)?)\\s+(.+)$"
        )
        private val ALARM_REGEX = Regex(
            "^(set\\s+(?:an?\\s+)?alarm\\s+(?:for\\s+|at\\s+)?|wake\\s+me\\s+up\\s+at\\s+|alarm\\s+(?:for\\s+|at\\s+)?)(\\d{1,2})(?:\\s+(\\d{2}))?(?:\\s*(am|pm))?$"
        )
        private val REPLY_APP_REGEX = Regex("^reply\\s+to\\s+(whatsapp|sms|telegram|messages)\\s+(.+)$")
        private val REPLY_PLAIN_REGEX = Regex("^reply\\s+(.+)$")

        private val REWIND_REGEX = Regex(
            "^(rewind|revive|skip\\s+back|go\\s+back|seek\\s+back|backward|back)(?:\\s+(\\d+)\\s*(?:s|sec|secs|second|seconds))?(?:\\s+.*)?$"
        )
        private val FORWARD_REGEX = Regex(
            "^(fast\\s+forward|forward|skip\\s+forward|seek\\s+forward|skip\\s+ahead|ahead)(?:\\s+(\\d+)\\s*(?:s|sec|secs|second|seconds))?(?:\\s+.*)?$"
        )

        private val LEADING_FILLERS = listOf(
            "can you", "could you", "would you", "i want to",
            "hey", "ok", "okay", "please", "just", "helone", "rider"
        )
        private val TRAILING_POLITE = listOf(
            "for me", "right now", "on my phone", "please", "now", "bro", "buddy", "man"
        )

        private val CANCEL_PHRASES = setOf(
            "stop",
            "cancel",
            "never mind",
            "nevermind",
            "abort"
        )
        private val CANCEL_WORDS = setOf("stop", "cancel")

        private val ANSWER_PHRASES = setOf(
            "answer",
            "answer call",
            "answer the call",
            "pick up",
            "accept",
            "accept call"
        )

        private val DECLINE_PHRASES = setOf(
            "decline",
            "decline call",
            "reject",
            "reject call",
            "ignore",
            "ignore call"
        )

        private val END_CALL_PHRASES = setOf(
            "end call",
            "hang up",
            "hang up the call",
            "cut call",
            "cut the call",
            "drop the call",
            "disconnect"
        )

        private val CALLBACK_PHRASES = setOf(
            "call back",
            "callback",
            "redial",
            "call last caller"
        )

        private val READ_NOTIFICATION_PHRASES = setOf(
            "read message",
            "read notification",
            "what did they say"
        )

        private val NEXT_TRACK_PHRASES = setOf(
            "next",
            "next song",
            "next track",
            "change song",
            "james song",
            "change the song",
            "change this song",
            "change this entire song",
            "change entire song",
            "skip song",
            "skip track",
            "skip this song"
        )

        private val NEXT_TRACK_AFTER_PLAY = setOf(
            "next song", "next track", "different song", "another song", "the next song"
        )

        private val PREVIOUS_TRACK_PHRASES = setOf(
            "previous",
            "previous song",
            "previous track",
            "prev song",
            "last song",
            "go back a song"
        )

        private val PREVIOUS_TRACK_AFTER_PLAY = setOf(
            "previous song", "previous track", "the previous song", "last song"
        )

        private val PAUSE_PHRASES = setOf(
            "pause",
            "pause music",
            "pause song",
            "pause the song",
            "pause playback",
            "stop music",
            "stop the music",
            "stop song",
            "stop playing"
        )

        private val RESUME_PHRASES = setOf(
            "resume",
            "resume music",
            "resume song",
            "continue music",
            "continue playing",
            "play music",
            "play song"
        )

        private val PLAY_PAUSE_PHRASES = setOf("play pause")

        private val MEDIA_CONTENT_HINTS = listOf(
            "song", "music", "track", "hindi", "punjabi", "english", "playlist", "album", "lofi"
        )

        private val VOLUME_UP_PHRASES = setOf(
            "volume up", "increase volume", "increase the volume", "louder",
            "turn up volume", "turn up the volume", "turn volume up",
            "raise volume", "boost volume", "sound up", "make it louder"
        )

        private val VOLUME_DOWN_PHRASES = setOf(
            "volume down", "decrease volume", "decrease the volume", "lower volume",
            "lower the volume", "quieter", "softer", "turn down volume",
            "turn down the volume", "turn volume down", "reduce volume",
            "sound down", "make it quieter"
        )

        private val MUTE_PHRASES = setOf(
            "mute", "mute media", "mute audio", "mute volume", "mute sound",
            "silent", "silence"
        )

        private val BATTERY_PHRASES = setOf(
            "battery", "battery status", "battery percentage", "battery level",
            "what is the battery", "whats the battery", "what s the battery",
            "how much battery", "charge level", "phone battery"
        )

        private val TIME_PHRASES = setOf(
            "time", "current time", "what time is it", "whats the time",
            "what s the time", "what is the time", "tell me the time",
            "tell the time"
        )

        private val FLASHLIGHT_ON_PHRASES = setOf(
            "flashlight on", "torch on", "turn on flashlight",
            "turn on the flashlight", "turn on torch", "turn on the torch",
            "switch on flashlight", "switch on torch", "light on"
        )

        private val FLASHLIGHT_OFF_PHRASES = setOf(
            "flashlight off", "torch off", "turn off flashlight",
            "turn off the flashlight", "turn off torch", "turn off the torch",
            "switch off flashlight", "switch off torch", "light off"
        )

        private val OPEN_GEMINI_PHRASES = setOf(
            "open gemini", "ask gemini", "launch gemini", "start gemini", "gemini"
        )
    }
}
