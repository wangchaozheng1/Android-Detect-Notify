package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimePerformanceConfigTest {
    @Test
    fun minimumInferenceIntervalDoesNotCapBelowTwentyFps() {
        assertTrue(RealtimePerformanceConfig.MIN_INFERENCE_INTERVAL_MS <= 50L)
    }

    @Test
    fun singleFrameInFlightRemainsTheQueueControl() {
        assertEquals(1, RealtimePerformanceConfig.MAX_IN_FLIGHT_FRAMES)
    }

    @Test
    fun ncnnThreadCountCanBeTunedIndependentlyFromOnnxRuntime() {
        assertEquals(4, RealtimePerformanceConfig.NCNN_THREADS)
        assertEquals(2, RealtimePerformanceConfig.INTRA_OP_THREADS)
    }
}
