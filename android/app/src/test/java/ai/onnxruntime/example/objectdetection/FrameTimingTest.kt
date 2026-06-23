package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameTimingTest {
    @Test
    fun totalMsAddsMeasuredStages() {
        val timing = FrameTiming(
            preprocessMs = 11.5,
            inferenceMs = 22.0,
            postprocessMs = 3.5
        )

        assertEquals(37.0, timing.totalMs, 0.0001)
    }
}
