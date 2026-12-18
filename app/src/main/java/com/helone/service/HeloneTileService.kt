package com.helone.service

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.helone.core.HeloneServiceActions
import com.helone.core.HeloneStateStore

/**
 * Quick Settings tile (API 31+) that toggles Helone's [VoiceAgentForegroundService] ON/OFF.
 */
class HeloneTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val isRunning = HeloneStateStore.uiState.value.isServiceRunning
        val intent = Intent(this, VoiceAgentForegroundService::class.java).apply {
            action = if (isRunning) {
                HeloneServiceActions.ACTION_STOP_RIDE
            } else {
                HeloneServiceActions.ACTION_START_RIDE
            }
        }
        if (isRunning) {
            startService(intent)
        } else {
            ContextCompat.startForegroundService(this, intent)
        }
        updateTileState(!isRunning)
    }

    private fun updateTileState(isRunning: Boolean = HeloneStateStore.uiState.value.isServiceRunning) {
        val tile = qsTile ?: return
        tile.state = if (isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (isRunning) "Helone ON" else "Helone OFF"
        tile.subtitle = if (isRunning) "Ride Assistant Active" else "Tap to Start"
        tile.updateTile()
    }
}
