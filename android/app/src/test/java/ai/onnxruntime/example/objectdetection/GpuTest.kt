package ai.onnxruntime.example.objectdetection

import org.junit.Test
import org.junit.Assert.*

class GpuTest {
    @Test fun nhwcKeepsRGBOrder() {
        val dst = FloatArray(6)
        packNhwc(intArrayOf(0xFF112233.toInt(), 0x008000ff), dst)
        assertArrayEquals(floatArrayOf(17f/255, 34f/255, 51f/255, 128f/255, 0f, 1f), dst, 0f)
    }

    @Test fun headScalesAndThreshold() {
        val heads = Array(6) { i ->
            val n = 80 shr (i/2)
            if (i%2 == 0) FloatArray(n*n*64) else FloatArray(n*n*80) { -10f }
        }
        val cfg = YoloPostProcessor.Config(640, 640, 80, .5f, .45f)
        assertTrue(GpuDecoder.decode(heads, cfg).isEmpty())
        for (i in 0..2) heads[i*2+1][80+79-i] = 0f
        val boxes = GpuDecoder.decode(heads, cfg)
        assertEquals(3, boxes.size)
        val regression = Array(3) { i ->
            val data = heads[i*2]
            data[64 + 4] = 8f
            java.nio.FloatBuffer.wrap(data).asReadOnlyBuffer()
        }
        val compact = Array(6) { if (it % 2 == 0) FloatArray(64) else heads[it] }
        val expected = GpuDecoder.decode(heads, cfg)
        assertNotEquals(boxes, expected)
        repeat(2) { assertEquals(expected, GpuDecoder.decode(compact, cfg, regression)) }
        for (i in 0..2) {
            val box = boxes.single { it.classIndex == 79-i }
            val stride = 8 shl i
            assertEquals(stride*1.5f, box.centerX, .001f)
            assertEquals(stride*.5f, box.centerY, .001f)
            assertEquals(stride*15f, box.width, .001f)
            assertEquals(.5f, box.score, .001f)
        }
    }

    @Test fun tallInputLastAnchor() {
        val heads = Array(6) { i ->
            val n = (16 shr (i/2)) * (32 shr (i/2))
            if (i%2 == 0) FloatArray(n*64) else FloatArray(n*80) { -12f }
        }
        heads[1][heads[1].lastIndex] = 1f
        val box = GpuDecoder.decode(heads,YoloPostProcessor.Config(128,256,80,.5f,.45f)).single()
        assertEquals(124f,box.centerX,.001f)
        assertEquals(252f,box.centerY,.001f)
        assertEquals(79,box.classIndex)
    }

    @Test fun delegatesOnlyApplyToBuiltInFineModel() {
        for (name in listOf("NNAPI","GPU","GPU32")) {
            val o = Options(file = "yolov8n.onnx", backend = name)
            assertTrue(o.pipeline)
            assertEquals(name != "NNAPI", o.gpu)
            assertFalse(o.copy(eco = true).gpu)
            assertEquals("CPU", o.copy(file = "user-model.onnx").provider)
        }
    }
}
