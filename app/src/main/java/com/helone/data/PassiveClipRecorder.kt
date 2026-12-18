package com.helone.data

import kotlin.math.sqrt

/**
 * Buffers a rolling 2-second pre-roll of 16 kHz mono PCM and saves max 6-second clips
 * whenever speech-level energy is detected and `saveRideAudioClips` is enabled.
 */
class PassiveClipRecorder(
    private val storage: DatasetStorage,
    private val sampleRate: Int = 16_000
) {
    private val preRollCapacity = sampleRate * 2 // 2s pre-roll
    private val maxClipSamples = sampleRate * 6  // 6s max clip
    private val silenceStopSamples = sampleRate / 2 // 0.5s trailing silence

    private val preRoll = ShortArray(preRollCapacity)
    private var preRollPos = 0
    private var preRollFilled = false

    private var capturing = false
    private val activeClip = ArrayList<Short>(maxClipSamples)
    private var silenceSamples = 0

    @Synchronized
    fun onAudioFrame(
        samples: ShortArray,
        inputDevice: String,
        capMb: Int
    ) {
        if (samples.isEmpty()) return

        val rms = computeRms(samples)
        if (!capturing) {
            appendPreRoll(samples)
            if (rms >= SPEECH_TRIGGER_RMS) {
                capturing = true
                activeClip.clear()
                drainPreRollInto(activeClip)
                silenceSamples = 0
            }
            return
        }

        for (s in samples) {
            if (activeClip.size < maxClipSamples) {
                activeClip.add(s)
            }
        }

        if (rms < SPEECH_TRIGGER_RMS) {
            silenceSamples += samples.size
        } else {
            silenceSamples = 0
        }

        if (activeClip.size >= maxClipSamples || silenceSamples >= silenceStopSamples) {
            val out = activeClip.toShortArray()
            capturing = false
            activeClip.clear()
            silenceSamples = 0
            storage.savePassiveClip(
                samples = out,
                sampleRate = sampleRate,
                inputDevice = inputDevice,
                estimatedNoiseRms = computeRms(out),
                capMb = capMb
            )
        }
    }

    @Synchronized
    fun reset() {
        capturing = false
        activeClip.clear()
        silenceSamples = 0
        preRollPos = 0
        preRollFilled = false
    }

    private fun appendPreRoll(samples: ShortArray) {
        for (s in samples) {
            preRoll[preRollPos] = s
            preRollPos = (preRollPos + 1) % preRollCapacity
            if (preRollPos == 0) preRollFilled = true
        }
    }

    private fun drainPreRollInto(dest: ArrayList<Short>) {
        if (!preRollFilled) {
            for (i in 0 until preRollPos) dest.add(preRoll[i])
        } else {
            for (i in preRollPos until preRollCapacity) dest.add(preRoll[i])
            for (i in 0 until preRollPos) dest.add(preRoll[i])
        }
    }

    private fun computeRms(samples: ShortArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) {
            val f = s / 32768.0
            sum += f * f
        }
        return sqrt(sum / samples.size).toFloat()
    }

    private companion object {
        const val SPEECH_TRIGGER_RMS = 0.015f
    }
}
