package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraStreamConfigTest {
    @Test
    fun inferenceStreamTargetsHalfVgaWideFrameForWidePreview() {
        val size = CameraStreamConfig.inferenceTargetForPreview(width = 1920, height = 1080)

        assertEquals(640, size.width)
        assertEquals(360, size.height)
    }

    @Test
    fun formatsSupportedInferenceSizesForLogs() {
        val text = CameraStreamConfig.formatSupportedInferenceSizes(
            listOf(
                PreviewViewport(width = 1920, height = 1080, offsetX = 0, offsetY = 0),
                PreviewViewport(width = 1280, height = 720, offsetX = 0, offsetY = 0),
                PreviewViewport(width = 320, height = 240, offsetX = 0, offsetY = 0)
            )
        )

        assertEquals("1920x1080, 1280x720, 320x240", text)
    }

    @Test
    fun choosesTargetWideInferenceSizeWhenAvailable() {
        val selected = CameraStreamConfig.chooseInferenceSize(
            availableSizes = listOf(
                PreviewViewport(width = 1280, height = 720, offsetX = 0, offsetY = 0),
                PreviewViewport(width = 640, height = 360, offsetX = 0, offsetY = 0),
                PreviewViewport(width = 320, height = 240, offsetX = 0, offsetY = 0)
            ),
            previewWidth = 1920,
            previewHeight = 1080
        )

        assertEquals(640, selected.width)
        assertEquals(360, selected.height)
    }

    @Test
    fun preservesPreviewAspectEvenWhenOnlyLargerWideInferenceSizeExists() {
        val selected = CameraStreamConfig.chooseInferenceSize(
            availableSizes = listOf(
                PreviewViewport(width = 320, height = 240, offsetX = 0, offsetY = 0),
                PreviewViewport(width = 1280, height = 720, offsetX = 0, offsetY = 0)
            ),
            previewWidth = 1920,
            previewHeight = 1080
        )

        assertEquals(1280, selected.width)
        assertEquals(720, selected.height)
    }

    @Test
    fun previewMappingUsesCenterCropInsteadOfStretching() {
        val mapping = CameraStreamConfig.previewMappingForOverlay(
            sourceWidth = 1080,
            sourceHeight = 1920,
            overlayWidth = 1080,
            overlayHeight = 2400
        )

        assertEquals(1.25f, mapping.scale, 0.001f)
        assertEquals(1.25f, mapping.scaleY, 0.001f)
        assertEquals(-135f, mapping.offsetX, 0.001f)
        assertEquals(0f, mapping.offsetY, 0.001f)
    }

    @Test
    fun previewDisplayTransformDoesNotApplySensorRotation() {
        val displaySize = CameraStreamConfig.previewDisplaySizeForTransform(
            previewWidth = 1920,
            previewHeight = 1080,
            sensorToDisplayRotation = 90,
            orientationMode = PreviewOrientationMode.ORIGINAL
        )

        assertEquals(1920, displaySize.width)
        assertEquals(1080, displaySize.height)
    }

    @Test
    fun rotatedPreviewDisplayTransformSwapsWideBufferForPortraitDisplay() {
        val displaySize = CameraStreamConfig.previewDisplaySizeForTransform(
            previewWidth = 1920,
            previewHeight = 1080,
            sensorToDisplayRotation = 90,
            orientationMode = PreviewOrientationMode.ROTATED
        )

        assertEquals(1080, displaySize.width)
        assertEquals(1920, displaySize.height)
        assertEquals(90, CameraStreamConfig.previewRotationDegrees(90, PreviewOrientationMode.ROTATED))
        assertEquals(0, CameraStreamConfig.previewRotationDegrees(90, PreviewOrientationMode.ORIGINAL))
    }
}
