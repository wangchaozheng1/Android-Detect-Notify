package ai.onnxruntime.example.objectdetection

internal enum class DetectorBackend(val displayName: String) {
    CPU("ONNX CPU"),
    NNAPI("ONNX NNAPI"),
    XNNPACK("ONNX XNNPACK");

    companion object {
        fun fastFallbackOrder(): List<DetectorBackend> {
            return listOf(NNAPI, XNNPACK, CPU)
        }
    }
}
