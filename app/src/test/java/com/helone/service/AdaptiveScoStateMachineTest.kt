package com.helone.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveScoStateMachineTest {

    private fun baseInput(
        isMusicActive: Boolean = false,
        speedKmh: Float? = 20f,
        hasLocationPermission: Boolean = true,
        isBluetoothConnected: Boolean = true,
        isCallActiveOrRinging: Boolean = false,
        manualLockUntilMs: Long = 0L,
        lastSpeechOrMotionMs: Long = 100_000L,
        nowMs: Long = 110_000L
    ) = AdaptiveScoInput(
        isMusicActive = isMusicActive,
        speedKmh = speedKmh,
        hasLocationPermission = hasLocationPermission,
        isBluetoothConnected = isBluetoothConnected,
        isCallActiveOrRinging = isCallActiveOrRinging,
        manualLockUntilMs = manualLockUntilMs,
        lastSpeechOrMotionMs = lastSpeechOrMotionMs,
        nowMs = nowMs
    )

    @Test
    fun `music paused uses earbud wake SCO regardless of speed`() {
        val d = AdaptiveScoStateMachine.evaluate(baseInput(isMusicActive = false, speedKmh = 80f))
        assertEquals(AdaptiveScoMode.EARBUD_WAKE_SCO, d.mode)
        assertTrue(d.useBtSco)
        assertFalse(d.usePhoneMicWake)
    }

    @Test
    fun `music playing at low speed uses Hi-Fi A2DP and phone mic wake`() {
        val d = AdaptiveScoStateMachine.evaluate(baseInput(isMusicActive = true, speedKmh = 18f))
        assertEquals(AdaptiveScoMode.PHONE_MIC_WAKE_HIFI, d.mode)
        assertFalse(d.useBtSco)
        assertTrue(d.usePhoneMicWake)
        assertEquals("Hi-Fi A2DP • Phone Wake (18 km/h)", d.statusLabel)
    }

    @Test
    fun `music playing above threshold uses Hi-Fi cruise without phone mic wake`() {
        val d = AdaptiveScoStateMachine.evaluate(baseInput(isMusicActive = true, speedKmh = 68f))
        assertEquals(AdaptiveScoMode.HIFI_CRUISE, d.mode)
        assertFalse(d.useBtSco)
        assertFalse(d.usePhoneMicWake)
        assertEquals("Hi-Fi Cruise (68 km/h)", d.statusLabel)
    }

    @Test
    fun `stay listening lock forces BT SCO even while cruising`() {
        val d = AdaptiveScoStateMachine.evaluate(
            baseInput(isMusicActive = true, speedKmh = 75f, manualLockUntilMs = 200_000L, nowMs = 110_000L)
        )
        assertEquals(AdaptiveScoMode.LOCKED_WAKE_SCO, d.mode)
        assertTrue(d.useBtSco)
        assertFalse(d.usePhoneMicWake)
    }

    @Test
    fun `parked idle guard releases SCO after 3 minutes at 0 kmh`() {
        val d = AdaptiveScoStateMachine.evaluate(
            baseInput(
                isMusicActive = false,
                speedKmh = 0f,
                lastSpeechOrMotionMs = 0L,
                nowMs = 180_000L
            )
        )
        assertEquals(AdaptiveScoMode.IDLE_PARKED, d.mode)
        assertFalse(d.useBtSco)
        assertFalse(d.usePhoneMicWake)
    }

    @Test
    fun `bluetooth disconnected releases SCO immediately`() {
        val d = AdaptiveScoStateMachine.evaluate(baseInput(isBluetoothConnected = false))
        assertEquals(AdaptiveScoMode.IDLE_PARKED, d.mode)
        assertFalse(d.useBtSco)
    }

    @Test
    fun `incoming call always forces BT SCO`() {
        val d = AdaptiveScoStateMachine.evaluate(
            baseInput(isMusicActive = true, speedKmh = 90f, isCallActiveOrRinging = true)
        )
        assertTrue(d.useBtSco)
    }

    @Test
    fun `location permission denied falls back to Hi-Fi A2DP when music plays and SCO when paused`() {
        val paused = AdaptiveScoStateMachine.evaluate(
            baseInput(isMusicActive = false, hasLocationPermission = false, speedKmh = null)
        )
        assertEquals(AdaptiveScoMode.EARBUD_WAKE_SCO, paused.mode)
        assertTrue(paused.useBtSco)

        val playing = AdaptiveScoStateMachine.evaluate(
            baseInput(isMusicActive = true, hasLocationPermission = false, speedKmh = null)
        )
        assertEquals(AdaptiveScoMode.HIFI_CRUISE, playing.mode)
        assertFalse(playing.useBtSco)
        assertFalse(playing.usePhoneMicWake)
    }
}
