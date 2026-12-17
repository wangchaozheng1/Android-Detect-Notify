package ai.onnxruntime.example.objectdetection

import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import kotlinx.coroutines.asExecutor
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

@androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
@Composable
internal fun CameraFeed(vm: DetectorViewModel, options: Options, modifier: Modifier) {
    val context = LocalContext.current
    val preferFront = options.front
    val service by MonitorService.active.collectAsState()
    val owner = service ?: LocalLifecycleOwner.current
    val rate = options.cameraRate
    val intent = remember(context) { android.content.Intent(context, MonitorService::class.java) }
    val stopped by MonitorService.stopped.collectAsState()
    LaunchedEffect(stopped) {
        if (stopped) {
            vm.stopBackground()
            MonitorService.stopped.value = false
        }
    }
    androidx.lifecycle.compose.LifecycleResumeEffect(options.background) {
        if (options.background && !MonitorService.stopped.value) {
            if (Notices.allowed(context, Notices.SERVICE)) {
                try { ContextCompat.startForegroundService(context, intent) }
                catch (e: RuntimeException) { vm.stopBackground(); vm.error(tr(R.string.ui_background_monitoring_failed_to_start), e) }
            } else vm.stopBackground()
        }
        onPauseOrDispose { }
    }
    DisposableEffect(options.background) {
        onDispose { if (options.background) context.stopService(intent) }
    }
    val view = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    AndroidView({ view }, modifier.onSizeChanged { size = it })
    if (size.width == 0 || size.height == 0) return
    DisposableEffect(view, owner, size, preferFront, rate, options.hd) {
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        val hd = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(ResolutionStrategy(if (options.eco && !options.hd) android.util.Size(640, 360) else android.util.Size(1920, 1080),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()
        var boundPreview: Preview? = null
        val analysis = ImageAnalysis.Builder()
            .apply { if (options.hd || options.eco) setResolutionSelector(hd) }
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        var provider: ProcessCameraProvider? = null
        val disposed = java.util.concurrent.atomic.AtomicBoolean()
        var count = 0
        var since = System.nanoTime()
        val listener = PreviewView.OnFrameUpdateListener {
            count++
            val now = System.nanoTime()
            if (now - since >= 1_000_000_000L) {
                vm.previewRate(count * 1e9 / (now - since))
                since = now
                count = 0
            }
        }
        view.setFrameUpdateListener(main, listener)
        future.addListener({
            if (!disposed.get()) try {
                val cameras = future.get()
                provider = cameras
                val front = if (preferFront) cameras.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    else !cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val ranges = selector.filter(cameras.availableCameraInfos).first().supportedFrameRateRanges
                val requested = android.util.Range(rate, rate)
                val target = if (options.eco) ranges.filter { it.lower == it.upper && it.upper in 5..30 }
                    .minByOrNull { kotlin.math.abs(it.upper-rate) } ?: requested else requested
                val builder = Preview.Builder().setTargetFrameRate(target)
                if (options.hd || options.eco) builder.setResolutionSelector(hd)
                if (options.eco && target in ranges) {
                    androidx.camera.camera2.interop.Camera2Interop.Extender(builder)
                        .setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, target)
                }
                val preview = builder.build()
                boundPreview = preview
                preview.setSurfaceProvider(view.surfaceProvider)
                vm.log("Camera FPS request $rate · selected $target")
                analysis.setAnalyzer(kotlinx.coroutines.Dispatchers.Default.asExecutor()) { image ->
                    if (disposed.get()) image.close() else vm.analyze(image, size.width, size.height, front)
                }
                val group = UseCaseGroup.Builder().setViewPort(requireNotNull(view.viewPort))
                    .addUseCase(preview).addUseCase(analysis).build()
                val camera = cameras.bindToLifecycle(owner, selector, group)
                vm.log("FPS ranges ${camera.cameraInfo.supportedFrameRateRanges}")
                vm.log("Camera ${camera.cameraInfo.lensFacing} · Preview ${preview.resolutionInfo?.resolution} · Analysis ${analysis.resolutionInfo?.resolution}")
            } catch (e: Exception) {
                vm.error(tr(R.string.ui_camera_failed_to_start), e)
            }
        }, main)
        onDispose {
            disposed.set(true)
            analysis.clearAnalyzer()
            boundPreview?.let { provider?.unbind(it, analysis) }
            vm.stopPreview()
        }
    }
}
