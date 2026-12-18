package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class HomeButtonTest {
    @Test fun buttonsAreIndependentAndSimpleResetKeepsLayout() {
        val original = Options()
        for (button in HomeButton.entries) {
            val hidden = original.show(button, false)
            assertTrue(original.shows(button))
            assertEquals(listOf(button), HomeButton.entries.filterNot(hidden::shows))
            assertFalse(hidden.defaults(false).shows(button))
            assertTrue(hidden.defaults(true).shows(button))
            assertEquals(original, hidden.show(button, true))
        }
    }
}
