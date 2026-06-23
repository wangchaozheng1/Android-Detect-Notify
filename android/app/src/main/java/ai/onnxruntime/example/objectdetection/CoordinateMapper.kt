package ai.onnxruntime.example.objectdetection

internal object CoordinateMapper {
    fun map(box: DetectionBox, transform: FrameTransform): OverlayDetection {
        val leftInModel = box.centerX - box.width / 2f
        val topInModel = box.centerY - box.height / 2f
        val rightInModel = box.centerX + box.width / 2f
        val bottomInModel = box.centerY + box.height / 2f

        val scale = transform.letterboxScale.coerceAtLeast(0.0001f)
        val leftInSource = (leftInModel - transform.letterboxPadX) / scale
        val topInSource = (topInModel - transform.letterboxPadY) / scale
        val rightInSource = (rightInModel - transform.letterboxPadX) / scale
        val bottomInSource = (bottomInModel - transform.letterboxPadY) / scale

        val left = leftInSource * transform.previewScale + transform.previewOffsetX
        val top = topInSource * transform.previewScaleY + transform.previewOffsetY
        val right = rightInSource * transform.previewScale + transform.previewOffsetX
        val bottom = bottomInSource * transform.previewScaleY + transform.previewOffsetY

        return OverlayDetection(
            left = left.coerceIn(0f, transform.previewWidth.toFloat()),
            top = top.coerceIn(0f, transform.previewHeight.toFloat()),
            right = right.coerceIn(0f, transform.previewWidth.toFloat()),
            bottom = bottom.coerceIn(0f, transform.previewHeight.toFloat()),
            score = box.score,
            classIndex = box.classIndex
        )
    }
}
