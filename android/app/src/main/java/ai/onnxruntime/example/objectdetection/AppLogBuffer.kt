package ai.onnxruntime.example.objectdetection

import java.util.ArrayDeque

internal class AppLogBuffer(private val maxLines: Int) {
    private val entries = ArrayDeque<String>()

    @Synchronized
    fun add(message: String) {
        entries.addLast(message)
        while (entries.size > maxLines) {
            entries.removeFirst()
        }
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun lines(): List<String> {
        return entries.toList()
    }

    @Synchronized
    fun copyText(): String {
        return entries.joinToString(separator = "\n")
    }
}
