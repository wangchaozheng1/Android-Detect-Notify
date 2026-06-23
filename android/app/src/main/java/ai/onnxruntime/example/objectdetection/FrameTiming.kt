package ai.onnxruntime.example.objectdetection

internal data class FrameTiming(
    val preprocessMs: Double,
    val inferenceMs: Double = 0.0,
    val postprocessMs: Double = 0.0
) {
    val totalMs: Double
        get() = preprocessMs + inferenceMs + postprocessMs

    fun withInference(inferenceMs: Double): FrameTiming {
        return copy(inferenceMs = inferenceMs)
    }

    fun withPostprocess(postprocessMs: Double): FrameTiming {
        return copy(postprocessMs = postprocessMs)
    }
}
