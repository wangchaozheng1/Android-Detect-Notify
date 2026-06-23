package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import ai.onnxruntime.extensions.OrtxPackage

internal object OrtSessionFactory {
    data class SessionSetup(
        val session: OrtSession,
        val metadata: Metadata
    )

    data class Metadata(
        val requestedBackend: DetectorBackend,
        val selectedBackend: DetectorBackend,
        val fallbackReason: String?
    ) {
        fun displayText(): String {
            if (fallbackReason.isNullOrBlank() && requestedBackend == selectedBackend) {
                return selectedBackend.displayName
            }
            val reason = fallbackReason?.takeIf { it.isNotBlank() } ?: "none"
            return "${selectedBackend.displayName} (requested ${requestedBackend.displayName}; fallback: $reason)"
        }
    }

    fun createFastSession(
        env: OrtEnvironment,
        modelBytes: ByteArray
    ): SessionSetup {
        var firstFailure: String? = null
        val requestedBackend = DetectorBackend.fastFallbackOrder().first()

        for (backend in DetectorBackend.fastFallbackOrder()) {
            try {
                val options = createOptionsFor(backend)
                val session = env.createSession(modelBytes, options)
                return SessionSetup(
                    session = session,
                    metadata = Metadata(
                        requestedBackend = requestedBackend,
                        selectedBackend = backend,
                        fallbackReason = firstFailure
                    )
                )
            } catch (e: OrtException) {
                if (firstFailure == null) {
                    firstFailure = "${backend.displayName}: ${e.message ?: e.javaClass.simpleName}"
                }
            } catch (e: UnsatisfiedLinkError) {
                if (firstFailure == null) {
                    firstFailure = "${backend.displayName}: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }

        throw IllegalStateException("Unable to create ONNX Runtime session")
    }

    private fun createOptionsFor(backend: DetectorBackend): OrtSession.SessionOptions {
        val options = OrtSession.SessionOptions()
        options.registerCustomOpLibrary(OrtxPackage.getLibraryPath())
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        options.setIntraOpNumThreads(RealtimePerformanceConfig.INTRA_OP_THREADS)

        when (backend) {
            DetectorBackend.NNAPI -> options.addNnapi()
            DetectorBackend.XNNPACK -> options.addXnnpack(
                mapOf("intra_op_num_threads" to RealtimePerformanceConfig.INTRA_OP_THREADS.toString())
            )
            DetectorBackend.CPU -> Unit
        }

        return options
    }
}
