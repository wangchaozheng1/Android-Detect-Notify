package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import java.nio.FloatBuffer

internal data class Result(
    val detections: List<DetectionBox>,
    val inferenceMs: Double,
    val postprocessMs: Double
)

internal class ObjectDetector {
    private var scratch = FloatArray(0)
    fun detect(
        inputTensor: FloatBuffer,
        ortEnv: OrtEnvironment,
        engine: Engine,
        config: YoloPostProcessor.Config
    ): Result {
        val expectedValues = 3 * config.inputWidth * config.inputHeight
        require(inputTensor.remaining() == expectedValues) {
            "Expected RGB NCHW tensor with $expectedValues values, got ${inputTensor.remaining()}"
        }

        val tensorShape = longArrayOf(
            1,
            3,
            config.inputHeight.toLong(),
            config.inputWidth.toLong()
        )
        val tensor = OnnxTensor.createTensor(
            ortEnv,
            inputTensor,
            tensorShape
        )

        tensor.use {
            val inferenceStartedNs = System.nanoTime()
            val output = engine.run(tensor)
            val inferenceMs = (System.nanoTime() - inferenceStartedNs) / 1_000_000.0
            output.use {
                val postprocessStartedNs = System.nanoTime()
                val raw = output.get(0) as OnnxTensor
                val buffer = engine.output?.duplicate() ?: raw.floatBuffer
                if (scratch.size != buffer.remaining()) scratch = FloatArray(buffer.remaining())
                val values = scratch
                buffer.get(values)
                val detections = YoloPostProcessor.process(values, raw.info.shape.map { it.toInt() }.toIntArray(), config)
                val postprocessMs = (System.nanoTime() - postprocessStartedNs) / 1_000_000.0
                return Result(detections, inferenceMs, postprocessMs)
            }
        }
    }
}
