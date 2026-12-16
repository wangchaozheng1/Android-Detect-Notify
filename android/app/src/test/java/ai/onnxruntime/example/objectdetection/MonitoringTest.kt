package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class MonitoringTest {
    @Test fun requireConsecutiveHitsAndRearmAfterAbsence() {
        val gate = AlertGate()
        val result = listOf(true, false, true, true, true, true, false, true, true, true)
            .mapIndexed { i, hit -> gate.check(hit, i*1000L, 5) }
        assertEquals(listOf(4,9), result.indices.filter { result[it] })
    }
    @Test fun cooldownIsRespected() {
        val gate = AlertGate()
        repeat(3) { gate.check(true, 0, 30) }
        gate.check(false, 1, 30)
        repeat(20) { assertFalse(gate.check(true, 29999, 30)) }
        assertTrue(gate.check(true, 30000, 30))
    }
    private fun frame(y: Int): IntArray {
        val rgb = IntArray(10000)
        if (y >= 0) for (i in y-2..y+2) for (x in 49..51) rgb[i*100+x] = 0xffffff
        return rgb
    }
    private val p = PointRatio(.5f,.5f)
    @Test fun realMovementNeedsSeveralFrames() {
        for (y in listOf(42,59)) {
            val t = FloatTracker()
            repeat(10) { assertFalse(t.track(frame(50),100,100,p,4).bite) }
            repeat(2) { assertFalse(t.track(frame(y),100,100,p,4).bite) }
            assertTrue(t.track(frame(y),100,100,p,4).bite)
            assertFalse(t.track(frame(50),100,100,p,4).bite)
        }
    }
    @Test fun ignoreLowContrastAndBriefDisappearance() {
        val t = FloatTracker()
        repeat(20) { assertFalse(t.track(frame(-1),100,100,p,4).bite) }
        t.track(frame(50),100,100,p,4)
        repeat(7) { assertFalse(t.track(frame(-1),100,100,p,4).bite) }
        assertTrue(t.track(frame(-1),100,100,p,4).bite)
    }
    @Test fun allowOnlyFeishuBotUrls() {
        val hook = "https://open.feishu.cn/open-apis/bot/v2/hook/01234567890123456789"
        assertTrue(validHook(hook))
        assertFalse(validHook(hook.replace("cn/", "cn.example.org/")))
        assertFalse(validHook(hook.replace("https:", "http:")))
        assertFalse(validHook("$hook?redirect=1"))
    }
}
