package com.helone.speech

/**
 * Pads audio waveforms with leading and trailing silence so ASR encoders receive
 * clean speech boundaries under wind/road noise.
 */
object AudioPaddingUtils {

    const val DEFAULT_SAMPLE_RATE_HZ: Int = 16_000
    const val DEFAULT_PAD_MS: Int = 250

    /**
     * Pads [samples] with `sampleRateHz * padMs / 1000` leading zeros and the same number
     * of trailing zeros. Empty input returns an array containing only the silence padding.
     */
    fun padWithSilence(
        samples: FloatArray,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
        padMs: Int = DEFAULT_PAD_MS
    ): FloatArray {
        val padSamples = calculatePadSamples(sampleRateHz, padMs)
        if (padSamples == 0) {
            return samples.copyOf()
        }
        val result = FloatArray(padSamples + samples.size + padSamples)
        if (samples.isNotEmpty()) {
            samples.copyInto(result, destinationOffset = padSamples)
        }
        return result
    }

    /**
     * Pads [samples] with `sampleRateHz * padMs / 1000` leading zeros and the same number
     * of trailing zeros. Empty input returns an array containing only the silence padding.
     */
    fun padWithSilence(
        samples: ShortArray,
        sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
        padMs: Int = DEFAULT_PAD_MS
    ): ShortArray {
        val padSamples = calculatePadSamples(sampleRateHz, padMs)
        if (padSamples == 0) {
            return samples.copyOf()
        }
        val result = ShortArray(padSamples + samples.size + padSamples)
        if (samples.isNotEmpty()) {
            samples.copyInto(result, destinationOffset = padSamples)
        }
        return result
    }

    private fun calculatePadSamples(sampleRateHz: Int, padMs: Int): Int {
        if (sampleRateHz <= 0 || padMs <= 0) return 0
        return ((sampleRateHz.toLong() * padMs.toLong()) / 1000L).toInt().coerceAtLeast(0)
    }
}
