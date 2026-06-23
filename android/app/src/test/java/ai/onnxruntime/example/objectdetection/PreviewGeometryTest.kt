package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewGeometryTest {
    @Test
    fun scaleDownToFitKeepsSquareStreamAspect() {
        val size = PreviewGeometry.scaleDownToFit(
            width = 1080,
            height = 1080,
            maxWidth = 1280,
            maxHeight = 720
        )

        assertEquals(720, size.width)
        assertEquals(720, size.height)
    }

    @Test
    fun scaleDownToFitKeepsWideStreamAspect() {
        val size = PreviewGeometry.scaleDownToFit(
            width = 1920,
            height = 1080,
            maxWidth = 1280,
            maxHeight = 720
        )

        assertEquals(1280, size.width)
        assertEquals(720, size.height)
    }

    @Test
    fun centerCropMappingFillsPortraitOverlayWithoutStretching() {
        val mapping = PreviewGeometry.centerCropMapping(
            sourceWidth = 720,
            sourceHeight = 1280,
            viewWidth = 1080,
            viewHeight = 2400
        )

        assertEquals(1.875f, mapping.scale, 0.001f)
        assertEquals(-135f, mapping.offsetX, 0.001f)
        assertEquals(0f, mapping.offsetY, 0.001f)
    }

    @Test
    fun fitCenterViewportKeepsPortraitFrameAspectWithoutStretching() {
        val viewport = PreviewGeometry.fitCenterViewport(
            sourceWidth = 720,
            sourceHeight = 1280,
            containerWidth = 1080,
            containerHeight = 2400
        )

        assertEquals(1080, viewport.width)
        assertEquals(1920, viewport.height)
        assertEquals(0, viewport.offsetX)
        assertEquals(240, viewport.offsetY)
    }

    @Test
    fun fitCenterMappingKeepsFullSourceInsideOverlay() {
        val mapping = PreviewGeometry.fitCenterMapping(
            sourceWidth = 720,
            sourceHeight = 1280,
            viewWidth = 1080,
            viewHeight = 1920
        )

        assertEquals(1.5f, mapping.scale, 0.001f)
        assertEquals(0f, mapping.offsetX, 0.001f)
        assertEquals(0f, mapping.offsetY, 0.001f)
    }

    @Test
    fun fitCenterViewportKeepsLandscapeFrameAspectWithoutStretching() {
        val viewport = PreviewGeometry.fitCenterViewport(
            sourceWidth = 1280,
            sourceHeight = 720,
            containerWidth = 2400,
            containerHeight = 1080
        )

        assertEquals(1920, viewport.width)
        assertEquals(1080, viewport.height)
        assertEquals(240, viewport.offsetX)
        assertEquals(0, viewport.offsetY)
    }
}
