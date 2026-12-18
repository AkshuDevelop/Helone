package com.helone.pipeline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TriggerEvent(
    val timestamp: String,
    val stage1Phrase: String,
    val stage1Score: Float,
    val stage2Transcript: String,
    val stage2Score: Float,
    val noiseRms: Float,
    val accepted: Boolean,
    val reason: String
)

/**
 * Holds the last 20 Stage 1/2 trigger events for the Debug Pipeline screen.
 */
object TriggerHistoryStore {
    private const val MAX_EVENTS = 20
    private val _events = MutableStateFlow<List<TriggerEvent>>(emptyList())
    val events: StateFlow<List<TriggerEvent>> = _events.asStateFlow()

    fun record(
        stage1Phrase: String,
        stage1Score: Float,
        stage2Transcript: String,
        stage2Score: Float,
        noiseRms: Float,
        accepted: Boolean,
        reason: String
    ) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val event = TriggerEvent(
            timestamp = stamp,
            stage1Phrase = stage1Phrase,
            stage1Score = stage1Score,
            stage2Transcript = stage2Transcript,
            stage2Score = stage2Score,
            noiseRms = noiseRms,
            accepted = accepted,
            reason = reason
        )
        _events.update { current -> (listOf(event) + current).take(MAX_EVENTS) }
    }
}
