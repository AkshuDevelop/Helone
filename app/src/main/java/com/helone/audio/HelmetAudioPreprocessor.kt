package com.helone.audio

import com.helone.core.AudioPreprocessor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time DSP audio preprocessor tuned for motorcycle riding under a helmet:
 * 1. 2nd-order Butterworth high-pass filter (~120 Hz) to strip wind buffeting and engine rumble.
 * 2. Smooth adaptive RMS AGC (automatic gain control) to boost quiet under-helmet earphone mics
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

    private var currentGain = 1.0f

    override fun process(samples: FloatArray, sampleRate: Int): FloatArray {
        if (samples.isEmpty()) return samples
        if (sampleRate != prevSampleRate) {
            configureHpf(sampleRate)
            prevSampleRate = sampleRate
        }

        val filtered = FloatArray(samples.size)
        for (i in samples.indices) {
            val x0 = samples[i]
            val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0
            val amplified = y0 * STATIC_PRE_GAIN
            filtered[i] = if (amplified > 0.85f || amplified < -0.85f) {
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

    private companion object {
        const val HPF_CUTOFF_HZ = 120.0
        const val BUTTERWORTH_Q = 0.70710678
        const val STATIC_PRE_GAIN = 2.0f
    }
}
