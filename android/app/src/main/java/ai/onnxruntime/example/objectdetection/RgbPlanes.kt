package ai.onnxruntime.example.objectdetection

private val normalized = FloatArray(256) { it / 255f }

// One bulk upload avoids 1,228,800 individual direct-buffer writes per 640² frame.
internal fun packRgb(pixels: IntArray, planes: FloatArray) {
    val n = pixels.size
    require(planes.size == n * 3)
    for (i in pixels.indices) {
        val p = pixels[i]
        planes[i] = normalized[(p ushr 16) and 255]
        planes[i+n] = normalized[(p ushr 8) and 255]
        planes[i+2*n] = normalized[p and 255]
    }
}

internal fun packNhwc(pixels: IntArray, output: FloatArray) {
    require(output.size == pixels.size * 3)
    var j = 0
    for (p in pixels) {
        output[j++] = normalized[(p ushr 16) and 255]
        output[j++] = normalized[(p ushr 8) and 255]
        output[j++] = normalized[p and 255]
    }
}
