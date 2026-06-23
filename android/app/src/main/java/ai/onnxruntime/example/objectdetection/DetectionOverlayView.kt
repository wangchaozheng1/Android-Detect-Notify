package ai.onnxruntime.example.objectdetection

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import java.util.Locale

internal class DetectionOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 210, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val labelBackgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
        style = Paint.Style.FILL
    }
    private val labelBounds = RectF()

    private var detections: List<OverlayDetection> = emptyList()
    private var classes: List<String> = emptyList()

    fun setDetections(newDetections: List<OverlayDetection>, classNames: List<String>) {
        detections = newDetections
        classes = classNames
        invalidate()
    }

    fun clearDetections() {
        detections = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        detections.forEach { detection ->
            drawDetection(canvas, detection)
        }
    }

    private fun drawDetection(canvas: Canvas, detection: OverlayDetection) {
        val left = detection.left.coerceIn(0f, width.toFloat())
        val top = detection.top.coerceIn(0f, height.toFloat())
        val right = detection.right.coerceIn(0f, width.toFloat())
        val bottom = detection.bottom.coerceIn(0f, height.toFloat())
        if (right <= left || bottom <= top) {
            return
        }

        canvas.drawRect(left, top, right, bottom, boxPaint)

        val className = classes.getOrElse(detection.classIndex) { "class_${detection.classIndex}" }
        val label = String.format(Locale.US, "%s %.2f", className, detection.score)
        val labelWidth = labelPaint.measureText(label)
        val labelHeight = labelPaint.textSize + LABEL_VERTICAL_PADDING * 2f
        val labelLeft = left.coerceAtMost((width - labelWidth - LABEL_HORIZONTAL_PADDING * 2f).coerceAtLeast(0f))
        val labelTop = (top - labelHeight).coerceAtLeast(0f)

        labelBounds.set(
            labelLeft,
            labelTop,
            (labelLeft + labelWidth + LABEL_HORIZONTAL_PADDING * 2f).coerceAtMost(width.toFloat()),
            labelTop + labelHeight
        )
        canvas.drawRoundRect(labelBounds, 4f, 4f, labelBackgroundPaint)
        canvas.drawText(
            label,
            labelBounds.left + LABEL_HORIZONTAL_PADDING,
            labelBounds.bottom - LABEL_VERTICAL_PADDING - 4f,
            labelPaint
        )
    }

    companion object {
        private const val LABEL_HORIZONTAL_PADDING = 8f
        private const val LABEL_VERTICAL_PADDING = 5f
    }
}
