package com.helone.pipeline

data class FusionWeights(
    val stage1Weight: Float = 0.35f,
    val asrWeight: Float = 0.50f,
    val speakerWeight: Float = 0.15f,
    val baseThreshold: Float = 0.65f,
    val noisePenaltyScale: Float = 0.25f
)

data class FusionDecision(
    val accepted: Boolean,
    val fusedScore: Float,
    val effectiveThreshold: Float,
    val reason: String
)

/**
 * Fuses Stage 1 score, Stage 2 ASR phonetic match score, optional speaker score,
 * and running low-frequency noise estimate into a single accept/reject verdict.
 */
class FusionScorer(
    private val weights: FusionWeights = FusionWeights()
) {
    fun evaluate(
        stage1Score: Float,
        asrMatchScore: Float,
        speakerScore: Float = 0.5f,
        noiseEstimateRms: Float = 0f
    ): FusionDecision {
        val s1 = stage1Score.coerceIn(0f, 1f)
        val asr = asrMatchScore.coerceIn(0f, 1f)
        val spk = speakerScore.coerceIn(0f, 1f)

        val fused = (s1 * weights.stage1Weight) +
            (asr * weights.asrWeight) +
            (spk * weights.speakerWeight)

        // Make threshold stricter when low-frequency wind/helmet noise is high
        val noisePenalty = (noiseEstimateRms * 2.0f).coerceIn(0f, 0.20f) * weights.noisePenaltyScale * 4f
        val effectiveThreshold = (weights.baseThreshold + noisePenalty).coerceIn(0.45f, 0.90f)

        val accepted = fused >= effectiveThreshold && asr >= 0.40f
        val reason = if (accepted) {
            "Accepted (fused=${"%.2f".format(fused)} >= ${"%.2f".format(effectiveThreshold)})"
        } else {
            "Rejected (fused=${"%.2f".format(fused)} < ${"%.2f".format(effectiveThreshold)}, asr=${"%.2f".format(asr)})"
        }
        return FusionDecision(accepted, fused, effectiveThreshold, reason)
    }
}
