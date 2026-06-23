package ai.onnxruntime.example.objectdetection

internal data class FlatFloatTensor(
    val values: FloatArray,
    val shape: IntArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FlatFloatTensor) return false
        return values.contentEquals(other.values) && shape.contentEquals(other.shape)
    }

    override fun hashCode(): Int {
        var result = values.contentHashCode()
        result = 31 * result + shape.contentHashCode()
        return result
    }
}

internal object FloatTensorFlattener {
    fun flatten(value: Any?): FlatFloatTensor {
        val shape = inferShape(value)
        val values = FloatArray(valueCount(shape))
        val written = appendValues(value, values, 0)
        return FlatFloatTensor(
            values = if (written == values.size) values else values.copyOf(written),
            shape = shape
        )
    }

    private fun inferShape(value: Any?): IntArray {
        return when (value) {
            is FloatArray -> intArrayOf(value.size)
            is Array<*> -> {
                val firstChild = value.firstOrNull { it != null }
                intArrayOf(value.size) + inferShape(firstChild)
            }
            is Number -> intArrayOf()
            else -> throw IllegalArgumentException("Unsupported ONNX output value type ${value?.javaClass?.name ?: "null"}")
        }
    }

    private fun valueCount(shape: IntArray): Int {
        if (shape.isEmpty()) return 1
        var count = 1
        for (dimension in shape) {
            count *= dimension.coerceAtLeast(0)
        }
        return count
    }

    private fun appendValues(value: Any?, output: FloatArray, offset: Int): Int {
        return when (value) {
            is FloatArray -> {
                value.copyInto(output, destinationOffset = offset)
                offset + value.size
            }
            is Array<*> -> {
                var nextOffset = offset
                value.forEach {
                    nextOffset = appendValues(it, output, nextOffset)
                }
                nextOffset
            }
            is Number -> {
                output[offset] = value.toFloat()
                offset + 1
            }
            else -> throw IllegalArgumentException("Unsupported ONNX output value type ${value?.javaClass?.name ?: "null"}")
        }
    }
}
