package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class BackgroundAlertTest {
    private val options = Options(armed = true, background = true, remote = true, sms = true, cooldown = 30)
    private val policy = AlertPolicy()

    @Test fun continuousDetectionRepeatsWithoutChargingForMoreTexts() {
        val events = (0..125).map { policy.decide(options, true, it * 1000L, true) }
        assertEquals(listOf(2, 32, 62, 92, 122), events.indices.filter { events[it].standard })
        assertEquals(listOf(2), events.indices.filter { events[it].sms })
    }

    @Test fun foregroundToBackgroundUsesRemainingCooldownAndStopsOnReturn() {
        repeat(3) { policy.decide(options, true, 0L, false) }
        assertFalse(policy.decide(options, true, 29999, true).standard)
        assertEquals(AlertDecision(true, false), policy.decide(options, true, 30000, true))
        assertEquals(AlertDecision(false, false), policy.decide(options, true, 60000, false))
    }

    @Test fun reconfirmAfterLossAndNeverReplayMissedIntervals() {
        repeat(3) { policy.decide(options, true, 0L, true) }
        policy.decide(options, false, 30000, true)
        repeat(2) { assertFalse(policy.decide(options, true, 120000, true).standard) }
        assertEquals(AlertDecision(true, true), policy.decide(options, true, 120001, true))
        assertEquals(AlertDecision(false, false), policy.decide(options, true, 120002, true))
    }

    @Test fun disarmedOrMissingTargetStaysSilent() {
        repeat(100) {
            assertEquals(AlertDecision(false, false), policy.decide(options.copy(armed = false), true, it*1000L, true))
            assertEquals(AlertDecision(false, false), policy.decide(options, false, it*1000L, true))
        }
    }

    @Test fun feishuDoesNotRequirePopup() {
        val route = options.copy(popup = false, sms = false)
        repeat(3) { policy.decide(route, true, 0L, true) }
        assertEquals(AlertDecision(true, false), policy.decide(route, true, 30000, true))
    }
}
