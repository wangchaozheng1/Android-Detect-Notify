package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.*
import android.app.Application
import android.graphics.*
import androidx.camera.core.ImageProxy
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

internal val presets = linkedMapOf("swift.onnx" to "极速 128×256", "lite.onnx" to "轻量 96×192", "hd640.onnx" to "高清加速 640×640 · FP16", "yolov8n.onnx" to "精细 640×640 · FP32")

internal val specialties = catalog.associateBy { it.bundled }
internal fun isBundled(file: String) = file in presets || file in specialties

internal class Engine(val session: OrtSession, val width: Int, val height: Int,
    val labels: List<String>, val details: String) : AutoCloseable {
    // Pin only the known fixed-shape bundled HD output. ORT leaves pinned tensor ownership to us.
    var gpu: GpuRunner? = null
        private set
    private var pinned: OnnxTensor? = null
    var output: java.nio.FloatBuffer? = null
        private set
    fun pinHd(env: OrtEnvironment, dims: LongArray) {
        val count = dims.fold(1L) { n, v -> n*v }
        require(count in 1..5_000_000L)
        val values = ByteBuffer.allocateDirect(count.toInt() * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        pinned = OnnxTensor.createTensor(env, values, dims)
        output = values
    }
    fun run(input: OnnxTensor): OrtSession.Result {
        val feeds = mapOf(session.inputNames.first() to input)
        val out = pinned ?: return session.run(feeds)
        return session.run(feeds, mapOf(session.outputNames.first() to out))
    }
    override fun close() {
        try { gpu?.close() } finally { try { pinned?.close() } finally { session.close() } }
    }

    companion object {
        fun load(app: Application, env: OrtEnvironment, o: Options): Engine {
            val asset = if (o.provider == "NNAPI") "nnapi640.onnx" else o.file
            val bytes = if (isBundled(o.file)) app.assets.open(asset).use { it.readBytes() }
                else File(app.filesDir, o.file).readBytes()
            val session = OrtSession.SessionOptions().use {
                it.setIntraOpNumThreads(if (o.provider == "XNNPACK") 1 else o.cpuThreads)
                when (o.provider) {
                    "NNAPI" -> {
                        require(android.os.Build.VERSION.SDK_INT >= 29) { tr(R.string.ui_requires_android_10_or_newer) }
                        it.enableProfiling(File(app.cacheDir, "probe-" + System.nanoTime()).absolutePath)
                        it.setSessionLogLevel(OrtLoggingLevel.ORT_LOGGING_LEVEL_INFO)
                        it.addNnapi(java.util.EnumSet.of(ai.onnxruntime.providers.NNAPIFlags.USE_FP16,
                            ai.onnxruntime.providers.NNAPIFlags.CPU_DISABLED))
                    }
                    "XNNPACK" -> {
                        it.addConfigEntry("session.intra_op.allow_spinning", "0")
                        it.addXnnpack(mapOf("intra_op_num_threads" to o.cpuThreads.toString()))
                    }
                }
                it.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                try {
                    env.createSession(bytes, it)
                } catch (e: OrtException) {
                    if (o.file !in specialties || e.message?.contains("Failed to find kernel") != true) throw e
                    // Keep portable graph rewrites but skip ARM layout transforms on unsupported kernels.
                    it.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT)
                    env.createSession(bytes, it)
                }
            }
            try {
                val report = when {
                    o.gpu -> tr(R.string.ui_runtime_rgb_nhwc_three_detection_scales, o.gpuAsset, if (o.eco) "128×256" else "640×640")
                    o.provider == "NNAPI" -> NnapiProbe.verify(env, session) + "\n"
                    else -> ""
                }
                val input = session.inputInfo.values.single().info as TensorInfo
                val output = session.outputInfo.values.single().info as TensorInfo
                val dims = input.shape
                require(input.type == OnnxJavaType.FLOAT && dims.size == 4 && dims[0] in listOf(1L, -1L) &&
                    dims[1] == 3L && dims.drop(2).all { it == -1L || it in 32L..1280L }) { tr(R.string.ui_requires_float32_rgb_nchw_input) }
                val names = ModelClassMetadataParser.fromMetadata(session.metadata.customMetadata)
                specialties[o.file]?.let { item ->
                    require(names.size == item.classes && session.metadata.customMetadata["source_sha256"] == item.sha) {
                        tr(R.string.ui_model_labels_or_source_do_not)
                    }
                }
                val w = if (dims[3] < 0) 640 else dims[3].toInt()
                val h = if (dims[2] < 0) 640 else dims[2].toInt()
                require(output.type == OnnxJavaType.FLOAT && output.shape.size == 3) { tr(R.string.ui_only_single_output_raw_yolo_detectors) }
                val shape = if (dims.any { it < 0 } || output.shape.any { it < 0 }) {
                    val name = session.inputNames.single()
                    OnnxTensor.createTensor(env, java.nio.FloatBuffer.allocate(3*w*h),
                        longArrayOf(1, 3, h.toLong(), w.toLong())).use { tensor ->
                        session.run(mapOf(name to tensor)).use { (it[0] as OnnxTensor).info.shape }
                    }
                } else output.shape
                val labels = names.ifEmpty {
                    val coco = app.resources.openRawResource(R.raw.classes).bufferedReader().useLines { rows -> rows.filter(String::isNotBlank).toList() }
                    unnamedLabels(shape, coco)
                }
                require(output.type == OnnxJavaType.FLOAT && shape.size == 3 && shape[0] == 1L &&
                    shape.drop(1).all { it in 1L..100000L } && shape.drop(1).any { it.toInt() in labels.size+4..labels.size+5 }) {
                    tr(R.string.ui_use_raw_yolo_with_matching_names)
                }
                val builtIn = o.file in presets
                val details = ModelDetails.formatModel(ModelRuntimeDetails(
                    asset, bytes.size.toLong(), MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
                    env.version, session.inputInfo.map { "${it.key} ${it.value.info}" },
                    session.outputInfo.map { "${it.key} ${it.value.info}" }, "$w×$h", labels.size,
                    if (names.isEmpty()) tr(R.string.ui_inferred_from_output_check_classes) else "ONNX metadata", if (builtIn) "10" else null, if (o.provider == "NNAPI") "21" else if (builtIn) "22" else null
                ))
                return Engine(session, w, h, labels, "Backend: ${o.provider} threads=${o.cpuThreads}\n$report$details").also {
                    if (o.gpu) it.gpu = GpuRunner(app, o.provider, w, h, o.gpuAsset) else if (o.pipeline) it.pinHd(env, shape)
                }
            } catch (e: Throwable) {
                session.close()
                throw e
            }
        }
    }
}

internal class FrameBuffer(val w: Int, val h: Int) {
    private val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val pixels = IntArray(w * h)
    private val planar = FloatArray(3*w*h)
    val tensor = ByteBuffer.allocateDirect(w * h * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()

    fun prepare(image: ImageProxy, vw: Int, vh: Int, mirror: Boolean, fishing: Boolean, gpu: Boolean = false): FrameTransform {
        val crop = image.cropRect
        val rotation = image.imageInfo.rotationDegrees
        val sw = if (rotation % 180 == 0) crop.width() else crop.height()
        val sh = if (rotation % 180 == 0) crop.height() else crop.width()
        val scale = minOf(w.toFloat()/sw, h.toFloat()/sh)
        val dx = (w - sw * scale)/2
        val dy = (h - sh * scale)/2
        matrix.apply {
            setTranslate(-crop.exactCenterX(), -crop.exactCenterY())
            postRotate(rotation.toFloat())
            postScale(if (mirror) -scale else scale, scale)
            postTranslate(w/2f, h/2f)
        }
        val source = image.toBitmap()
        canvas.save()
        try {
            canvas.drawColor(Color.BLACK)
            canvas.clipRect(dx, dy, w-dx, h-dy)
            canvas.drawBitmap(source, matrix, paint)
        } finally { canvas.restore(); source.recycle() }
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        if (!fishing) {
            if (gpu) packNhwc(pixels, planar) else packRgb(pixels, planar)
            tensor.clear()
            tensor.put(planar)
            tensor.flip()
        }
        val map = PreviewGeometry.centerCropMapping(sw, sh, vw, vh)
        return FrameTransform(w, h, sw, sh, vw, vh, scale, dx, dy, map.scale, map.scaleY, map.offsetX, map.offsetY)
    }
}
