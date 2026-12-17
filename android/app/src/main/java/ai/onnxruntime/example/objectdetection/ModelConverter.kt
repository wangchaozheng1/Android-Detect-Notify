package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.*
import android.app.Application
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.abs

internal object ModelConverter {
    fun convert(app: Application, env: OrtEnvironment, o: Options, active: Engine, ort: Boolean): File {
        require(o.file.endsWith(".onnx", true)) { tr(R.string.ui_choose_the_source_onnx_file) }
        val bytes = if (isBundled(o.file)) app.assets.open(o.file).use { it.readBytes() }
            else File(app.filesDir, o.file).readBytes()
        val ext = if (ort) "ort" else "onnx"
        val base = o.file.removePrefix("user-").substringAfter('-').dropLast(5).takeLast(40)
        val file = File(app.filesDir, "user-${System.currentTimeMillis()}-$base-opt.$ext")
        try {
            OrtSession.SessionOptions().use { opt ->
                opt.setIntraOpNumThreads(o.cpuThreads)
                opt.setOptimizationLevel(if (ort) OrtSession.SessionOptions.OptLevel.ALL_OPT else OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                opt.setOptimizedModelFilePath(file.absolutePath)
                if (ort) opt.addConfigEntry("session.save_model_format", "ORT")
                env.createSession(bytes, opt).close()
            }
            require(file.length() in 1..67108864L) { tr(R.string.ui_export_is_empty_or_exceeds_64) }
            Engine.load(app, env, o.copy(file = file.name)).use { test ->
                require(active.width == test.width && active.height == test.height && active.labels == test.labels)
                val input = FloatBuffer.wrap(FloatArray(3 * test.width * test.height) { (it % 255) / 255f })
                val shape = longArrayOf(1, 3, test.height.toLong(), test.width.toLong())
                OnnxTensor.createTensor(env, input, shape).use { tensor ->
                    fun run(e: Engine) = e.session.run(mapOf(e.session.inputNames.first() to tensor)).use {
                        (it.get(0) as OnnxTensor).floatBuffer
                    }
                    val a = run(active)
                    val b = run(test)
                    require(a.remaining() == b.remaining() && a.hasRemaining())
                    while (a.hasRemaining()) {
                        val x = a.get()
                        val y = b.get()
                        require(x.isFinite() && y.isFinite() && abs(x-y) <= .002f + .001f * abs(x)) { tr(R.string.ui_test_outputs_differ) }
                    }
                }
            }
            return file
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }
}
