package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDetailsTest {
    @Test
    fun formats_model_and_camera_details_with_required_fields() {
        val modelText = ModelDetails.formatModel(
            ModelRuntimeDetails(
                modelFileName = "yolov8n_with_pre_post_processing.onnx",
                modelBytes = 1234L,
                modelSha256 = "abcdef123456",
                ortVersion = "1.18.0",
                backend = "ONNX XNNPACK",
                inputDescriptions = listOf("image UINT8 [bytes]"),
                outputDescriptions = listOf("image_out UINT8 [bytes]", "scaled_box_out_next FLOAT [N,6]"),
                inferenceInputSize = "640x640",
                classCount = 80,
                classSource = "ONNX metadata",
                onnxIrVersion = null,
                opsetVersion = null
            )
        )
        val cameraText = ModelDetails.formatCamera(
            CameraRuntimeDetails(
                permissionGranted = true,
                cameraId = "0",
                facing = "back",
                previewSize = "1920x1080",
                inferenceSize = "640x640",
                sensorOrientation = 90,
                sessionActive = true,
                lastFrameAgeMs = 42L,
                droppedFrames = 7
            )
        )

        assertTrue(modelText.contains("Model: yolov8n_with_pre_post_processing.onnx"))
        assertTrue(modelText.contains("Size: 1234 bytes"))
        assertTrue(modelText.contains("SHA-256: abcdef12"))
        assertTrue(modelText.contains("ORT: 1.18.0"))
        assertTrue(modelText.contains("Backend: ONNX XNNPACK"))
        assertTrue(modelText.contains("Inference input: 640x640"))
        assertTrue(modelText.contains("Classes: 80"))
        assertTrue(modelText.contains("Class source: ONNX metadata"))
        assertTrue(modelText.contains("ONNX IR/opset: not provided"))
        assertTrue(cameraText.contains("Permission: granted"))
        assertTrue(cameraText.contains("Camera: 0 back"))
        assertTrue(cameraText.contains("Preview: 1920x1080"))
        assertTrue(cameraText.contains("Inference: 640x640"))
        assertTrue(cameraText.contains("Dropped frames: 7"))
    }

    @Test
    fun formats_class_list_with_line_count() {
        val classText = ModelDetails.formatClasses(listOf("person", "bicycle", "car"))

        assertTrue(classText.contains("Classes: 3"))
        assertTrue(classText.contains("0 person"))
        assertTrue(classText.contains("1 bicycle"))
        assertTrue(classText.contains("2 car"))
    }
}
