package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class DetectorBackendTest {
    @Test
    fun fastModeTriesNnapiThenXnnpackThenCpu() {
        assertEquals(
            listOf(DetectorBackend.NNAPI, DetectorBackend.XNNPACK, DetectorBackend.CPU),
            DetectorBackend.fastFallbackOrder()
        )
    }
}
