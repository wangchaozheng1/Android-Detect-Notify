package ai.onnxruntime.example.objectdetection

internal data class DetectionBox(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val score: Float,
    val classIndex: Int
) {
    companion object {
        fun fromRaw(values: FloatArray): DetectionBox {
            return DetectionBox(
                centerX = values.getOrElse(0) { 0f },
                centerY = values.getOrElse(1) { 0f },
                width = values.getOrElse(2) { 0f },
                height = values.getOrElse(3) { 0f },
                score = values.getOrElse(4) { 0f },
                classIndex = values.getOrElse(5) { -1f }.toInt()
            )
        }
    }
}

internal data class OverlayDetection(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val score: Float,
    val classIndex: Int
)

internal data class FrameTransform(
    val modelInputWidth: Int,
    val modelInputHeight: Int,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val previewWidth: Int,
    val previewHeight: Int,
    val letterboxScale: Float,
    val letterboxPadX: Float,
    val letterboxPadY: Float,
    val previewScale: Float,
    val previewScaleY: Float = previewScale,
    val previewOffsetX: Float,
    val previewOffsetY: Float
)
