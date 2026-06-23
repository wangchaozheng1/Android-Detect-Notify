package ai.onnxruntime.example.objectdetection

import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt

internal data class PreviewMapping(
    val scale: Float,
    val scaleY: Float = scale,
    val offsetX: Float,
    val offsetY: Float
)

internal data class PreviewViewport(
    val width: Int,
    val height: Int,
    val offsetX: Int,
    val offsetY: Int
)

internal object PreviewGeometry {
    fun scaleDownToFit(
        width: Int,
        height: Int,
        maxWidth: Int,
        maxHeight: Int
    ): PreviewViewport {
        val safeWidth = width.coerceAtLeast(1)
        val safeHeight = height.coerceAtLeast(1)
        val scale = min(
            1f,
            min(maxWidth.coerceAtLeast(1) / safeWidth.toFloat(), maxHeight.coerceAtLeast(1) / safeHeight.toFloat())
        )
        return PreviewViewport(
            width = (safeWidth * scale).roundToInt().coerceAtLeast(1),
            height = (safeHeight * scale).roundToInt().coerceAtLeast(1),
            offsetX = 0,
            offsetY = 0
        )
    }

    fun stretchMapping(
        sourceWidth: Int,
        sourceHeight: Int,
        viewWidth: Int,
        viewHeight: Int
    ): PreviewMapping {
        return PreviewMapping(
            scale = viewWidth.coerceAtLeast(1) / sourceWidth.coerceAtLeast(1).toFloat(),
            scaleY = viewHeight.coerceAtLeast(1) / sourceHeight.coerceAtLeast(1).toFloat(),
            offsetX = 0f,
            offsetY = 0f
        )
    }

    fun centerCropMapping(
        sourceWidth: Int,
        sourceHeight: Int,
        viewWidth: Int,
        viewHeight: Int
    ): PreviewMapping {
        val safeSourceWidth = sourceWidth.coerceAtLeast(1).toFloat()
        val safeSourceHeight = sourceHeight.coerceAtLeast(1).toFloat()
        val safeViewWidth = viewWidth.coerceAtLeast(1).toFloat()
        val safeViewHeight = viewHeight.coerceAtLeast(1).toFloat()
        val scale = max(safeViewWidth / safeSourceWidth, safeViewHeight / safeSourceHeight)
        return PreviewMapping(
            scale = scale,
            offsetX = (safeViewWidth - safeSourceWidth * scale) / 2f,
            offsetY = (safeViewHeight - safeSourceHeight * scale) / 2f
        )
    }

    fun fitCenterMapping(
        sourceWidth: Int,
        sourceHeight: Int,
        viewWidth: Int,
        viewHeight: Int
    ): PreviewMapping {
        val safeSourceWidth = sourceWidth.coerceAtLeast(1).toFloat()
        val safeSourceHeight = sourceHeight.coerceAtLeast(1).toFloat()
        val safeViewWidth = viewWidth.coerceAtLeast(1).toFloat()
        val safeViewHeight = viewHeight.coerceAtLeast(1).toFloat()
        val scale = min(safeViewWidth / safeSourceWidth, safeViewHeight / safeSourceHeight)
        return PreviewMapping(
            scale = scale,
            offsetX = (safeViewWidth - safeSourceWidth * scale) / 2f,
            offsetY = (safeViewHeight - safeSourceHeight * scale) / 2f
        )
    }

    fun fitCenterViewport(
        sourceWidth: Int,
        sourceHeight: Int,
        containerWidth: Int,
        containerHeight: Int
    ): PreviewViewport {
        val mapping = fitCenterMapping(sourceWidth, sourceHeight, containerWidth, containerHeight)
        val width = (sourceWidth.coerceAtLeast(1) * mapping.scale).roundToInt().coerceAtLeast(1)
        val height = (sourceHeight.coerceAtLeast(1) * mapping.scale).roundToInt().coerceAtLeast(1)
        return PreviewViewport(
            width = width,
            height = height,
            offsetX = ((containerWidth.coerceAtLeast(1) - width) / 2f).roundToInt(),
            offsetY = ((containerHeight.coerceAtLeast(1) - height) / 2f).roundToInt()
        )
    }
}
