package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class LumaGateTest {
    @Test fun staticSceneSkipsInferenceAndMotionResumes() {
        val gate = LumaGate()
        var samples = 0
        var active = 0
        for (frame in 0 until 300) {
            if (gate.allow(frame * 1_000_000_000L / 30, 2, 0, 1, false) {
                    samples++
                    it.fill(60)
                }) active++
        }
        assertEquals(20, samples)
        assertEquals(150, active)
        assertTrue(gate.allow(10_000_000_000, 2, 0, 1, false) { it.fill(140, 0, 64) })
        assertTrue(gate.allow(14_900_000_000, 2, 0, 1, false) {})
    }

    @Test fun masksAndExposureDoNotWakeButTrackedTargetStaysActive() {
        val gate = LumaGate()
        fun check(sec: Long, tracked: Boolean = false) = gate.allow(sec * 1_000_000_000, 1, 1L, 1, tracked) {
            it.fill(if (sec == 0L) 40 else 90)
            if (sec > 0) for (row in 0..7) it.fill(230, row * 64, row * 64 + 8)
        }
        assertTrue(check(0))
        assertFalse(check(6))
        assertTrue(check(7, true))
        assertTrue(check(11))
        assertFalse(check(12))
        assertEquals(Long.MIN_VALUE, cellBit(1f, 1f))
    }

    @Test fun lumaUsesCropStrideRotationAndMirror() {
        val data = ByteBuffer.allocate(70 * 140)
        for (y in 0..63) for (x in 0..63) data.put((y + 2) * 140 + (x + 1) * 2, (x + 2*y).toByte())
        val out = IntArray(4096)
        fun first(rotation: Int, mirror: Boolean = false): Int {
            sampleLuma(out, data, 140, 2, 1, 2, 64, 64, rotation, mirror, 64, 64)
            return out.first()
        }
        assertEquals(0, first(0))
        assertEquals(63, first(0, true))
        assertEquals(126, first(90))
        assertEquals(0, first(90, true))
        assertEquals(189, first(180))
        assertEquals(63, first(270))
    }

    @Test fun floatBypassesGateAndCameraMasksAreIndependent() {
        val o = Options(gate = true, frontMask = 1, rearMask = 4)
        assertTrue(o.gated)
        assertFalse(o.copy(fishing = true).gated)
        assertEquals(1L, o.mask)
        assertEquals(4L, o.copy(front = false).mask)
    }
}
