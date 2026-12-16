package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class PowerModeTest {
    @Test fun performanceUsesSavedThreads() {
        val o = Options(threads = 4)
        assertEquals(4, o.cpuThreads)
        assertEquals(30, o.cameraRate)
        assertEquals(0L, o.intervalNs)
        assertFalse(o.background)
    }
    @Test fun ecoLimitsWorkWithoutReplacingModel() {
        val o = Options(file = "user-123-test.ort", threads = 5, eco = true)
        assertEquals(1, o.cpuThreads)
        assertEquals(15, o.cameraRate)
        assertTrue(o.intervalNs > 100000000L)
        val restored = o.copy(eco = false)
        assertEquals(5, restored.cpuThreads)
        assertEquals(o.file, restored.file)
    }
}
