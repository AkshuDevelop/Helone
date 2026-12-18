package com.helone.pipeline

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipelineTest {

    @Test
    fun `ring buffer wraps around and returns most recent samples`() {
        val rb = AudioRingBuffer(capacity = 5)
        rb.write(floatArrayOf(1f, 2f, 3f))
        assertArrayEquals(floatArrayOf(2f, 3f), rb.readLast(2), 0.0001f)

        rb.write(floatArrayOf(4f, 5f, 6f, 7f))
        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f, 7f), rb.readLast(5), 0.0001f)
        assertArrayEquals(floatArrayOf(6f, 7f), rb.readLast(2), 0.0001f)
    }

    @Test
    fun `fusion scorer raises effective threshold under high noise`() {
        val scorer = FusionScorer()
        val clean = scorer.evaluate(stage1Score = 0.8f, asrMatchScore = 0.8f, speakerScore = 0.5f, noiseEstimateRms = 0.001f)
        assertTrue(clean.accepted)

        val noisy = scorer.evaluate(stage1Score = 0.8f, asrMatchScore = 0.8f, speakerScore = 0.5f, noiseEstimateRms = 0.10f)
        assertTrue(noisy.effectiveThreshold > clean.effectiveThreshold)

        val lowAsr = scorer.evaluate(stage1Score = 1.0f, asrMatchScore = 0.2f, speakerScore = 0.5f, noiseEstimateRms = 0.0f)
        assertFalse(lowAsr.accepted)
    }

    @Test
    fun `wake phonetic matcher scores variants and strips wake prefix`() {
        assertTrue(WakePhoneticMatcher.scoreWakePhrase("Hey hello") >= 0.80f)
        assertTrue(WakePhoneticMatcher.scoreWakePhrase("Okay Helone") >= 0.90f)
        assertEquals("open maps", WakePhoneticMatcher.stripLeadingWakePhrase("Hey Helone, open maps"))
    }
}
