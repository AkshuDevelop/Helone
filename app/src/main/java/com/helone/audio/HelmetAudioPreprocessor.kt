package com.helone.audio

import com.helone.core.AudioPreprocessor
import com.helone.data.HeloneSettingsStore
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time DSP audio preprocessor tuned for motorcycle riding under a helmet:
 * 1. 2nd-order Butterworth high-pass filter (150 Hz) to strip wind buffeting and engine rumble.
 * 2. Optional adaptive noise-floor estimator + soft RMS noise gate (controlled by
 *    [HeloneSettingsStore.settings]'s `denoiserEnabled` flag).
 * 3. Smooth adaptive RMS AGC (automatic gain control) to boost quiet under-helmet earphone mics
 *    while preserving silence and soft-limiting peaks via `tanh`.
 */
class HelmetAudioPreprocessor : AudioPreprocessor {

    private var prevSampleRate = -1
    private var b0 = 1.0f
    private var b1 = 0.0f
    private var b2 = 0.0f
    private var a1 = 0.0f
    private var a2 = 0.0f

    private var x1 = 0.0f
    private var x2 = 0.0f
    private var y1 = 0.0f
    private var y2 = 0.0f

    private var noiseFloorRms = INITIAL_NOISE_FLOOR_RMS
    private var gateGain = 1.0f
    private var currentGain = 1.0f

    override fun process(samples: FloatArray, sampleRate: Int): FloatArray {
        if (samples.isEmpty()) return samples
        if (sampleRate != prevSampleRate) {
            configureHpf(sampleRate)
            prevSampleRate = sampleRate
        }

        val denoiserEnabled = try {
            HeloneSettingsStore.settings.value.denoiserEnabled
        } catch (_: Throwable) {
            true
        }

        val filtered = FloatArray(samples.size)
        var sumSq = 0.0
        for (i in samples.indices) {
            val x0 = samples[i]
            val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0
            filtered[i] = y0
            sumSq += (y0 * y0).toDouble()
        }

        val frameRms = sqrt(sumSq / samples.size.toDouble()).toFloat()

        // Adaptive noise-floor estimator + soft RMS noise gate
        val targetGateGain = if (denoiserEnabled) {
            noiseFloorRms = updateNoiseFloor(noiseFloorRms, frameRms)
            estimateNoiseGateGain(frameRms, noiseFloorRms)
        } else {
            1.0f
        }
        val gateAlpha = if (targetGateGain > gateGain) GATE_ATTACK_ALPHA else GATE_RELEASE_ALPHA
        gateGain += (targetGateGain - gateGain) * gateAlpha

        // Smooth adaptive RMS AGC for quiet earbud mics
        val targetAgcGain = if (frameRms > AGC_SILENCE_FLOOR && targetGateGain > 0.5f) {
            (TARGET_RMS / frameRms).coerceIn(MIN_AGC_GAIN, MAX_AGC_GAIN)
        } else {
            1.0f
        }
        val agcAlpha = if (targetAgcGain < currentGain) AGC_ATTACK_ALPHA else AGC_RELEASE_ALPHA
        currentGain += (targetAgcGain - currentGain) * agcAlpha

        val totalGain = currentGain * gateGain * STATIC_PRE_GAIN
        for (i in filtered.indices) {
            val amplified = filtered[i] * totalGain
            filtered[i] = if (amplified > LIMITER_THRESHOLD || amplified < -LIMITER_THRESHOLD) {
                tanh(amplified.toDouble()).toFloat()
            } else {
                amplified
            }
        }
        return filtered
    }

    override fun reset() {
        x1 = 0.0f
        x2 = 0.0f
        y1 = 0.0f
        y2 = 0.0f
        noiseFloorRms = INITIAL_NOISE_FLOOR_RMS
        gateGain = 1.0f
        currentGain = 1.0f
    }

    private fun configureHpf(sampleRate: Int) {
        val omega = 2.0 * PI * HPF_CUTOFF_HZ / sampleRate.toDouble()
        val cosOmega = cos(omega)
        val alpha = sin(omega) / (2.0 * BUTTERWORTH_Q)
        val a0 = 1.0 + alpha

        b0 = ((1.0 + cosOmega) / 2.0 / a0).toFloat()
        b1 = (-(1.0 + cosOmega) / a0).toFloat()
        b2 = b0
        a1 = (-2.0 * cosOmega / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
    }

    companion object {
        const val HPF_CUTOFF_HZ = 150.0
        private const val BUTTERWORTH_Q = 0.70710678
        private const val STATIC_PRE_GAIN = 1.5f
        private const val LIMITER_THRESHOLD = 0.85f

        private const val INITIAL_NOISE_FLOOR_RMS = 0.008f
        private const val MIN_NOISE_FLOOR_RMS = 0.002f
        private const val MAX_NOISE_FLOOR_RMS = 0.12f
        private const val NOISE_TRACK_DOWN_ALPHA = 0.15f
        private const val NOISE_TRACK_UP_ALPHA = 0.015f

        private const val GATE_LOW_RATIO = 1.35f
        private const val GATE_HIGH_RATIO = 2.4f
        private const val GATE_FLOOR_GAIN = 0.18f
        private const val GATE_ATTACK_ALPHA = 0.45f
        private const val GATE_RELEASE_ALPHA = 0.15f

        private const val AGC_SILENCE_FLOOR = 0.005f
        private const val TARGET_RMS = 0.12f
        private const val MIN_AGC_GAIN = 0.8f
        private const val MAX_AGC_GAIN = 4.0f
        private const val AGC_ATTACK_ALPHA = 0.35f
        private const val AGC_RELEASE_ALPHA = 0.08f

        /**
         * Pure-Kotlin helper that tracks a slow upward / fast downward noise floor estimate.
         */
        fun updateNoiseFloor(currentFloor: Float, frameRms: Float): Float {
            val alpha = if (frameRms < currentFloor) NOISE_TRACK_DOWN_ALPHA else NOISE_TRACK_UP_ALPHA
            val next = currentFloor + (frameRms - currentFloor) * alpha
            return next.coerceIn(MIN_NOISE_FLOOR_RMS, MAX_NOISE_FLOOR_RMS)
        }

        /**
         * Pure-Kotlin soft RMS noise gate gain in `[GATE_FLOOR_GAIN, 1.0f]`.
         */
        fun estimateNoiseGateGain(frameRms: Float, noiseFloorRms: Float): Float {
            val floor = noiseFloorRms.coerceAtLeast(MIN_NOISE_FLOOR_RMS)
            val low = floor * GATE_LOW_RATIO
            val high = floor * GATE_HIGH_RATIO
            return when {
                frameRms <= low -> GATE_FLOOR_GAIN
                frameRms >= high -> 1.0f
                else -> {
                    val t = (frameRms - low) / (high - low)
                    GATE_FLOOR_GAIN + t * (1.0f - GATE_FLOOR_GAIN)
                }
            }
        }
    }
}
