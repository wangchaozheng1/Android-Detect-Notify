package ai.onnxruntime.example.objectdetection

import kotlin.math.abs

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

    fun chooseInferenceSize(
        availableSizes: List<PreviewViewport>,
        previewWidth: Int,
        previewHeight: Int
    ): PreviewViewport {
        if (availableSizes.isEmpty()) {
            return inferenceTargetForPreview(previewWidth, previewHeight)
        }

        val target = inferenceTargetForPreview(previewWidth, previewHeight)
        val previewAspect = previewWidth.coerceAtLeast(1) / previewHeight.coerceAtLeast(1).toFloat()
        val targetArea = target.width * target.height
        val sameAspectCandidates = availableSizes
            .filter { aspectError(it, previewAspect) <= MAX_ASPECT_ERROR }
            .ifEmpty { availableSizes }

        return sameAspectCandidates.minWithOrNull(
            compareBy<PreviewViewport> { if (it.width >= target.width && it.height >= target.height) 0 else 1 }
                .thenBy { abs(it.width * it.height - targetArea) }
                .thenBy { aspectError(it, previewAspect) }
        ) ?: availableSizes.first()
    }

    fun previewMappingForOverlay(
        sourceWidth: Int,
        sourceHeight: Int,
        overlayWidth: Int,
        overlayHeight: Int
    ): PreviewMapping {
        return PreviewGeometry.centerCropMapping(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            viewWidth = overlayWidth,
            viewHeight = overlayHeight
        )
    }

    fun previewDisplaySizeForTransform(
        previewWidth: Int,
        previewHeight: Int,
        sensorToDisplayRotation: Int,
        orientationMode: PreviewOrientationMode
    ): PreviewViewport {
        val shouldSwap = orientationMode == PreviewOrientationMode.ROTATED &&
            sensorToDisplayRotation % 180 != 0
        return PreviewViewport(
            width = if (shouldSwap) previewHeight.coerceAtLeast(1) else previewWidth.coerceAtLeast(1),
            height = if (shouldSwap) previewWidth.coerceAtLeast(1) else previewHeight.coerceAtLeast(1),
            offsetX = 0,
            offsetY = 0
        )
    }

    fun previewRotationDegrees(
        sensorToDisplayRotation: Int,
        orientationMode: PreviewOrientationMode
    ): Int {
        return if (orientationMode == PreviewOrientationMode.ROTATED) {
            sensorToDisplayRotation
        } else {
            0
        }
    }

    private fun aspectError(size: PreviewViewport, targetAspect: Float): Float {
        val aspect = size.width.coerceAtLeast(1) / size.height.coerceAtLeast(1).toFloat()
        return abs(aspect - targetAspect)
    }

    private const val MAX_ASPECT_ERROR = 0.02f
}
