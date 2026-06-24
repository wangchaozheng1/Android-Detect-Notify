package ai.onnxruntime.example.objectdetection

internal object NcnnModelAssets {
    const val PARAM_ASSET_PATH = "ncnn/yolov8n.ncnn.param"
    const val BIN_ASSET_PATH = "ncnn/yolov8n.ncnn.bin"
    const val METADATA_ASSET_PATH = "ncnn/metadata.txt"
    const val INPUT_NAME = "in0"
    const val OUTPUT_NAME = "out0"
    const val INPUT_SIZE = 640
    const val CANDIDATE_COUNT = 8400
    const val DISPLAY_NAME = "NCNN CPU"

    fun outputShape(config: YoloPostProcessor.Config): IntArray {
        return intArrayOf(1, config.classCount + 4, CANDIDATE_COUNT)
    }

    fun expectedInputValues(config: YoloPostProcessor.Config): Int {
        return 3 * config.inputWidth * config.inputHeight
    }
}
