package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class NcnnModelAssetsTest {
    @Test
    fun defines_yolov8n_ncnn_asset_contract() {
        assertEquals("ncnn/yolov8n.ncnn.param", NcnnModelAssets.PARAM_ASSET_PATH)
        assertEquals("ncnn/yolov8n.ncnn.bin", NcnnModelAssets.BIN_ASSET_PATH)
        assertEquals("in0", NcnnModelAssets.INPUT_NAME)
        assertEquals("out0", NcnnModelAssets.OUTPUT_NAME)
        assertEquals(640, NcnnModelAssets.INPUT_SIZE)
        assertEquals(8400, NcnnModelAssets.CANDIDATE_COUNT)
    }

    @Test
    fun computes_output_shape_for_app_side_yolo_postprocess() {
        val config = YoloPostProcessor.Config(
            inputWidth = 640,
            inputHeight = 640,
            classCount = 80,
            confidenceThreshold = 0.25f,
            iouThreshold = 0.45f
        )

        assertArrayEquals(intArrayOf(1, 84, 8400), NcnnModelAssets.outputShape(config))
        assertEquals(1_228_800, NcnnModelAssets.expectedInputValues(config))
    }
}
