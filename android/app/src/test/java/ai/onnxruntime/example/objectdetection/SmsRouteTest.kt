package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class SmsRouteTest {
    private val other = LineChoice(7, 0, "A", "13800000000")
    private val preferred = LineChoice(21, 1, "B", "18900000000")
    private val lines = listOf(other, preferred)

    @Test fun detects189InSecondSlotAndRoutesToOtherNumber() {
        val o = suggestRoute(lines, Options())
        assertEquals(21, o.simId)
        assertEquals(other.phone, o.recipient)
        assertNull(smsRouteError(o, lines))
        assertFalse(o.sms)
    }
    @Test fun ambiguousOrUnknownNumbersNeedSelection() {
        assertEquals(-1, suggestRoute(lines.map { it.copy(phone = "") }, Options()).simId)
        assertEquals(-1, suggestRoute(lines.map { it.copy(phone = preferred.phone) }, Options()).simId)
    }
    @Test fun noFallbackOnRemovedSim() {
        val o = suggestRoute(lines, Options())
        assertNotNull(smsRouteError(o, listOf(other)))
        assertNotNull(smsRouteError(o.copy(recipient = "+86 189-0000-0000"), lines))
    }
    @Test fun manualChoicesPersist() {
        val o = Options(simId = 7, recipient = "13900000000")
        assertEquals(o, suggestRoute(lines, o))
        assertNull(smsRouteError(o, lines))
        assertEquals("189****0000", maskNumber("+86 189-0000-0000"))
    }
    @Test fun rejectShortCodesAndMultipleRecipients() {
        for (n in listOf("10086", "13800000000,18900000000", "12345678901", "", "13800000000;")) {
            assertTrue(domesticNumber(n).isEmpty())
        }
    }
    @Test fun keepMessageShortAndSingleLine() {
        val message = smsBody("检测\n" + "长".repeat(100))
        assertTrue(message.length < 70)
        assertFalse(message.contains('\n'))
    }
}
