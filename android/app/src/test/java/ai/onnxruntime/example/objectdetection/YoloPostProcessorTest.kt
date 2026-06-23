package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class YoloPostProcessorTest {
    private val config = YoloPostProcessor.Config(
        inputWidth = 640,
        inputHeight = 640,
        classCount = 2,
        confidenceThreshold = 0.25f,
        iouThreshold = 0.5f
    )

    @Test
    fun parses_ultralytics_attr_first_output_without_objectness() {
        val values = floatArrayOf(
            // x for 3 candidates
            100f, 104f, 500f,
            // y
            120f, 124f, 500f,
            // w
            80f, 82f, 40f,
            // h
            60f, 62f, 40f,
            // class 0 scores
            0.90f, 0.80f, 0.10f,
            // class 1 scores
            0.05f, 0.10f, 0.70f
        )

        val detections = YoloPostProcessor.process(values, intArrayOf(1, 6, 3), config)

        assertEquals(2, detections.size)
        assertBox(detections[0], 100f, 120f, 80f, 60f, 0.90f, 0)
        assertBox(detections[1], 500f, 500f, 40f, 40f, 0.70f, 1)
    }

    @Test
    fun parses_candidate_first_output_with_objectness() {
        val values = floatArrayOf(
            // x, y, w, h, objectness, class0, class1
            120f, 160f, 50f, 40f, 0.80f, 0.50f, 0.25f,
            300f, 310f, 20f, 30f, 0.90f, 0.10f, 0.70f
        )

        val detections = YoloPostProcessor.process(values, intArrayOf(1, 2, 7), config)

        assertEquals(2, detections.size)
        assertBox(detections[0], 300f, 310f, 20f, 30f, 0.63f, 1)
        assertBox(detections[1], 120f, 160f, 50f, 40f, 0.40f, 0)
    }

    @Test
    fun nms_suppresses_overlapping_boxes_only_within_same_class() {
        val boxes = listOf(
            DetectionBox(centerX = 100f, centerY = 100f, width = 100f, height = 100f, score = 0.90f, classIndex = 0),
            DetectionBox(centerX = 105f, centerY = 105f, width = 100f, height = 100f, score = 0.80f, classIndex = 0),
            DetectionBox(centerX = 105f, centerY = 105f, width = 100f, height = 100f, score = 0.70f, classIndex = 1)
        )

        val kept = YoloPostProcessor.nms(boxes, iouThreshold = 0.5f)

        assertEquals(2, kept.size)
        assertBox(kept[0], 100f, 100f, 100f, 100f, 0.90f, 0)
        assertBox(kept[1], 105f, 105f, 100f, 100f, 0.70f, 1)
    }

    @Test
    fun rejects_unsupported_output_shape() {
        try {
            YoloPostProcessor.process(FloatArray(8), intArrayOf(1, 2, 4), config)
        } catch (e: IllegalArgumentException) {
            assertEquals("Unsupported YOLO output shape [1, 2, 4] for 2 classes", e.message)
            return
        }

        throw AssertionError("Expected IllegalArgumentException")
    }

    private fun assertBox(
        box: DetectionBox,
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
        score: Float,
        classIndex: Int
    ) {
        assertEquals(centerX, box.centerX, 0.001f)
        assertEquals(centerY, box.centerY, 0.001f)
        assertEquals(width, box.width, 0.001f)
        assertEquals(height, box.height, 0.001f)
        assertEquals(score, box.score, 0.001f)
        assertEquals(classIndex, box.classIndex)
    }
}
