package ai.onnxruntime.example.objectdetection

import android.app.Application
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import java.util.concurrent.Callable
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.gpu.GpuDelegateFactory.Options

// LiteRT must create, invoke and destroy its GPU delegate on one thread.
internal class GpuRunner(app: Application, backend: String, private val width: Int, private val height: Int,
                         asset: String) : AutoCloseable {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "VisionGpu") }
    private var delegate: GpuDelegate? = null
    private var interpreter: Interpreter? = null
    private val heads = Array(6) { i ->
        val stride = 8 shl (i/2)
        FloatArray(if (i % 2 == 0) 64 else (width / stride) * (height / stride) * 80)
    }
    private val regression = Array(3) { FloatBuffer.allocate(0) }
    private val inputs = arrayOf<Any>(0)
    init {
        try {
            worker.submit(Callable {
                val opts = Options().setPrecisionLossAllowed(backend != "GPU32")
                    .setInferencePreference(Options.INFERENCE_PREFERENCE_SUSTAINED_SPEED)
                val gpu = GpuDelegate(opts)
                delegate = gpu
                val data = app.assets.open(asset).use { it.readBytes() }
                val model = ByteBuffer.allocateDirect(data.size).order(ByteOrder.nativeOrder())
                model.put(data).rewind()
                val engine = Interpreter(model, Interpreter.Options().setNumThreads(2).addDelegate(gpu))
                interpreter = engine
                check(engine.inputTensorCount == 1 && engine.outputTensorCount == 6)
                for (i in heads.indices) {
                    val stride = 8 shl (i/2)
                    check(engine.getOutputTensor(i).shape().contentEquals(intArrayOf(1, height / stride, width / stride, if (i%2==0) 64 else 80)))
                }
                inputs[0] = ByteBuffer.allocateDirect(width*height*12).order(ByteOrder.nativeOrder())
                invoke()
                check(heads.all { row -> row.all { it.isFinite() } } &&
                    regression.all { row -> (0 until row.limit()).all { row.get(it).isFinite() } }) { tr(R.string.ui_invalid_gpu_test_result) }
            }).get()
        } catch (e: LinkageError) {
            close()
            throw IllegalStateException(tr(R.string.ui_gpu_library_unavailable), e)
        } catch (e: Exception) {
            close()
            throw IllegalStateException(e.cause?.message ?: e.message, e)
        }
    }

    private fun invoke() {
        val engine = requireNotNull(interpreter)
        engine.runForMultipleInputsOutputs(inputs, emptyMap())
        // Tensor views are valid only until the next invoke. The caller serializes detection and close.
        for (i in heads.indices) {
            val view = engine.getOutputTensor(i).asReadOnlyBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer()
            if (i % 2 == 0) regression[i/2] = view else view.get(heads[i])
        }
    }

    fun detect(input: FloatBuffer, config: YoloPostProcessor.Config): Result {
        val start = System.nanoTime()
        worker.submit(Callable { inputs[0] = input; invoke() }).get()
        val done = System.nanoTime()
        val boxes = GpuDecoder.decode(heads, config, regression)
        return Result(boxes, (done-start)/1e6, (System.nanoTime()-done)/1e6)
    }

    override fun close() {
        try {
            worker.submit(Callable {
                try { interpreter?.close() } finally { delegate?.close() }
            }).get()
        } finally { worker.shutdown() }
    }
}
