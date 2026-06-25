package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.YuvImage
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity(), TextureView.SurfaceTextureListener {
    private val ortEnv: OrtEnvironment = OrtEnvironment.getEnvironment()
    private lateinit var ortSession: OrtSession
    private lateinit var previewTextureView: TextureView
    private lateinit var detectionOverlayView: DetectionOverlayView
    private lateinit var hudTextView: TextView
    private lateinit var settingsButton: Button
    private lateinit var orientationButton: Button
    private lateinit var cameraButton: Button
    private lateinit var classes: List<String>
    private lateinit var objectDetector: ObjectDetector
    private lateinit var modelBytes: ByteArray
    private lateinit var modelFileName: String
    private lateinit var classSource: String
    private lateinit var yoloConfig: YoloPostProcessor.Config
    private lateinit var sessionMetadata: OrtSessionFactory.Metadata
    private var ncnnObjectDetector: NcnnObjectDetector? = null
    private var activeDetectorBackend: String = ""

    private val inferenceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val isProcessingFrame = AtomicBoolean(false)
    private val droppedFrames = AtomicInteger(0)
    private val frameCounter = AtomicInteger(0)
    private val overlayUpdates = AtomicInteger(0)
    private val logBuffer = AppLogBuffer(MAX_LOG_LINES)
    private val logTimestampFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var sensorOrientation = 0
    private var lensFacing = CameraCharacteristics.LENS_FACING_BACK
    private var currentCameraId = "none"
    private var previewSize: Size? = null
    private var inferenceSize: Size? = null
    private var lastCameraFrameSize: Size? = null
    private var previewOrientationMode = PreviewOrientationMode.ORIGINAL
    private lateinit var cameraStartupPolicy: CameraStartupPolicy
    private var cameraEnabled = true
    private var sessionActive = false
    private var lastFrameMs: Long? = null

    private var previewWindowStartMs = 0L
    private var previewFramesInWindow = 0
    private var currentPreviewFps = 0.0
    private var inferenceWindowStartMs = 0L
    private var inferenceFramesInWindow = 0
    private var currentInferenceFps = 0.0
    private var lastFrameLogMs = 0L
    private var lastAcceptedFrameMs = 0L
    private var lastInferenceMs = 0.0
    private var lastObjectCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        enterImmersiveMode()

        previewTextureView = findViewById(R.id.preview_texture_view)
        detectionOverlayView = findViewById(R.id.detection_overlay_view)
        hudTextView = findViewById(R.id.hud_text_view)
        settingsButton = findViewById(R.id.settings_button)
        orientationButton = findViewById(R.id.orientation_button)
        cameraButton = findViewById(R.id.camera_button)
        cameraStartupPolicy = CameraStartupPolicy.fromCurrentDevice()
        cameraEnabled = cameraStartupPolicy.autoStartCamera

        objectDetector = ObjectDetector()
        val loadedModel = readModel()
        modelBytes = loadedModel.bytes
        modelFileName = loadedModel.name

        initializeDetectorRuntime()
        yoloConfig = YoloPostProcessor.Config(
            inputWidth = MODEL_INPUT_SIZE,
            inputHeight = MODEL_INPUT_SIZE,
            classCount = classes.size,
            confidenceThreshold = CONFIDENCE_THRESHOLD,
            iouThreshold = NMS_IOU_THRESHOLD
        )

        previewTextureView.surfaceTextureListener = this
        settingsButton.setOnClickListener { showDetailsDialog() }
        orientationButton.setOnClickListener { togglePreviewOrientation() }
        cameraButton.setOnClickListener { toggleCamera() }
        updateOrientationButton()
        updateCameraButton()

        previewWindowStartMs = SystemClock.elapsedRealtime()
        inferenceWindowStartMs = previewWindowStartMs
        appendLog("Detector backend: $activeDetectorBackend")
        appendLog("Camera startup: ${cameraStartupPolicy.reason}")
        updateHud()

        if (cameraEnabled) {
            ensureCameraPermissionOrStart()
        } else {
            appendLog("Camera is paused; tap Cam to start")
        }
    }

    override fun onResume() {
        super.onResume()
        enterImmersiveMode()
        if (cameraEnabled && isDetectorReady() && hasCameraPermission() && previewTextureView.isAvailable && cameraDevice == null) {
            startCamera()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enterImmersiveMode()
        }
    }

    override fun onPause() {
        stopCamera()
        stopCameraThread()
        super.onPause()
    }

    override fun onDestroy() {
        inferenceScope.cancel()
        ncnnObjectDetector?.close()
        ncnnObjectDetector = null
        if (::ortSession.isInitialized) {
            ortSession.close()
        }
        ortEnv.close()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CAMERA_PERMISSION) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                appendLog("Camera permission granted")
                if (cameraEnabled && previewTextureView.isAvailable) {
                    startCamera()
                }
            } else {
                appendLog("Camera permission denied")
                Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (cameraEnabled && hasCameraPermission() && isDetectorReady()) {
            startCamera()
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        previewSize?.let { configurePreviewTransform(it) }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopCamera()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        previewFramesInWindow += 1
        val nowMs = SystemClock.elapsedRealtime()
        val windowMs = nowMs - previewWindowStartMs
        if (windowMs >= FPS_WINDOW_MS) {
            currentPreviewFps = previewFramesInWindow * 1000.0 / windowMs
            previewFramesInWindow = 0
            previewWindowStartMs = nowMs
            updateHud()
        }
    }

    private fun readModel(): LoadedModel {
        return try {
            assets.open(MODEL_ASSET_FILE_NAME).use {
                LoadedModel(MODEL_ASSET_FILE_NAME, it.readBytes())
            }
        } catch (e: Exception) {
            appendLog("assets/$MODEL_ASSET_FILE_NAME not found; bundled demo model is not compatible with tensor YOLO mode")
            LoadedModel(
                LEGACY_MODEL_FILE_NAME,
                resources.openRawResource(R.raw.yolov8n_with_pre_post_processing).readBytes()
            )
        }
    }

    private fun readClasses(): List<String> {
        return resources.openRawResource(R.raw.classes)
            .bufferedReader()
            .readLines()
            .filter { it.isNotBlank() }
    }

    private fun readModelClasses(session: OrtSession): List<String> {
        return try {
            ModelClassMetadataParser.fromMetadata(session.metadata.customMetadata)
        } catch (e: Exception) {
            appendLog("Failed to read ONNX class metadata: ${e.message}")
            emptyList()
        }
    }

    private fun initializeDetectorRuntime() {
        val ncnnSetup = NcnnObjectDetector.create(this)
        val ncnnDetector = ncnnSetup.detector
        if (ncnnDetector != null) {
            ncnnObjectDetector = ncnnDetector
            activeDetectorBackend = NcnnModelAssets.DISPLAY_NAME
            appendLog("NCNN backend initialized from ${NcnnModelAssets.PARAM_ASSET_PATH}")
            appendLog("Using bundled classes.txt for NCNN runtime")
            classSource = "classes.txt fallback"
            classes = readClasses()
            return
        }

        appendLog("NCNN backend unavailable: ${ncnnSetup.errorMessage ?: "unknown"}")
        val sessionSetup = OrtSessionFactory.createFastSession(ortEnv, modelBytes)
        ortSession = sessionSetup.session
        sessionMetadata = sessionSetup.metadata
        val metadataClasses = readModelClasses(ortSession)
        classes = if (metadataClasses.isNotEmpty()) {
            appendLog("Loaded ${metadataClasses.size} classes from ONNX metadata")
            classSource = "ONNX metadata"
            metadataClasses
        } else {
            appendLog("ONNX metadata has no class names; using bundled classes.txt")
            classSource = "classes.txt fallback"
            readClasses()
        }
        activeDetectorBackend = sessionMetadata.displayText()
        appendLog("ONNX Runtime session initialized in tensor YOLO mode")
        appendLog("Falling back to ${sessionMetadata.displayText()}")
    }

    private fun isDetectorReady(): Boolean {
        return ncnnObjectDetector != null || ::ortSession.isInitialized
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureCameraPermissionOrStart() {
        if (!cameraEnabled) {
            return
        }
        if (!hasCameraPermission()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                REQUEST_CAMERA_PERMISSION
            )
        } else if (previewTextureView.isAvailable) {
            startCamera()
        }
    }

    private fun enterImmersiveMode() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    @SuppressLint("MissingPermission")
    private fun startCamera() {
        if (!cameraEnabled || cameraDevice != null || !previewTextureView.isAvailable || !hasCameraPermission()) {
            return
        }

        startCameraThread()

        val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        try {
            val cameraId = chooseCamera(manager)
            currentCameraId = cameraId
            val characteristics = manager.getCameraCharacteristics(cameraId)
            sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
            previewSize = choosePreviewSize(characteristics)
            val selectedPreviewSize = previewSize ?: Size(
                CameraStreamConfig.TARGET_PREVIEW_WIDTH,
                CameraStreamConfig.TARGET_PREVIEW_HEIGHT
            )
            inferenceSize = chooseInferenceSize(characteristics, selectedPreviewSize)
            val selectedInferenceSize = inferenceSize ?: Size(
                CameraStreamConfig.TARGET_INFERENCE_WIDTH,
                CameraStreamConfig.TARGET_INFERENCE_HEIGHT
            )

            previewTextureView.surfaceTexture?.setDefaultBufferSize(
                selectedPreviewSize.width,
                selectedPreviewSize.height
            )
            previewTextureView.post { configurePreviewTransform(selectedPreviewSize) }

            imageReader = ImageReader.newInstance(
                selectedInferenceSize.width,
                selectedInferenceSize.height,
                ImageFormat.YUV_420_888,
                IMAGE_READER_MAX_IMAGES
            ).apply {
                setOnImageAvailableListener({ reader -> onImageAvailable(reader) }, cameraHandler)
            }

            appendLog(
                "Opening camera $cameraId screen=${screenSizeText()} preview=${selectedPreviewSize.width}x${selectedPreviewSize.height} inference=${selectedInferenceSize.width}x${selectedInferenceSize.height} previewDisplay=${previewDisplaySizeText(selectedPreviewSize)} sensorRotation=${getFrameRotationDegrees()} previewRotation=${previewRotationDegrees()} orientation=${previewOrientationMode.logText}"
            )
            manager.openCamera(cameraId, cameraStateCallback, cameraHandler)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open camera", e)
            appendLog("Failed to open camera: ${e.message}")
        }
    }

    private fun stopCamera() {
        sessionActive = false
        try {
            captureSession?.stopRepeating()
        } catch (e: Exception) {
            Log.d(TAG, "Ignoring stopRepeating failure", e)
        }
        captureSession?.close()
        captureSession = null

        cameraDevice?.close()
        cameraDevice = null

        imageReader?.close()
        imageReader = null
        lastCameraFrameSize = null

        isProcessingFrame.set(false)
        detectionOverlayView.clearDetections()
        updateHud()
    }

    private fun startCameraThread() {
        if (cameraThread != null) {
            return
        }
        cameraThread = HandlerThread("ORTCameraThread").also { thread ->
            thread.start()
            cameraHandler = Handler(thread.looper)
        }
    }

    private fun stopCameraThread() {
        cameraThread?.quitSafely()
        try {
            cameraThread?.join()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        cameraThread = null
        cameraHandler = null
    }

    private fun chooseCamera(manager: CameraManager): String {
        for (cameraId in manager.cameraIdList) {
            val characteristics = manager.getCameraCharacteristics(cameraId)
            val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
            if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                lensFacing = facing
                return cameraId
            }
        }

        val fallbackCameraId = manager.cameraIdList.first()
        lensFacing = manager.getCameraCharacteristics(fallbackCameraId)
            .get(CameraCharacteristics.LENS_FACING)
            ?: CameraCharacteristics.LENS_FACING_BACK
        return fallbackCameraId
    }

    private fun choosePreviewSize(characteristics: CameraCharacteristics): Size {
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        return chooseSize(
            sizes,
            CameraStreamConfig.TARGET_PREVIEW_WIDTH,
            CameraStreamConfig.TARGET_PREVIEW_HEIGHT,
            CameraStreamConfig.MAX_PREVIEW_WIDTH,
            CameraStreamConfig.MAX_PREVIEW_HEIGHT
        )
    }

    private fun chooseInferenceSize(characteristics: CameraCharacteristics, previewSize: Size): Size {
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
        val availableSizes = sizes.map { PreviewViewport(it.width, it.height, 0, 0) }
        if (sizes.isNotEmpty()) {
            appendLog(
                "Supported inference YUV sizes: ${
                    CameraStreamConfig.formatSupportedInferenceSizes(
                        availableSizes
                    )
                }"
            )
        }
        val selected = CameraStreamConfig.chooseInferenceSize(
            availableSizes = availableSizes,
            previewWidth = previewSize.width,
            previewHeight = previewSize.height
        )
        return Size(selected.width, selected.height)
    }

    private fun chooseSize(
        sizes: Array<out Size>,
        targetWidth: Int,
        targetHeight: Int,
        maxWidth: Int,
        maxHeight: Int
    ): Size {
        if (sizes.isEmpty()) {
            return Size(targetWidth, targetHeight)
        }
        val targetAspect = targetWidth.toFloat() / targetHeight.toFloat()
        val candidates = sizes.filter { it.width <= maxWidth && it.height <= maxHeight }.ifEmpty { sizes.toList() }
        return candidates.minWithOrNull(
            compareBy<Size> { abs(it.width.toFloat() / it.height.toFloat() - targetAspect) }
                .thenBy { abs(it.width - targetWidth) + abs(it.height - targetHeight) }
        ) ?: sizes.first()
    }

    private fun configurePreviewTransform(size: Size) {
        val viewWidth = previewTextureView.width.toFloat()
        val viewHeight = previewTextureView.height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) {
            return
        }

        val frameRotationDegrees = getFrameRotationDegrees()
        val displaySize = CameraStreamConfig.previewDisplaySizeForTransform(
            previewWidth = size.width,
            previewHeight = size.height,
            sensorToDisplayRotation = frameRotationDegrees
        )
        val rotationDegrees = CameraStreamConfig.previewRotationDegrees(
            sensorToDisplayRotation = frameRotationDegrees,
            orientationMode = previewOrientationMode
        )
        val viewRect = RectF(0f, 0f, viewWidth, viewHeight)
        val bufferRect = RectF(0f, 0f, displaySize.width.toFloat(), displaySize.height.toFloat())
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()
        bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())

        val matrix = Matrix()
        matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
        val scale = max(
            viewWidth / displaySize.width.coerceAtLeast(1).toFloat(),
            viewHeight / displaySize.height.coerceAtLeast(1).toFloat()
        )
        matrix.postScale(scale, scale, centerX, centerY)
        if (rotationDegrees == 90 || rotationDegrees == 270) {
            matrix.postRotate(rotationDegrees.toFloat(), centerX, centerY)
        }
        previewTextureView.setTransform(matrix)
    }

    private fun rotatedSize(size: Size, rotationDegrees: Int): Size {
        return if (rotationDegrees % 180 == 0) {
            size
        } else {
            Size(size.height, size.width)
        }
    }

    private val cameraStateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            cameraDevice = camera
            createCaptureSession(camera)
        }

        override fun onDisconnected(camera: CameraDevice) {
            appendLog("Camera disconnected")
            camera.close()
            cameraDevice = null
            sessionActive = false
            updateHud()
        }

        override fun onError(camera: CameraDevice, error: Int) {
            appendLog("Camera error: $error")
            camera.close()
            cameraDevice = null
            sessionActive = false
            updateHud()
        }
    }

    private fun createCaptureSession(camera: CameraDevice) {
        val texture = previewTextureView.surfaceTexture ?: return
        val previewSurface = Surface(texture)
        val readerSurface = imageReader?.surface ?: return
        try {
            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                addTarget(readerSurface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }

            camera.createCaptureSession(
                listOf(previewSurface, readerSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice != camera || imageReader == null || !previewTextureView.isAvailable) {
                            session.close()
                            appendLog("Ignoring stale camera session")
                            return
                        }
                        captureSession = session
                        try {
                            session.setRepeatingRequest(
                                requestBuilder.build(),
                                null,
                                cameraHandler
                            )
                            sessionActive = true
                            appendLog("Camera preview and inference streams started")
                            updateHud()
                        } catch (e: CameraAccessException) {
                            Log.e(TAG, "Failed to start camera preview", e)
                            appendLog("Failed to start camera stream: ${e.message}")
                        } catch (e: IllegalStateException) {
                            Log.e(TAG, "Camera closed before repeating request", e)
                            appendLog("Camera closed before stream start: ${e.message}")
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        sessionActive = false
                        appendLog("Camera configuration failed")
                        updateHud()
                    }
                },
                cameraHandler
            )
        } catch (e: CameraAccessException) {
            Log.e(TAG, "Failed to create camera session", e)
            appendLog("Failed to create camera session: ${e.message}")
        }
    }

    private fun onImageAvailable(reader: ImageReader) {
        val image = reader.acquireLatestImage() ?: return
        val nowMs = SystemClock.elapsedRealtime()
        lastFrameMs = nowMs
        lastCameraFrameSize = Size(image.width, image.height)
        if (nowMs - lastAcceptedFrameMs < RealtimePerformanceConfig.MIN_INFERENCE_INTERVAL_MS) {
            droppedFrames.incrementAndGet()
            image.close()
            return
        }

        if (!isProcessingFrame.compareAndSet(false, true)) {
            droppedFrames.incrementAndGet()
            image.close()
            return
        }

        lastAcceptedFrameMs = nowMs
        val rotationDegrees = getFrameRotationDegrees()
        val frameId = frameCounter.incrementAndGet()
        inferenceScope.launch {
            val preparedFrame = try {
                val preprocessStartedNs = SystemClock.elapsedRealtimeNanos()
                image.toPreparedFrame(rotationDegrees).withTiming(
                    FrameTiming(
                        preprocessMs = (SystemClock.elapsedRealtimeNanos() - preprocessStartedNs) / 1_000_000.0
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to convert camera frame", e)
                withContext(Dispatchers.Main) {
                    appendLog("Frame conversion failed: ${e.message}")
                }
                isProcessingFrame.set(false)
                return@launch
            } finally {
                image.close()
            }

            try {
                runObjectDetection(frameId, preparedFrame)
            } catch (e: Exception) {
                isProcessingFrame.set(false)
                throw e
            }
        }
    }

    private suspend fun runObjectDetection(frameId: Int, frame: PreparedFrame) {
        try {
            val result = ncnnObjectDetector?.detect(frame.tensor, yoloConfig)
                ?: objectDetector.detect(frame.tensor, ortEnv, ortSession, yoloConfig)
            val mappingStartedNs = SystemClock.elapsedRealtimeNanos()
            val detections = result.detections.map { CoordinateMapper.map(it, frame.transform) }
            val mappingMs = (SystemClock.elapsedRealtimeNanos() - mappingStartedNs) / 1_000_000.0
            val timing = frame.timing
                .withInference(result.inferenceMs)
                .withPostprocess(result.postprocessMs + mappingMs)
            withContext(Dispatchers.Main) {
                detectionOverlayView.setDetections(detections, classes)
                overlayUpdates.incrementAndGet()
                updateInferenceMetrics(frameId, detections.size, timing)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception caught when performing object detection", e)
            withContext(Dispatchers.Main) {
                appendLog("Detection failed: ${e.message}")
            }
        } finally {
            isProcessingFrame.set(false)
        }
    }

    private fun updateInferenceMetrics(frameId: Int, objectCount: Int, timing: FrameTiming) {
        inferenceFramesInWindow += 1
        val nowMs = SystemClock.elapsedRealtime()
        val windowMs = nowMs - inferenceWindowStartMs
        if (windowMs >= FPS_WINDOW_MS) {
            currentInferenceFps = inferenceFramesInWindow * 1000.0 / windowMs
            inferenceFramesInWindow = 0
            inferenceWindowStartMs = nowMs
        }

        lastInferenceMs = timing.inferenceMs
        lastObjectCount = objectCount
        updateHud()

        if (nowMs - lastFrameLogMs >= FRAME_LOG_INTERVAL_MS) {
            lastFrameLogMs = nowMs
            appendLog(
                String.format(
                    Locale.US,
                    "frame=%d objects=%d preprocess=%.0fms inference=%.0fms postprocess=%.0fms total=%.0fms previewFps=%.1f inferenceFps=%.1f dropped=%d overlays=%d screen=%s cameraFrame=%s previewDisplay=%s previewRotation=%d orientation=%s",
                    frameId,
                    objectCount,
                    timing.preprocessMs,
                    timing.inferenceMs,
                    timing.postprocessMs,
                    timing.totalMs,
                    currentPreviewFps,
                    currentInferenceFps,
                    droppedFrames.getAndSet(0),
                    overlayUpdates.get(),
                    screenSizeText(),
                    cameraFrameSizeText(),
                    previewDisplaySizeText(previewSize),
                    previewRotationDegrees(),
                    previewOrientationMode.logText
                )
            )
        }
    }

    private fun togglePreviewOrientation() {
        previewOrientationMode = previewOrientationMode.next()
        updateOrientationButton()
        previewSize?.let { configurePreviewTransform(it) }
        appendLog(
            "Preview orientation changed to ${previewOrientationMode.logText} screen=${screenSizeText()} preview=${previewSizeText()} inference=${inferenceSizeText()} cameraFrame=${cameraFrameSizeText()} previewDisplay=${previewDisplaySizeText(previewSize)} previewRotation=${previewRotationDegrees()}"
        )
    }

    private fun toggleCamera() {
        cameraEnabled = !cameraEnabled
        updateCameraButton()
        if (cameraEnabled) {
            appendLog("Camera start requested by user")
            ensureCameraPermissionOrStart()
        } else {
            appendLog("Camera stopped by user")
            stopCamera()
            stopCameraThread()
        }
    }

    private fun updateOrientationButton() {
        if (::orientationButton.isInitialized) {
            orientationButton.text = previewOrientationMode.buttonText
        }
    }

    private fun updateCameraButton() {
        if (::cameraButton.isInitialized) {
            cameraButton.text = if (cameraEnabled) {
                getString(R.string.camera_stop)
            } else {
                getString(R.string.camera_start)
            }
        }
    }

    private fun screenSizeText(): String {
        return "${previewTextureView.width.coerceAtLeast(0)}x${previewTextureView.height.coerceAtLeast(0)}"
    }

    private fun previewSizeText(): String {
        return previewSize?.let { "${it.width}x${it.height}" } ?: "none"
    }

    private fun inferenceSizeText(): String {
        return inferenceSize?.let { "${it.width}x${it.height}" } ?: "none"
    }

    private fun previewDisplaySizeText(size: Size?): String {
        val displaySize = size?.let {
            CameraStreamConfig.previewDisplaySizeForTransform(
                previewWidth = it.width,
                previewHeight = it.height,
                sensorToDisplayRotation = getFrameRotationDegrees()
            )
        } ?: return "none"
        return "${displaySize.width}x${displaySize.height}"
    }

    private fun previewRotationDegrees(): Int {
        return CameraStreamConfig.previewRotationDegrees(
            sensorToDisplayRotation = getFrameRotationDegrees(),
            orientationMode = previewOrientationMode
        )
    }

    private fun cameraFrameSizeText(): String {
        return lastCameraFrameSize?.let { "${it.width}x${it.height}" } ?: "none"
    }

    private fun updateHud() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { updateHud() }
            return
        }
        hudTextView.text = String.format(
            Locale.US,
            "Preview %.1f FPS\nInfer %.1f FPS  %.0f ms\nObjects %d  Dropped %d",
            currentPreviewFps,
            currentInferenceFps,
            lastInferenceMs,
            lastObjectCount,
            droppedFrames.get()
        )
    }

    private fun getFrameRotationDegrees(): Int {
        val displayRotation = when (windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }

        return if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT) {
            (sensorOrientation + displayRotation) % 360
        } else {
            (sensorOrientation - displayRotation + 360) % 360
        }
    }

    private fun Image.toPreparedFrame(rotationDegrees: Int): PreparedFrame {
        val sourceBitmap = toUprightBitmap(rotationDegrees)
        try {
            return sourceBitmap.toLetterboxedFrame()
        } finally {
            sourceBitmap.recycle()
        }
    }

    private fun Image.toUprightBitmap(rotationDegrees: Int): Bitmap {
        val nv21 = yuv420888ToNv21(this)
        val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
        val jpegStream = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, width, height), JPEG_QUALITY, jpegStream)
        val jpegBytes = jpegStream.toByteArray()
        val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        if (rotationDegrees == 0) {
            return bitmap
        }

        val matrix = Matrix().apply {
            postRotate(rotationDegrees.toFloat())
        }
        val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotatedBitmap != bitmap) {
            bitmap.recycle()
        }
        return rotatedBitmap
    }

    private fun Bitmap.toLetterboxedFrame(): PreparedFrame {
        val inputSize = MODEL_INPUT_SIZE
        val scale = min(inputSize / width.toFloat(), inputSize / height.toFloat())
        val scaledWidth = (width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (height * scale).toInt().coerceAtLeast(1)
        val padX = (inputSize - scaledWidth) / 2f
        val padY = (inputSize - scaledHeight) / 2f

        val letterboxed = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(letterboxed)
        canvas.drawColor(Color.BLACK)
        val scaledBitmap = Bitmap.createScaledBitmap(this, scaledWidth, scaledHeight, true)
        canvas.drawBitmap(scaledBitmap, padX, padY, Paint(Paint.FILTER_BITMAP_FLAG))
        if (scaledBitmap != this) {
            scaledBitmap.recycle()
        }

        val pixels = IntArray(inputSize * inputSize)
        letterboxed.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        val tensor = ImageTensorConverter.argbToNchwFloat(pixels, inputSize, inputSize)
        letterboxed.recycle()

        val previewMapping = calculatePreviewMapping(width, height)
        return PreparedFrame(
            tensor = tensor,
            transform = FrameTransform(
                modelInputWidth = inputSize,
                modelInputHeight = inputSize,
                sourceWidth = width,
                sourceHeight = height,
                previewWidth = previewTextureView.width.coerceAtLeast(1),
                previewHeight = previewTextureView.height.coerceAtLeast(1),
                letterboxScale = scale,
                letterboxPadX = padX,
                letterboxPadY = padY,
                previewScale = previewMapping.scale,
                previewScaleY = previewMapping.scaleY,
                previewOffsetX = previewMapping.offsetX,
                previewOffsetY = previewMapping.offsetY
            )
        )
    }

    private fun calculatePreviewMapping(sourceWidth: Int, sourceHeight: Int): PreviewMapping {
        return CameraStreamConfig.previewMappingForOverlay(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            overlayWidth = detectionOverlayView.width.coerceAtLeast(1),
            overlayHeight = detectionOverlayView.height.coerceAtLeast(1)
        )
    }

    private fun yuv420888ToNv21(image: Image): ByteArray {
        val ySize = image.width * image.height
        val uvSize = ySize / 4
        val nv21 = ByteArray(ySize + uvSize * 2)

        copyPlane(image.planes[0], image.width, image.height, nv21, 0, 1)
        copyPlane(image.planes[2], image.width / 2, image.height / 2, nv21, ySize, 2)
        copyPlane(image.planes[1], image.width / 2, image.height / 2, nv21, ySize + 1, 2)

        return nv21
    }

    private fun copyPlane(
        plane: Image.Plane,
        width: Int,
        height: Int,
        output: ByteArray,
        outputOffset: Int,
        outputPixelStride: Int
    ) {
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val rowData = ByteArray(rowStride)
        var outputPosition = outputOffset

        buffer.rewind()
        for (row in 0 until height) {
            val bytesPerRow = if (pixelStride == 1 && outputPixelStride == 1) {
                width
            } else {
                (width - 1) * pixelStride + 1
            }

            if (pixelStride == 1 && outputPixelStride == 1) {
                buffer.get(output, outputPosition, bytesPerRow)
                outputPosition += bytesPerRow
            } else {
                buffer.get(rowData, 0, bytesPerRow)
                for (column in 0 until width) {
                    output[outputPosition] = rowData[column * pixelStride]
                    outputPosition += outputPixelStride
                }
            }

            if (row < height - 1) {
                buffer.position(buffer.position() + rowStride - bytesPerRow)
            }
        }
    }

    private fun appendLog(message: String) {
        Log.d(TAG, message)
        val timestamp = logTimestampFormat.format(Date())
        logBuffer.add("$timestamp  $message")
    }

    private fun showDetailsDialog() {
        val detailsView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val detailsText = TextView(this).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 12f
            text = buildDetailsText()
            setTextIsSelectable(true)
        }
        val scrollView = ScrollView(this).apply {
            addView(detailsText)
        }
        detailsView.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val copyLogsButton = Button(this).apply {
            text = getString(R.string.copy_logs)
            setOnClickListener {
                copyToClipboard("logs", logBuffer.copyText())
                Toast.makeText(this@MainActivity, "Logs copied", Toast.LENGTH_SHORT).show()
            }
        }
        val copyClassesButton = Button(this).apply {
            text = getString(R.string.copy_classes)
            setOnClickListener {
                copyToClipboard("classes", ModelDetails.formatClasses(classes))
                Toast.makeText(this@MainActivity, "Classes copied", Toast.LENGTH_SHORT).show()
            }
        }
        val clearLogsButton = Button(this).apply {
            text = getString(R.string.clear_logs)
            setOnClickListener {
                logBuffer.clear()
                detailsText.text = buildDetailsText()
                Toast.makeText(this@MainActivity, "Logs cleared", Toast.LENGTH_SHORT).show()
            }
        }
        buttonRow.addView(copyLogsButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttonRow.addView(copyClassesButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttonRow.addView(clearLogsButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        detailsView.addView(buttonRow)

        AlertDialog.Builder(this)
            .setTitle(R.string.details_title)
            .setView(detailsView)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun buildDetailsText(): String {
        val modelText = ModelDetails.formatModel(
            ModelRuntimeDetails(
                modelFileName = modelFileName,
                modelBytes = modelBytes.size.toLong(),
                modelSha256 = sha256(modelBytes),
                ortVersion = if (::ortSession.isInitialized) ortEnv.version else "not used",
                backend = activeDetectorBackend.ifBlank { sessionMetadata.displayText() },
                inputDescriptions = inputDescriptions(),
                outputDescriptions = outputDescriptions(),
                inferenceInputSize = "${MODEL_INPUT_SIZE}x$MODEL_INPUT_SIZE",
                classCount = classes.size,
                classSource = classSource,
                onnxIrVersion = null,
                opsetVersion = null
            )
        )
        val nowMs = SystemClock.elapsedRealtime()
        val cameraText = ModelDetails.formatCamera(
            CameraRuntimeDetails(
                permissionGranted = hasCameraPermission(),
                cameraId = currentCameraId,
                facing = if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT) "front" else "back",
                previewSize = previewSize?.let { "${it.width}x${it.height}" } ?: "none",
                inferenceSize = "${MODEL_INPUT_SIZE}x$MODEL_INPUT_SIZE",
                sensorOrientation = sensorOrientation,
                sessionActive = sessionActive,
                lastFrameAgeMs = lastFrameMs?.let { nowMs - it },
                droppedFrames = droppedFrames.get()
            )
        )
        return buildString {
            appendLine("== Model ==")
            appendLine(modelText)
            appendLine("Mode: Tensor YOLO + app-side NMS")
            appendLine("Confidence threshold: $CONFIDENCE_THRESHOLD")
            appendLine("NMS IoU threshold: $NMS_IOU_THRESHOLD")
            appendLine("Camera enabled: $cameraEnabled")
            appendLine("Camera startup: ${cameraStartupPolicy.reason}")
            appendLine("Preview orientation: ${previewOrientationMode.logText}")
            appendLine("Screen: ${screenSizeText()}")
            appendLine("Preview display: ${previewDisplaySizeText(previewSize)}")
            appendLine("Preview rotation: ${previewRotationDegrees()}")
            appendLine("Camera frame: ${cameraFrameSizeText()}")
            appendLine()
            appendLine("== Camera ==")
            appendLine(cameraText)
            appendLine()
            appendLine("== Classes ==")
            appendLine(ModelDetails.formatClasses(classes))
            appendLine()
            appendLine("== Logs ==")
            append(logBuffer.copyText())
        }
    }

    private fun inputDescriptions(): List<String> {
        if (::ortSession.isInitialized) {
            return ortSession.inputInfo.map { "${it.key} ${it.value.info}" }
        }
        return listOf("${NcnnModelAssets.INPUT_NAME} FLOAT [1, 3, ${NcnnModelAssets.INPUT_SIZE}, ${NcnnModelAssets.INPUT_SIZE}]")
    }

    private fun outputDescriptions(): List<String> {
        if (::ortSession.isInitialized) {
            return ortSession.outputInfo.map { "${it.key} ${it.value.info}" }
        }
        return listOf("${NcnnModelAssets.OUTPUT_NAME} FLOAT [1, ${classes.size + 4}, ${NcnnModelAssets.CANDIDATE_COUNT}]")
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }

    private data class PreparedFrame(
        val tensor: FloatArray,
        val transform: FrameTransform,
        val timing: FrameTiming = FrameTiming(preprocessMs = 0.0)
    ) {
        fun withTiming(timing: FrameTiming): PreparedFrame {
            return copy(timing = timing)
        }
    }

    private data class LoadedModel(
        val name: String,
        val bytes: ByteArray
    )

    companion object {
        private const val REQUEST_CAMERA_PERMISSION = 10
        private const val MODEL_INPUT_SIZE = 640
        private const val IMAGE_READER_MAX_IMAGES = 2
        private const val JPEG_QUALITY = 75
        private const val MAX_LOG_LINES = 200
        private const val FPS_WINDOW_MS = 1000L
        private const val FRAME_LOG_INTERVAL_MS = 900L
        private const val CONFIDENCE_THRESHOLD = 0.25f
        private const val NMS_IOU_THRESHOLD = 0.45f
        private const val MODEL_ASSET_FILE_NAME = "yolov8n.onnx"
        private const val LEGACY_MODEL_FILE_NAME = "yolov8n_with_pre_post_processing.onnx"
        private const val TAG = "ORTObjectDetection"
    }
}
