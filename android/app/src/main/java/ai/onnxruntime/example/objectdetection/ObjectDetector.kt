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
        inputTensor: FloatBuffer,
        ortEnv: OrtEnvironment,
        ortSession: OrtSession,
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
        val inputName = ortSession.inputInfo.keys.first()
        val tensor = OnnxTensor.createTensor(
            ortEnv,
            inputTensor,
            tensorShape
        )

        tensor.use {
            val inferenceStartedNs = System.nanoTime()
            val output = ortSession.run(Collections.singletonMap(inputName, tensor))
            val inferenceMs = (System.nanoTime() - inferenceStartedNs) / 1_000_000.0
            output.use {
                val postprocessStartedNs = System.nanoTime()
                val raw = output.get(0) as OnnxTensor
                val buffer = raw.floatBuffer
                val values = FloatArray(buffer.remaining())
                buffer.get(values)
                val detections = YoloPostProcessor.process(values, raw.info.shape.map { it.toInt() }.toIntArray(), config)
                val postprocessMs = (System.nanoTime() - postprocessStartedNs) / 1_000_000.0
                return Result(detections, inferenceMs, postprocessMs)
            }
        }
    }
}
