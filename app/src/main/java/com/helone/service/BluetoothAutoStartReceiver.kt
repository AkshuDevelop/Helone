package com.helone.service

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.helone.core.HeloneServiceActions
import com.helone.data.HeloneSettingsStore

/**
 * Listens for Bluetooth ACL connect/disconnect events and automatically starts or stops
 * [VoiceAgentForegroundService] only when the opt-in `autoStartOnBtConnect` setting is enabled.
 */
class BluetoothAutoStartReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != BluetoothDevice.ACTION_ACL_CONNECTED &&
            action != BluetoothDevice.ACTION_ACL_DISCONNECTED
        ) {
            return
        }

        HeloneSettingsStore.init(context)
        if (!HeloneSettingsStore.settings.value.autoStartOnBtConnect) {
            return
        }

        val serviceIntent = Intent(context, VoiceAgentForegroundService::class.java)
        when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                serviceIntent.action = HeloneServiceActions.ACTION_START_RIDE
                ContextCompat.startForegroundService(context, serviceIntent)
            }

            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                serviceIntent.action = HeloneServiceActions.ACTION_STOP_RIDE
                context.startService(serviceIntent)
            }
        }
    }
}
