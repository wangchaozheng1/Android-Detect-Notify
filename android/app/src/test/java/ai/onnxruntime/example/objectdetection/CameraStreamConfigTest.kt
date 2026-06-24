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
}
