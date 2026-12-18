package com.helone.service

import kotlin.math.roundToInt

enum class AdaptiveScoMode {
    EARBUD_WAKE_SCO,
    PHONE_MIC_WAKE_HIFI,
    HIFI_CRUISE,
    LOCKED_WAKE_SCO,
    IDLE_PARKED
}

data class AdaptiveScoInput(
    val isMusicActive: Boolean,
    val speedKmh: Float?,
    val hasLocationPermission: Boolean,
    val isBluetoothConnected: Boolean,
    val isCallActiveOrRinging: Boolean,
    val manualLockUntilMs: Long,
    val lastSpeechOrMotionMs: Long,
    val nowMs: Long,
    val speedThresholdKmh: Float = 35f,
    val parkedIdleTimeoutMs: Long = 180_000L
)

data class AdaptiveScoDecision(
    val mode: AdaptiveScoMode,
    val useBtSco: Boolean,
    val usePhoneMicWake: Boolean,
    val statusLabel: String
)

/**
 * Pure Context-Adaptive Auto-SCO state machine.
 *
 * Combines music playback state, GPS speed, Bluetooth connection, call state,
 * manual voice locks ("stay listening" / "music mode"), and parked-idle timeout
 * to balance Hi-Fi A2DP music quality with 100% hands-free voice control.
 */
object AdaptiveScoStateMachine {

    fun evaluate(input: AdaptiveScoInput): AdaptiveScoDecision {
        // 1. Incoming/active call always gets SCO.
        if (input.isCallActiveOrRinging) {
            return AdaptiveScoDecision(
                mode = AdaptiveScoMode.EARBUD_WAKE_SCO,
                useBtSco = true,
                usePhoneMicWake = false,
                statusLabel = "Call • BT SCO"
            )
        }

        // 2. Bluetooth disconnected -> release SCO & wake lock.
        if (!input.isBluetoothConnected) {
            return AdaptiveScoDecision(
                mode = AdaptiveScoMode.IDLE_PARKED,
                useBtSco = false,
                usePhoneMicWake = false,
                statusLabel = "BT Disconnected • Idle"
            )
        }

        // 3. Manual "stay listening" lock (expires after 10 min or "music mode").
        if (input.nowMs < input.manualLockUntilMs) {
            return AdaptiveScoDecision(
                mode = AdaptiveScoMode.LOCKED_WAKE_SCO,
                useBtSco = true,
                usePhoneMicWake = false,
                statusLabel = "Locked Wake SCO"
            )
        }

        // 4. Parked / Idle Guard: speed ~0 km/h (or unknown) with no speech/motion for 3 min.
        val isStationary = input.speedKmh == null || input.speedKmh < 1.5f
        val idleElapsed = input.nowMs - input.lastSpeechOrMotionMs
        if (isStationary && idleElapsed >= input.parkedIdleTimeoutMs) {
            return AdaptiveScoDecision(
                mode = AdaptiveScoMode.IDLE_PARKED,
                useBtSco = false,
                usePhoneMicWake = false,
                statusLabel = "Parked • Idle"
            )
        }

        // 5. Music Paused -> Earbud Wake SCO (zero music quality loss when silent).
        if (!input.isMusicActive) {
            return AdaptiveScoDecision(
                mode = AdaptiveScoMode.EARBUD_WAKE_SCO,
                useBtSco = true,
                usePhoneMicWake = false,
                statusLabel = "Earbud Wake SCO"
            )
        }

        // 6. Music Playing + Location Permission Denied -> Hi-Fi A2DP + manual/tap/call triggers.
        if (!input.hasLocationPermission || input.speedKmh == null) {
            return AdaptiveScoDecision(
                mode = AdaptiveScoMode.HIFI_CRUISE,
                useBtSco = false,
                usePhoneMicWake = false,
                statusLabel = "Hi-Fi A2DP (No GPS)"
            )
        }

        val speedInt = input.speedKmh.roundToInt()

        // 7. Music Playing + Speed <= threshold -> Hi-Fi A2DP + Phone-Mic Wake.
        if (input.speedKmh <= input.speedThresholdKmh) {
            return AdaptiveScoDecision(
                mode = AdaptiveScoMode.PHONE_MIC_WAKE_HIFI,
                useBtSco = false,
                usePhoneMicWake = true,
                statusLabel = "Hi-Fi A2DP • Phone Wake ($speedInt km/h)"
            )
        }

        // 8. Music Playing + Speed > threshold -> Pure Hi-Fi Cruise (calls/tap/voice-lock still work).
        return AdaptiveScoDecision(
            mode = AdaptiveScoMode.HIFI_CRUISE,
            useBtSco = false,
            usePhoneMicWake = false,
            statusLabel = "Hi-Fi Cruise ($speedInt km/h)"
        )
    }
}
