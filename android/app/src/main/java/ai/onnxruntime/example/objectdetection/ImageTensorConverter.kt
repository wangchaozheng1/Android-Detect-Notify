package ai.onnxruntime.example.objectdetection

internal object ImageTensorConverter {
    fun argbToNchwFloat(pixels: IntArray, width: Int, height: Int): FloatArray {
        val pixelCount = width * height
        require(pixels.size >= pixelCount) {
            "Expected at least $pixelCount pixels for ${width}x$height image, got ${pixels.size}"
        }

        val tensor = FloatArray(pixelCount * 3)
        val greenOffset = pixelCount
        val blueOffset = pixelCount * 2

        for (index in 0 until pixelCount) {
            val pixel = pixels[index]
            tensor[index] = ((pixel shr 16) and 0xFF) / 255f
            tensor[greenOffset + index] = ((pixel shr 8) and 0xFF) / 255f
            tensor[blueOffset + index] = (pixel and 0xFF) / 255f
        }

        return tensor
    }
}
