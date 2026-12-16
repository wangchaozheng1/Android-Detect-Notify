package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.*
import android.app.Application
import android.graphics.*
import androidx.camera.core.ImageProxy
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

internal val presets = linkedMapOf("swift.onnx" to "极速 128×256", "lite.onnx" to "轻量 96×192", "yolov8n.onnx" to "精细 640×640")

internal class Engine(val session: OrtSession, val width: Int, val height: Int,
    val labels: List<String>, val details: String) : AutoCloseable {
    override fun close() = session.close()

    companion object {
        fun load(app: Application, env: OrtEnvironment, o: Options): Engine {
            val bytes = if (o.file in presets) app.assets.open(o.file).use { it.readBytes() }
                else File(app.filesDir, o.file).readBytes()
            val session = OrtSession.SessionOptions().use {
                it.setIntraOpNumThreads(o.cpuThreads)
                it.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                env.createSession(bytes, it)
            }
            try {
                val input = session.inputInfo.values.single().info as TensorInfo
                val output = session.outputInfo.values.single().info as TensorInfo
                val dims = input.shape
                require(input.type == OnnxJavaType.FLOAT && dims.size == 4 && dims[0] in listOf(1L, -1L) &&
                    dims[1] == 3L && dims.drop(2).all { it == -1L || it in 32L..1280L }) { "需要 Float32 RGB NCHW 输入" }
                val names = ModelClassMetadataParser.fromMetadata(session.metadata.customMetadata)
                val labels = names.ifEmpty {
                    app.resources.openRawResource(R.raw.classes).bufferedReader().useLines { rows -> rows.filter(String::isNotBlank).toList() }
                }
                val w = if (dims[3] < 0) 640 else dims[3].toInt()
                val h = if (dims[2] < 0) 640 else dims[2].toInt()
                require(output.type == OnnxJavaType.FLOAT && output.shape.size == 3) { "仅支持单输出 raw YOLO 目标检测" }
                val shape = if (dims.any { it < 0 } || output.shape.any { it < 0 }) {
                    val name = session.inputNames.single()
                    OnnxTensor.createTensor(env, java.nio.FloatBuffer.allocate(3*w*h),
                        longArrayOf(1, 3, h.toLong(), w.toLong())).use { tensor ->
                        session.run(mapOf(name to tensor)).use { (it[0] as OnnxTensor).info.shape }
                    }
                } else output.shape
                require(output.type == OnnxJavaType.FLOAT && shape.size == 3 && shape[0] == 1L &&
                    shape.drop(1).all { it in 1L..100000L } && shape.drop(1).any { it.toInt() in labels.size+4..labels.size+5 }) {
                    "需要 raw YOLO 输出和匹配的 names 标签，缺省按 COCO 80 类解析"
                }
                val builtIn = o.file in presets
                val details = ModelDetails.formatModel(ModelRuntimeDetails(
                    o.file, bytes.size.toLong(), MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
                    env.version, session.inputInfo.map { "${it.key} ${it.value.info}" },
                    session.outputInfo.map { "${it.key} ${it.value.info}" }, "$w×$h", labels.size,
                    if (names.isEmpty()) "classes.txt" else "ONNX metadata", if (builtIn) "10" else null, if (builtIn) "22" else null
                ))
                return Engine(session, w, h, labels, details)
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
    val tensor = ByteBuffer.allocateDirect(w * h * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()

    fun prepare(image: ImageProxy, vw: Int, vh: Int, mirror: Boolean, fishing: Boolean): FrameTransform {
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
            val n = pixels.size
            for (i in pixels.indices) {
                val p = pixels[i]
                tensor.put(i, (p shr 16 and 255) / 255f)
                tensor.put(i+n, (p shr 8 and 255) / 255f)
                tensor.put(i+2*n, (p and 255) / 255f)
            }
            tensor.rewind()
        }
        val map = PreviewGeometry.centerCropMapping(sw, sh, vw, vh)
        return FrameTransform(w, h, sw, sh, vw, vh, scale, dx, dy, map.scale, map.scaleY, map.offsetX, map.offsetY)
    }
}
