package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class CoordinateMapperTest {
    @Test
    fun maps_center_box_from_model_space_to_preview_space() {
        val transform = FrameTransform(
            modelInputWidth = 640,
            modelInputHeight = 640,
            sourceWidth = 1280,
            sourceHeight = 720,
            previewWidth = 1920,
            previewHeight = 1080,
            letterboxScale = 0.5f,
            letterboxPadX = 0f,
            letterboxPadY = 140f,
            previewScale = 1.5f,
            previewOffsetX = 0f,
            previewOffsetY = 0f
        )

        val mapped = CoordinateMapper.map(
            DetectionBox(
                centerX = 320f,
                centerY = 320f,
                width = 100f,
                height = 50f,
                score = 0.9f,
                classIndex = 2
            ),
            transform
        )

        assertEquals(810f, mapped.left, 0.5f)
        assertEquals(465f, mapped.top, 0.5f)
        assertEquals(1110f, mapped.right, 0.5f)
        assertEquals(615f, mapped.bottom, 0.5f)
        assertEquals(0.9f, mapped.score, 0.001f)
        assertEquals(2, mapped.classIndex)
    }

    @Test
    fun removes_letterbox_padding_before_mapping() {
        val transform = FrameTransform(
            modelInputWidth = 640,
            modelInputHeight = 640,
            sourceWidth = 1280,
            sourceHeight = 720,
            previewWidth = 1280,
            previewHeight = 720,
            letterboxScale = 0.5f,
            letterboxPadX = 0f,
            letterboxPadY = 140f,
            previewScale = 1f,
            previewOffsetX = 0f,
            previewOffsetY = 0f
        )

        val mapped = CoordinateMapper.map(
            DetectionBox(
                centerX = 320f,
                centerY = 140f,
                width = 80f,
                height = 40f,
                score = 0.7f,
                classIndex = 0
            ),
            transform
        )

        assertEquals(560f, mapped.left, 0.5f)
        assertEquals(0f, mapped.top, 0.5f)
        assertEquals(720f, mapped.right, 0.5f)
        assertEquals(40f, mapped.bottom, 0.5f)
    }

    @Test
    fun clamps_boxes_to_preview_bounds() {
        val transform = FrameTransform(
            modelInputWidth = 640,
            modelInputHeight = 640,
            sourceWidth = 640,
            sourceHeight = 640,
            previewWidth = 320,
            previewHeight = 240,
            letterboxScale = 1f,
            letterboxPadX = 0f,
            letterboxPadY = 0f,
            previewScale = 0.5f,
            previewOffsetX = 0f,
            previewOffsetY = -40f
        )

        val mapped = CoordinateMapper.map(
            DetectionBox(
                centerX = 20f,
                centerY = 20f,
                width = 100f,
                height = 100f,
                score = 0.5f,
                classIndex = 1
            ),
            transform
        )

        assertEquals(0f, mapped.left, 0.001f)
        assertEquals(0f, mapped.top, 0.001f)
        assertEquals(35f, mapped.right, 0.001f)
        assertEquals(0f, mapped.bottom, 0.001f)
    }

    @Test
    fun maps_to_stretched_preview_with_independent_x_and_y_scale() {
        val transform = FrameTransform(
            modelInputWidth = 640,
            modelInputHeight = 640,
            sourceWidth = 640,
            sourceHeight = 320,
            previewWidth = 1280,
            previewHeight = 960,
            letterboxScale = 1f,
            letterboxPadX = 0f,
            letterboxPadY = 160f,
            previewScale = 2f,
            previewScaleY = 3f,
            previewOffsetX = 0f,
            previewOffsetY = 0f
        )

        val mapped = CoordinateMapper.map(
            DetectionBox(
                centerX = 320f,
                centerY = 320f,
                width = 80f,
                height = 80f,
                score = 0.8f,
                classIndex = 0
            ),
            transform
        )

        assertEquals(560f, mapped.left, 0.001f)
        assertEquals(360f, mapped.top, 0.001f)
        assertEquals(720f, mapped.right, 0.001f)
        assertEquals(600f, mapped.bottom, 0.001f)
    }
}
