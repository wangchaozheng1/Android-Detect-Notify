package ai.onnxruntime.example.objectdetection

internal enum class PreviewOrientationMode(
    val buttonText: String,
    val logText: String
) {
    ORIGINAL("Orig", "original"),
    ROTATED("Rot", "rotated");

    fun next(): PreviewOrientationMode {
        return when (this) {
            ORIGINAL -> ROTATED
            ROTATED -> ORIGINAL
        }
    }
}
