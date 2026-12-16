package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class HighResTest {
    @Test fun planarMatchesOriginalAcrossAllLevels() {
        val pixels = IntArray(640*640) { it * 31337 }
        val out = FloatArray(3*pixels.size)
        packRgb(pixels, out)
        for (i in pixels.indices) for (c in 0..2)
            assertEquals(((pixels[i] ushr (16-c*8)) and 255)/255f, out[c*pixels.size+i], 0f)
    }
    @Test fun fastPathMatchesTransposedIncludingTies() {
        val n = 8400
        val cfg = YoloPostProcessor.Config(640, 640, 80, .40f, .45f)
        val a = FloatArray(n*84)
        for (i in 0 until n step 241) {
            a[i] = (i%600).toFloat()
            a[i+n] = (i%400).toFloat()
            a[i+2*n] = 15f
            a[i+3*n] = 10f
            a[i+(4+i%80)*n] = .45f
            a[i+83*n] = .45f
        }
        val b = FloatArray(a.size) { a[(it%84)*n + it/84] }
        val expected = YoloPostProcessor.process(b, intArrayOf(1,n,84), cfg)
        assertTrue(expected.isNotEmpty())
        assertEquals(expected, YoloPostProcessor.process(a, intArrayOf(1,84,n), cfg))
    }
    @Test fun accelerationLimitedToPerformanceFine() {
        val o = Options(file = "yolov8n.onnx", backend = "XNNPACK")
        assertEquals("XNNPACK", o.provider)
        assertEquals("CPU", o.copy(eco = true).provider)
        assertEquals("CPU", o.copy(file = "user-test.onnx").provider)
    }
}
