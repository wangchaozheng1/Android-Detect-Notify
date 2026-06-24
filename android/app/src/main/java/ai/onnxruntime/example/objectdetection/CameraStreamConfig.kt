package ai.onnxruntime.example.objectdetection

internal object CameraStreamConfig {
    const val TARGET_PREVIEW_WIDTH = 1920
    const val TARGET_PREVIEW_HEIGHT = 1080
    const val MAX_PREVIEW_WIDTH = 1920
    const val MAX_PREVIEW_HEIGHT = 1080
    const val TARGET_INFERENCE_WIDTH = 640
    const val TARGET_INFERENCE_HEIGHT = 360

    fun inferenceTargetForPreview(width: Int, height: Int): PreviewViewport {
        return PreviewGeometry.scaleDownToFit(
            width = width,
            height = height,
            maxWidth = TARGET_INFERENCE_WIDTH,
            maxHeight = TARGET_INFERENCE_HEIGHT
        )
    }

    fun formatSupportedInferenceSizes(sizes: List<PreviewViewport>): String {
        return sizes.joinToString(separator = ", ") { "${it.width}x${it.height}" }
    }
}
