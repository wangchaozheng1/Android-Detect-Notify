package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageTensorConverterTest {
    @Test
    fun converts_argb_pixels_to_rgb_nchw_float_tensor() {
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()

        val tensor = ImageTensorConverter.argbToNchwFloat(
            pixels = intArrayOf(red, blue),
            width = 2,
            height = 1
        )

        assertEquals(6, tensor.size)
        assertEquals(1f, tensor[0], 0.001f)
        assertEquals(0f, tensor[1], 0.001f)
        assertEquals(0f, tensor[2], 0.001f)
        assertEquals(0f, tensor[3], 0.001f)
        assertEquals(0f, tensor[4], 0.001f)
        assertEquals(1f, tensor[5], 0.001f)
    }
}
