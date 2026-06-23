package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import java.util.Collections

internal data class Result(
    val detections: List<DetectionBox>,
    val inferenceMs: Double,
    val postprocessMs: Double
)

internal class ObjectDetector {
    fun detect(
        inputTensor: FloatArray,
        ortEnv: OrtEnvironment,
        ortSession: OrtSession,
        config: YoloPostProcessor.Config
    ): Result {
        val expectedValues = 3 * config.inputWidth * config.inputHeight
        require(inputTensor.size == expectedValues) {
            "Expected RGB NCHW tensor with $expectedValues values, got ${inputTensor.size}"
        }

        val tensorShape = longArrayOf(
            1,
            3,
            config.inputHeight.toLong(),
            config.inputWidth.toLong()
        )
        val inputName = ortSession.inputInfo.keys.first()
        val tensor = OnnxTensor.createTensor(
            ortEnv,
            FloatBuffer.wrap(inputTensor),
            tensorShape
        )

        tensor.use {
            val inferenceStartedNs = System.nanoTime()
            val output = ortSession.run(Collections.singletonMap(inputName, tensor))
            val inferenceMs = (System.nanoTime() - inferenceStartedNs) / 1_000_000.0
            output.use {
                val postprocessStartedNs = System.nanoTime()
                val flatOutput = flattenFloatTensor(output.get(0).value)
                val detections = YoloPostProcessor.process(flatOutput.values, flatOutput.shape, config)
                val postprocessMs = (System.nanoTime() - postprocessStartedNs) / 1_000_000.0
                return Result(detections, inferenceMs, postprocessMs)
            }
        }
    }

    private fun flattenFloatTensor(value: Any?): FlatTensor {
        val shape = inferShape(value)
        val values = ArrayList<Float>()
        appendValues(value, values)
        return FlatTensor(FloatArray(values.size) { values[it] }, shape)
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

    private fun appendValues(value: Any?, output: MutableList<Float>) {
        when (value) {
            is FloatArray -> value.forEach { output.add(it) }
            is Array<*> -> value.forEach { appendValues(it, output) }
            is Number -> output.add(value.toFloat())
            else -> throw IllegalArgumentException("Unsupported ONNX output value type ${value?.javaClass?.name ?: "null"}")
        }
    }

    private data class FlatTensor(
        val values: FloatArray,
        val shape: IntArray
    )
}
