package com.helone.audio

import com.helone.core.AudioPreprocessor

/**
 * Phase 1 pass-through [AudioPreprocessor] that forwards 16 kHz mono PCM frames unchanged.
 * Phase 2 plugs in HPF / RNNoise / Silero VAD processing behind the same contract.
 */
class PassThroughPreprocessor : AudioPreprocessor {
    override fun process(samples: FloatArray, sampleRate: Int): FloatArray = samples
}
