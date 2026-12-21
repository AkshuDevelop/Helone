package com.helone.speech

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioPaddingUtilsTest {

    @Test
    fun `float padWithSilence adds 4000 leading and trailing zeros at 16kHz 250ms`() {
        val input = floatArrayOf(0.1f, -0.5f, 0.9f, 0.25f)
        val padded = AudioPaddingUtils.padWithSilence(input)

        assertEquals(4_000 + input.size + 4_000, padded.size)
        for (i in 0 until 4_000) {
            assertEquals("leading sample $i", 0f, padded[i], 0f)
        }
        for (i in input.indices) {
            assertEquals("original sample $i", input[i], padded[4_000 + i], 0f)
        }
        for (i in (4_000 + input.size) until padded.size) {
            assertEquals("trailing sample $i", 0f, padded[i], 0f)
        }
    }

    @Test
    fun `float padWithSilence handles empty array cleanly`() {
        val padded = AudioPaddingUtils.padWithSilence(FloatArray(0))

        assertEquals(8_000, padded.size)
        assertArrayEquals(FloatArray(8_000), padded, 0f)
    }

    @Test
    fun `short padWithSilence adds 4000 leading and trailing zeros and preserves samples`() {
        val input = shortArrayOf(100, -250, 32_767, -32_768, 0, 42)
        val padded = AudioPaddingUtils.padWithSilence(input)

        assertEquals(4_000 + input.size + 4_000, padded.size)
        for (i in 0 until 4_000) {
            assertEquals("leading sample $i", 0.toShort(), padded[i])
        }
        for (i in input.indices) {
            assertEquals("original sample $i", input[i], padded[4_000 + i])
        }
        for (i in (4_000 + input.size) until padded.size) {
            assertEquals("trailing sample $i", 0.toShort(), padded[i])
        }
    }

    @Test
    fun `short padWithSilence handles empty array cleanly`() {
        val padded = AudioPaddingUtils.padWithSilence(ShortArray(0))

        assertEquals(8_000, padded.size)
        assertArrayEquals(ShortArray(8_000), padded)
    }

    @Test
    fun `padWithSilence respects custom sample rate and duration`() {
        val input = floatArrayOf(0.5f, -0.5f)
        val padded = AudioPaddingUtils.padWithSilence(input, sampleRateHz = 8_000, padMs = 100)

        assertEquals(800 + input.size + 800, padded.size)
        assertEquals(0f, padded[799], 0f)
        assertEquals(0.5f, padded[800], 0f)
        assertEquals(-0.5f, padded[801], 0f)
        assertEquals(0f, padded[802], 0f)
    }

    @Test
    fun `padWithSilence with zero padMs returns copy of original`() {
        val input = floatArrayOf(0.2f, 0.4f)
        val padded = AudioPaddingUtils.padWithSilence(input, padMs = 0)

        assertArrayEquals(input, padded, 0f)
        assertEquals(false, padded === input)
    }
}
