package com.helone.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.helone.core.AgentState
import com.helone.core.HeloneServiceActions
import com.helone.core.AgentUiState
import com.helone.data.AccentPalette
import com.helone.data.HeloneSettingsStore
import com.helone.service.VoiceAgentForegroundService

/**
 * Shared formatting, theming, and PendingIntent helpers for Helone home-screen widgets.
 */
internal object HeloneWidgetUtils {
    private const val STANDBY_TEXT_COLOR = 0xCCCFD8DC.toInt()

    fun accentColorInt(context: Context): Int {
        HeloneSettingsStore.init(context.applicationContext)
        return when (HeloneSettingsStore.settings.value.accentPalette) {
            AccentPalette.BRASS -> 0xFFE5A93B.toInt()
            AccentPalette.ORANGE -> 0xFFFF5C1A.toInt()
            AccentPalette.EMERALD -> 0xFF34D399.toInt()
            AccentPalette.COBALT -> 0xFF4D9EFF.toInt()
            AccentPalette.MONO -> 0xFFF4F5F7.toInt()
        }
    }

    fun formatAgentStateLabel(state: AgentState, isServiceRunning: Boolean): String {
        if (!isServiceRunning) return "STANDBY"
        return when (state) {
            AgentState.LISTENING_WAKE -> "LISTENING"
            AgentState.CAPTURING_CMD -> "WOKEN"
            AgentState.PROCESSING -> "TRANSCRIBING"
            AgentState.SPEAKING_TTS -> "SPEAKING"
            AgentState.IDLE,
            AgentState.COOLDOWN -> "STANDBY"
        }
    }

    fun formatStatusText(uiState: AgentUiState, isRunningOverride: Boolean? = null): String {
        val isRunning = isRunningOverride ?: uiState.isServiceRunning
        val stateLabel = formatAgentStateLabel(uiState.agentState, isRunning)
        val device = uiState.activeInputDevice.ifBlank { "Phone Mic" }
        return "$stateLabel • $device"
    }

    fun applyAccentTint(
        views: RemoteViews,
        accentColor: Int,
        isRunning: Boolean,
        statusViewId: Int,
        actionViewId: Int? = null,
        listenViewId: Int? = null
    ) {
        views.setTextColor(statusViewId, if (isRunning) accentColor else STANDBY_TEXT_COLOR)
        if (actionViewId != null) {
            views.setTextColor(actionViewId, accentColor)
        }
        if (listenViewId != null) {
            views.setTextColor(listenViewId, accentColor)
        }
    }

    fun createListenPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val listenIntent = Intent(context, VoiceAgentForegroundService::class.java).apply {
            action = HeloneServiceActions.ACTION_TEST_LISTEN
        }
        return PendingIntent.getForegroundService(
            context,
            requestCode,
            listenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
