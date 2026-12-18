package com.helone.pipeline

/**
 * Stage 1 always-on wake detector interface.
 * Returns a confidence score in [0f, 1f] for each 16 kHz mono float PCM frame.
 */
interface WakeDetector {
    val name: String
    fun initialize(): Boolean
    fun process(frame: FloatArray): Float
    fun reset()
    fun release()
}

/**
 * Placeholder/loader for a custom ONNX or TFLite wake model (e.g. openWakeWord).
 * Configured via [com.helone.data.HeloneSettings.customWakeModelPath].
 */
class CustomModelWakeDetector(
    private val modelPath: String
) : WakeDetector {
    override val name: String = "CustomModel($modelPath)"
    private var ready = false

    override fun initialize(): Boolean {
        ready = modelPath.isNotBlank() && java.io.File(modelPath).exists()
        return ready
    }

    override fun process(frame: FloatArray): Float = 0f

    override fun reset() = Unit

    override fun release() {
        ready = false
    }
}
