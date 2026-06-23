package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class FloatTensorFlattenerTest {
    @Test
    fun flattensNestedPrimitiveFloatArraysWithoutChangingOrder() {
        val tensor = arrayOf(
            arrayOf(
                floatArrayOf(1f, 2f, 3f),
                floatArrayOf(4f, 5f, 6f)
            )
        )

        val flat = FloatTensorFlattener.flatten(tensor)

        assertArrayEquals(intArrayOf(1, 2, 3), flat.shape)
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f), flat.values, 0f)
    }

    @Test
    fun flattensSinglePrimitiveFloatArray() {
        val flat = FloatTensorFlattener.flatten(floatArrayOf(7f, 8f))

        assertArrayEquals(intArrayOf(2), flat.shape)
        assertArrayEquals(floatArrayOf(7f, 8f), flat.values, 0f)
    }
}
