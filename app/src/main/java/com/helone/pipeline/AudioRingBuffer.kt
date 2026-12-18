package com.helone.pipeline

/**
 * Fixed-capacity rolling ring buffer for 16 kHz mono float PCM audio (default 2.5 s = 40,000 samples).
 */
class AudioRingBuffer(
    val capacity: Int = DEFAULT_CAPACITY
) {
    private val buffer = FloatArray(capacity)
    private var writePos = 0
    private var totalWritten = 0L

    @Synchronized
    fun write(samples: FloatArray) {
        if (samples.isEmpty()) return
        for (sample in samples) {
            buffer[writePos] = sample
            writePos = (writePos + 1) % capacity
        }
        totalWritten += samples.size
    }

    @Synchronized
    fun readLast(numSamples: Int): FloatArray {
        val available = minOf(totalWritten, capacity.toLong()).toInt()
        val count = minOf(numSamples.coerceAtLeast(0), available)
        if (count == 0) return FloatArray(0)

        val out = FloatArray(count)
        var readPos = (writePos - count + capacity) % capacity
        for (i in 0 until count) {
            out[i] = buffer[readPos]
            readPos = (readPos + 1) % capacity
        }
        return out
    }

    @Synchronized
    fun clear() {
        buffer.fill(0f)
        writePos = 0
        totalWritten = 0L
    }

    companion object {
        const val DEFAULT_CAPACITY = 16_000 * 5 / 2 // 2.5 seconds @ 16 kHz
    }
}
