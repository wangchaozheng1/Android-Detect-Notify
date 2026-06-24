package ai.onnxruntime.example.objectdetection

import android.content.Context
import android.content.res.AssetManager

internal class NcnnDetectorBridge private constructor(
    private var nativeHandle: Long
) : AutoCloseable {
    fun detect(inputTensor: FloatArray, width: Int, height: Int): FloatArray {
        val handle = nativeHandle
        check(handle != 0L) { "NCNN detector has been closed" }
        return nativeDetect(handle, inputTensor, width, height)
    }

    override fun close() {
        val handle = nativeHandle
        if (handle != 0L) {
            nativeRelease(handle)
            nativeHandle = 0L
        }
    }

    private external fun nativeDetect(handle: Long, inputTensor: FloatArray, width: Int, height: Int): FloatArray
    private external fun nativeRelease(handle: Long)

    internal data class CreateResult(
        val detector: NcnnDetectorBridge?,
        val errorMessage: String?
    )

    companion object {
        private val libraryLoadResult: kotlin.Result<Unit> = runCatching {
            System.loadLibrary("ncnn")
            System.loadLibrary("ncnn_bridge")
        }

        fun create(context: Context): CreateResult {
            libraryLoadResult.exceptionOrNull()?.let { error ->
                return CreateResult(null, error.message ?: error.javaClass.simpleName)
            }

            return try {
                val handle = nativeCreate(
                    context.assets,
                    NcnnModelAssets.PARAM_ASSET_PATH,
                    NcnnModelAssets.BIN_ASSET_PATH,
                    NcnnModelAssets.INPUT_NAME,
                    NcnnModelAssets.OUTPUT_NAME,
                    RealtimePerformanceConfig.INTRA_OP_THREADS
                )
                CreateResult(NcnnDetectorBridge(handle), null)
            } catch (e: Throwable) {
                CreateResult(null, e.message ?: e.javaClass.simpleName)
            }
        }

        @JvmStatic
        private external fun nativeCreate(
            assetManager: AssetManager,
            paramPath: String,
            binPath: String,
            inputName: String,
            outputName: String,
            numThreads: Int
        ): Long
    }
}
