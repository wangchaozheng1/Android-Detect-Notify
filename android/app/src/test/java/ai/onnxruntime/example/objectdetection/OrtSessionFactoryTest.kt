package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class OrtSessionFactoryTest {
    @Test
    fun selectedBackendTextIncludesFallbackReasonWhenPresent() {
        val metadata = OrtSessionFactory.Metadata(
            requestedBackend = DetectorBackend.NNAPI,
            selectedBackend = DetectorBackend.CPU,
            fallbackReason = "NNAPI init failed"
        )

        assertEquals(
            "ONNX CPU (requested ONNX NNAPI; fallback: NNAPI init failed)",
            metadata.displayText()
        )
    }

    @Test
    fun selectedBackendTextOmitsFallbackWhenSelectedAsRequested() {
        val metadata = OrtSessionFactory.Metadata(
            requestedBackend = DetectorBackend.XNNPACK,
            selectedBackend = DetectorBackend.XNNPACK,
            fallbackReason = null
        )

        assertEquals("ONNX XNNPACK", metadata.displayText())
    }
}
