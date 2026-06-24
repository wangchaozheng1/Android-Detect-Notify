package ai.onnxruntime.example.objectdetection

import android.content.Context

internal class NcnnObjectDetector private constructor(
    private val bridge: NcnnDetectorBridge
) : AutoCloseable {
    fun detect(
        inputTensor: FloatArray,
        config: YoloPostProcessor.Config
    ): Result {
        val expectedValues = NcnnModelAssets.expectedInputValues(config)
        require(inputTensor.size == expectedValues) {
            "Expected RGB NCHW tensor with $expectedValues values, got ${inputTensor.size}"
        }

        val inferenceStartedNs = System.nanoTime()
        val rawOutput = bridge.detect(inputTensor, config.inputWidth, config.inputHeight)
        val inferenceMs = (System.nanoTime() - inferenceStartedNs) / 1_000_000.0

        val postprocessStartedNs = System.nanoTime()
        val detections = YoloPostProcessor.process(
            rawOutput,
            NcnnModelAssets.outputShape(config),
            config
        )
        val postprocessMs = (System.nanoTime() - postprocessStartedNs) / 1_000_000.0
        return Result(detections, inferenceMs, postprocessMs)
    }

    override fun close() {
        bridge.close()
    }

    companion object {
        data class CreateResult(
            val detector: NcnnObjectDetector?,
            val errorMessage: String?
        )

        fun create(context: Context): CreateResult {
            val bridgeResult = NcnnDetectorBridge.create(context)
            val bridge = bridgeResult.detector
                ?: return CreateResult(null, bridgeResult.errorMessage)
            return CreateResult(NcnnObjectDetector(bridge), null)
        }
    }
}
