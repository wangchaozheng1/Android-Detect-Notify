package ai.onnxruntime.example.objectdetection

internal data class ModelRuntimeDetails(
    val modelFileName: String,
    val modelBytes: Long,
    val modelSha256: String,
    val ortVersion: String,
    val backend: String,
    val inputDescriptions: List<String>,
    val outputDescriptions: List<String>,
    val inferenceInputSize: String,
    val classCount: Int,
    val classSource: String,
    val onnxIrVersion: String?,
    val opsetVersion: String?
)

internal data class CameraRuntimeDetails(
    val permissionGranted: Boolean,
    val cameraId: String,
    val facing: String,
    val previewSize: String,
    val inferenceSize: String,
    val sensorOrientation: Int,
    val sessionActive: Boolean,
    val lastFrameAgeMs: Long?,
    val droppedFrames: Int
)

internal object ModelDetails {
    fun formatModel(details: ModelRuntimeDetails): String {
        val onnxVersionText = if (details.onnxIrVersion != null || details.opsetVersion != null) {
            "IR ${details.onnxIrVersion ?: "unknown"} / opset ${details.opsetVersion ?: "unknown"}"
        } else {
            "not provided"
        }
        return buildString {
            appendLine("Model: ${details.modelFileName}")
            appendLine("Size: ${details.modelBytes} bytes")
            appendLine("SHA-256: ${details.modelSha256.take(8)}")
            appendLine("ORT: ${details.ortVersion}")
            appendLine("Backend: ${details.backend}")
            appendLine("Inference input: ${details.inferenceInputSize}")
            appendLine("Classes: ${details.classCount}")
            appendLine("Class source: ${details.classSource}")
            appendLine("ONNX IR/opset: $onnxVersionText")
            appendLine("Inputs:")
            details.inputDescriptions.forEach { appendLine("  $it") }
            appendLine("Outputs:")
            details.outputDescriptions.forEach { appendLine("  $it") }
        }.trimEnd()
    }

    fun formatCamera(details: CameraRuntimeDetails): String {
        return buildString {
            appendLine("Permission: ${if (details.permissionGranted) "granted" else "denied"}")
            appendLine("Camera: ${details.cameraId} ${details.facing}")
            appendLine("Preview: ${details.previewSize}")
            appendLine("Inference: ${details.inferenceSize}")
            appendLine("Sensor orientation: ${details.sensorOrientation}")
            appendLine("Session: ${if (details.sessionActive) "active" else "inactive"}")
            appendLine("Last frame age: ${details.lastFrameAgeMs?.toString() ?: "none"} ms")
            appendLine("Dropped frames: ${details.droppedFrames}")
        }.trimEnd()
    }

    fun formatClasses(classes: List<String>): String {
        return buildString {
            appendLine("Classes: ${classes.size}")
            classes.forEachIndexed { index, name ->
                appendLine("$index $name")
            }
        }.trimEnd()
    }
}
