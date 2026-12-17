package ai.onnxruntime.example.objectdetection

import ai.onnxruntime.*
import java.io.File
import java.nio.FloatBuffer
import org.json.JSONArray

// Profile one synthetic frame, not camera data. A registered provider alone
// doesn't establish that any work actually ran on it.
internal object NnapiProbe {
    fun verify(env: OrtEnvironment, session: OrtSession): String {
        val zeros = FloatBuffer.allocate(3 * 640 * 640)
        val counts = mutableMapOf<String, Int>()
        try {
            OnnxTensor.createTensor(env, zeros, longArrayOf(1, 3, 640, 640)).use { input ->
                session.run(mapOf(session.inputNames.single() to input)).use { result ->
                    val raw = result[0] as OnnxTensor
                    check(raw.info.shape.contentEquals(longArrayOf(1, 84, 8400)))
                    val data = raw.floatBuffer
                    while (data.hasRemaining()) check(data.get().isFinite()) { tr(R.string.ui_non_finite_nnapi_result) }
                }
            }
        } finally {
            val file = File(session.endProfiling())
            try {
                val events = JSONArray(file.readText())
                for (i in 0 until events.length()) {
                    val provider = events.getJSONObject(i).optJSONObject("args")?.optString("provider").orEmpty()
                    if (provider.isNotBlank()) counts[provider] = (counts[provider] ?: 0) + 1
                }
            } finally {
                file.delete()
            }
        }
        val delegated = counts.entries.filter { it.key.contains("nnapi", ignoreCase = true) }.sumOf { it.value }
        check(delegated > 0) { tr(R.string.ui_no_nnapi_execution_recorded, counts) }
        return tr(R.string.ui_nnapi_trial, counts)
    }
}
