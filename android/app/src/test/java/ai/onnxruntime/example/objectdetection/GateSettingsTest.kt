package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class GateSettingsTest {
    @Test fun thresholdsAndBrightnessOutliers() {
        fun wake(changed: Int, threshold: Int): Boolean {
            val gate = LumaGate()
            gate.allow(0, 2, 0, threshold, false) { it.fill(0) }
            val result = gate.allow(6_000_000_000L, 2, 0, threshold, false) { it.fill(250, 0, changed) }
            assertEquals(changed * 100 / 4096, gate.changedPercent)
            assertEquals(if (result) 5 else 0, gate.remaining)
            return result
        }
        assertFalse(wake(819, 20))
        assertTrue(wake(820, 20))
        assertTrue(wake(41, 1))
        assertFalse(wake(4095, 100))
        assertTrue(wake(4096, 100))
    }

    @Test fun defaultsKeepDestinationsDisabledAndPreserveNames() {
        val original = Options(armed = true, sms = true, remote = true, hook = "private",
            recipient = "test", frontMask = 42, changePercent = 99, alertNames = mapOf("a" to "b"))
        for (all in listOf(false, true)) {
            val reset = original.defaults(all)
            assertFalse(reset.armed || reset.sms || reset.remote)
            assertEquals(20, reset.changePercent)
            assertEquals(original.hook, reset.hook)
            assertEquals(original.recipient, reset.recipient)
            assertEquals(original.alertNames, reset.alertNames)
            assertEquals(if (all) 0L else 42L, reset.frontMask)
        }
    }
}
