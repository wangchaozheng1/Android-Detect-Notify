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
}
