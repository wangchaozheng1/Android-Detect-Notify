package ai.onnxruntime.example.objectdetection

import kotlin.math.max
import kotlin.math.min

internal object YoloPostProcessor {
    data class Config(
        val inputWidth: Int,
        val inputHeight: Int,
        val classCount: Int,
        val confidenceThreshold: Float,
        val iouThreshold: Float
    )

    fun process(values: FloatArray, shape: IntArray, config: Config): List<DetectionBox> {
        val layout = resolveLayout(shape, config.classCount)
        if (values.size < layout.candidateCount * layout.attributeCount) {
            throw IllegalArgumentException(
                "YOLO output has ${values.size} values but shape ${shape.contentToString()} requires ${layout.candidateCount * layout.attributeCount}"
            )
        }

        val hasObjectness = layout.attributeCount == config.classCount + 5
        val classOffset = if (hasObjectness) 5 else 4
        val detections = mutableListOf<DetectionBox>()

        for (candidateIndex in 0 until layout.candidateCount) {
            val objectness = if (hasObjectness) {
                layout.value(values, candidateIndex, 4)
            } else {
                1f
            }

            var bestClass = -1
            var bestScore = Float.NEGATIVE_INFINITY
            for (classIndex in 0 until config.classCount) {
                val classScore = layout.value(values, candidateIndex, classOffset + classIndex)
                val score = objectness * classScore
                if (score > bestScore) {
                    bestScore = score
                    bestClass = classIndex
                }
            }

            if (bestScore < config.confidenceThreshold) {
                continue
            }

            val width = layout.value(values, candidateIndex, 2)
            val height = layout.value(values, candidateIndex, 3)
            if (width <= 0f || height <= 0f) {
                continue
            }

            detections += DetectionBox(
                centerX = layout.value(values, candidateIndex, 0),
                centerY = layout.value(values, candidateIndex, 1),
                width = width,
                height = height,
                score = bestScore,
                classIndex = bestClass
            )
        }

        return nms(detections, config.iouThreshold)
    }

    fun nms(boxes: List<DetectionBox>, iouThreshold: Float): List<DetectionBox> {
        val kept = mutableListOf<DetectionBox>()
        for (candidate in boxes.sortedByDescending { it.score }) {
            val overlapsKeptBox = kept.any { keptBox ->
                keptBox.classIndex == candidate.classIndex && iou(keptBox, candidate) > iouThreshold
            }
            if (!overlapsKeptBox) {
                kept += candidate
            }
        }
        return kept
    }

    private fun resolveLayout(shape: IntArray, classCount: Int): OutputLayout {
        val attributeCountWithoutObjectness = classCount + 4
        val attributeCountWithObjectness = classCount + 5
        if (shape.size != 3 || shape[0] != 1) {
            throw unsupportedShape(shape, classCount)
        }

        val second = shape[1]
        val third = shape[2]
        return when {
            second == attributeCountWithoutObjectness || second == attributeCountWithObjectness -> {
                OutputLayout(attributeCount = second, candidateCount = third, attrFirst = true)
            }
            third == attributeCountWithoutObjectness || third == attributeCountWithObjectness -> {
                OutputLayout(attributeCount = third, candidateCount = second, attrFirst = false)
            }
            else -> throw unsupportedShape(shape, classCount)
        }
    }

    private fun unsupportedShape(shape: IntArray, classCount: Int): IllegalArgumentException {
        return IllegalArgumentException("Unsupported YOLO output shape ${shape.contentToString()} for $classCount classes")
    }

    private fun iou(first: DetectionBox, second: DetectionBox): Float {
        val firstLeft = first.centerX - first.width / 2f
        val firstTop = first.centerY - first.height / 2f
        val firstRight = first.centerX + first.width / 2f
        val firstBottom = first.centerY + first.height / 2f

        val secondLeft = second.centerX - second.width / 2f
        val secondTop = second.centerY - second.height / 2f
        val secondRight = second.centerX + second.width / 2f
        val secondBottom = second.centerY + second.height / 2f

        val intersectionLeft = max(firstLeft, secondLeft)
        val intersectionTop = max(firstTop, secondTop)
        val intersectionRight = min(firstRight, secondRight)
        val intersectionBottom = min(firstBottom, secondBottom)
        val intersectionWidth = max(0f, intersectionRight - intersectionLeft)
        val intersectionHeight = max(0f, intersectionBottom - intersectionTop)
        val intersectionArea = intersectionWidth * intersectionHeight
        val firstArea = first.width * first.height
        val secondArea = second.width * second.height
        val unionArea = firstArea + secondArea - intersectionArea
        if (unionArea <= 0f) {
            return 0f
        }
        return intersectionArea / unionArea
    }

    private data class OutputLayout(
        val attributeCount: Int,
        val candidateCount: Int,
        val attrFirst: Boolean
    ) {
        fun value(values: FloatArray, candidateIndex: Int, attributeIndex: Int): Float {
            return if (attrFirst) {
                values[attributeIndex * candidateCount + candidateIndex]
            } else {
                values[candidateIndex * attributeCount + attributeIndex]
            }
        }
    }
}
