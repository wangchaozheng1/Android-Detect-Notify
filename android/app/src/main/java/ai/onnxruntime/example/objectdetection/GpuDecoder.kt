package ai.onnxruntime.example.objectdetection

import kotlin.math.exp
import kotlin.math.ln

internal object GpuDecoder {
    fun decode(heads: Array<FloatArray>, config: YoloPostProcessor.Config,
               regression: Array<java.nio.FloatBuffer>? = null): List<DetectionBox> {
        val minLogit = ln(config.confidenceThreshold / (1f - config.confidenceThreshold))
        val boxes = mutableListOf<DetectionBox>()
        for (scale in 0..2) {
            val stride = 8 shl scale
            val cols = config.inputWidth / stride
            val rows = config.inputHeight / stride
            val distances = heads[2 * scale]
            val scores = heads[2 * scale + 1]
            var index = 0
            for (anchor in 0 until cols * rows) {
                val end = index + 80
                var best = -1
                var logit = minLogit
                while (index < end) {
                    val score = scores[index]
                    if (score >= logit && (score > logit || best < 0) && score.isFinite()) {
                        logit = score
                        best = index
                    }
                    index++
                }
                if (best < 0) continue
                val base = if (regression == null) anchor * 64 else {
                    val view = regression[scale]
                    view.position(anchor * 64)
                    view.get(distances, 0, 64)
                    0
                }
                val l = distance(distances, base)
                val t = distance(distances, base + 16)
                val r = distance(distances, base + 32)
                val b = distance(distances, base + 48)
                if (!(l + t + r + b).isFinite()) continue
                boxes.add(DetectionBox(
                    (anchor % cols + .5f + (r-l)*.5f)*stride, (anchor / cols + .5f + (b-t)*.5f)*stride,
                    (l+r)*stride, (t+b)*stride, 1f / (1f + exp(-logit)), best % 80))
            }
        }
        return YoloPostProcessor.nms(boxes, config.iouThreshold)
    }

    private fun distance(values: FloatArray, offset: Int): Float {
        var peak = values[offset]
        for (i in 1..15) peak = maxOf(peak, values[offset+i])
        var sum = 0f
        var weighted = 0f
        for (i in 0..15) {
            val prob = exp(values[offset+i] - peak)
            sum += prob
            weighted += i * prob
        }
        return weighted / sum
    }
}
