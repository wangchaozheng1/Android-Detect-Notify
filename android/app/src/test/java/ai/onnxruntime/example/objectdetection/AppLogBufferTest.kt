package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogBufferTest {
    @Test
    fun keeps_only_latest_max_lines() {
        val buffer = AppLogBuffer(maxLines = 3)

        buffer.add("one")
        buffer.add("two")
        buffer.add("three")
        buffer.add("four")

        assertEquals(listOf("two", "three", "four"), buffer.lines())
    }

    @Test
    fun copy_text_contains_all_current_lines() {
        val buffer = AppLogBuffer(maxLines = 10)

        buffer.add("camera opened")
        buffer.add("inference finished")

        assertEquals("camera opened\ninference finished", buffer.copyText())
    }

    @Test
    fun clear_removes_lines() {
        val buffer = AppLogBuffer(maxLines = 10)

        buffer.add("camera opened")
        buffer.clear()

        assertTrue(buffer.lines().isEmpty())
        assertEquals("", buffer.copyText())
    }
}
