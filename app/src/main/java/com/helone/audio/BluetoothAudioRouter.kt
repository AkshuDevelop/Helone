package com.helone.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.helone.core.AudioRouter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference

/**
 * Routes communication audio between classic Bluetooth HFP/SCO (e.g., OnePlus Nord Buds 3)
 * and the phone microphone using Android API 31+ [AudioManager.setCommunicationDevice].
 */
class BluetoothAudioRouter(private val context: Context) : AudioRouter {

    private val appContext = context.applicationContext
    private val audioManager: AudioManager = appContext.getSystemService(AudioManager::class.java)
    private val routeMutex = Mutex()
    private val pendingScoConfirmation = AtomicReference<CompletableDeferred<Boolean>?>(null)

    private val _isBluetoothScoActive = MutableStateFlow(false)
    override val isBluetoothScoActive: StateFlow<Boolean> = _isBluetoothScoActive.asStateFlow()

    private val _activeInputDeviceName = MutableStateFlow(PHONE_MIC_LABEL)
    override val activeInputDeviceName: StateFlow<String> = _activeInputDeviceName.asStateFlow()

    private val communicationDeviceListener =
        AudioManager.OnCommunicationDeviceChangedListener { device ->
            updateStateFromCommunicationDevice(device)
            if (device?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                pendingScoConfirmation.getAndSet(null)?.complete(true)
            }
        }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            syncCurrentCommunicationDevice()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val scoRemoved = removedDevices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            if (scoRemoved && _isBluetoothScoActive.value) {
                pendingScoConfirmation.getAndSet(null)?.complete(false)
                syncCurrentCommunicationDevice()
            }
        }
    }

    init {
        audioManager.addOnCommunicationDeviceChangedListener(
            appContext.mainExecutor,
            communicationDeviceListener
        )
        audioManager.registerAudioDeviceCallback(
            audioDeviceCallback,
            Handler(Looper.getMainLooper())
        )
        syncCurrentCommunicationDevice()
    }

    override suspend fun acquireCommunicationSco(): Boolean = routeMutex.withLock {
        if (!hasBluetoothConnectPermission()) {
            fallbackToPhoneMic()
            return@withLock false
        }

        val scoDevice = findScoCommunicationDevice()
        if (scoDevice == null) {
            fallbackToPhoneMic()
            return@withLock false
        }

        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

        val currentDevice = safeGetCommunicationDevice()
        if (currentDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            updateStateFromCommunicationDevice(currentDevice)
            return@withLock true
        }

        val confirmation = CompletableDeferred<Boolean>()
        pendingScoConfirmation.getAndSet(confirmation)?.complete(false)

        val requestAccepted = try {
            audioManager.setCommunicationDevice(scoDevice)
        } catch (_: SecurityException) {
            false
        }

        if (!requestAccepted) {
            pendingScoConfirmation.compareAndSet(confirmation, null)
            fallbackToPhoneMic()
            return@withLock false
        }

        val confirmed = withTimeoutOrNull(SCO_CONFIRM_TIMEOUT_MS) {
            confirmation.await()
        } ?: false

        pendingScoConfirmation.compareAndSet(confirmation, null)

        val activeDevice = safeGetCommunicationDevice()
        if (confirmed || activeDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            updateStateFromCommunicationDevice(activeDevice ?: scoDevice)
            return@withLock true
        }

        fallbackToPhoneMic()
        false
    }

    override suspend fun releaseCommunicationSco() = routeMutex.withLock {
        pendingScoConfirmation.getAndSet(null)?.complete(false)
        fallbackToPhoneMic()
    }

    override fun isBluetoothHeadsetConnected(): Boolean {
        if (!hasBluetoothConnectPermission()) {
            return false
        }
        return try {
            val hasCommBt = audioManager.availableCommunicationDevices.any { isBluetoothAudioType(it.type) }
            if (hasCommBt) return true
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { isBluetoothAudioType(it.type) }
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Unregisters audio routing listeners and restores normal audio mode.
     */
    fun release() {
        pendingScoConfirmation.getAndSet(null)?.complete(false)
        try {
            audioManager.removeOnCommunicationDeviceChangedListener(communicationDeviceListener)
        } catch (_: IllegalArgumentException) {
        }
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: IllegalArgumentException) {
        }
        fallbackToPhoneMic()
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun findScoCommunicationDevice(): AudioDeviceInfo? {
        return try {
            audioManager.availableCommunicationDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
        } catch (_: SecurityException) {
            null
        }
    }

    private fun safeGetCommunicationDevice(): AudioDeviceInfo? {
        return try {
            audioManager.communicationDevice
        } catch (_: SecurityException) {
            null
        }
    }

    private fun syncCurrentCommunicationDevice() {
        updateStateFromCommunicationDevice(safeGetCommunicationDevice())
    }

    private fun updateStateFromCommunicationDevice(device: AudioDeviceInfo?) {
        if (device?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            _isBluetoothScoActive.value = true
            _activeInputDeviceName.value = resolveDeviceLabel(device)
        } else {
            _isBluetoothScoActive.value = false
            _activeInputDeviceName.value = PHONE_MIC_LABEL
        }
    }

    private fun resolveDeviceLabel(device: AudioDeviceInfo): String {
        val productName = device.productName?.toString()?.trim()
        return if (!productName.isNullOrEmpty()) productName else DEFAULT_BT_SCO_LABEL
    }

    private fun fallbackToPhoneMic() {
        try {
            audioManager.clearCommunicationDevice()
        } catch (_: SecurityException) {
        }
        audioManager.mode = AudioManager.MODE_NORMAL
        _isBluetoothScoActive.value = false
        _activeInputDeviceName.value = PHONE_MIC_LABEL
    }

    private fun isBluetoothAudioType(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
    }

    private companion object {
        const val PHONE_MIC_LABEL = "Phone Mic"
        const val DEFAULT_BT_SCO_LABEL = "Bluetooth SCO"
        const val SCO_CONFIRM_TIMEOUT_MS = 800L
    }
}
