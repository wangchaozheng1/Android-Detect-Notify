package ai.onnxruntime.example.objectdetection

internal object RealtimePerformanceConfig {
    const val MIN_INFERENCE_INTERVAL_MS = 0L
    const val MAX_IN_FLIGHT_FRAMES = 1
    const val INTRA_OP_THREADS = 2
    const val NCNN_THREADS = 4
}
