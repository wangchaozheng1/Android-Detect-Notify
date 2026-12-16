package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SceneTest {
    @Test fun sceneTargetsExist() {
        val labels = File("src/main/res/raw/classes.txt").readLines()
        assertTrue(scenes.size >= 10)
        assertEquals(scenes.size, scenes.distinctBy { it.target }.size)
        scenes.forEach { assertTrue(it.target in labels) }
    }
    @Test fun localOnlyPresets() {
        scenes.forEach {
            val o = it.apply(Options(fishing = true, remote = true, sms = true, background = true))
            assertTrue(o.armed && o.popup && !o.remote && !o.sms && !o.fishing && !o.background)
            assertNull(o.problem(false))
        }
    }
    @Test fun clearAndSearch() {
        val labels = listOf("cat", "dog", "cell phone")
        assertEquals(listOf("cat"), searchLabels(labels, " 猫 "))
        assertEquals(listOf("cell phone"), searchLabels(labels, "Phone"))
        assertEquals(labels, searchLabels(labels, " "))
        assertTrue(searchLabels(labels, "z").isEmpty())
    }
    @Test fun zoneUsesCenterAndLabel() {
        val o = Options(zone = 60)
        val labels = listOf("person", "dog")
        val box = OverlayDetection(10f, 20f, 30f, 60f, .9f, 0)
        assertTrue(o.matches(box, labels, 100, 200))
        assertFalse(o.matches(box.copy(left = 5f), labels, 100, 200))
        assertFalse(o.matches(box.copy(classIndex = 1), labels, 100, 200))
        assertFalse(o.matches(box, labels, 0, 0))
    }
    @Test fun frameRuleAndRearm() {
        val gate = AlertPolicy()
        val o = Options(armed = true, sms = true, confirm = 5)
        repeat(4) { assertEquals(AlertDecision(false,false), gate.decide(o, true, it.toLong(), false)) }
        assertEquals(AlertDecision(true,true), gate.decide(o, true, 10, false))
        assertFalse(gate.decide(o, true, 60000, false).sms)
    }
    @Test fun fishingKeepsThreeFrames() {
        val o = Options(armed = true, fishing = true, confirm = 1)
        val gate = AlertPolicy()
        assertFalse(gate.decide(o, true, 0, false).standard)
        assertFalse(gate.decide(o, true, 1, false).standard)
        assertTrue(gate.decide(o, true, 2, false).standard)
    }
    @Test fun validation() {
        val o = Options(armed = true)
        assertNotNull(o.copy(sms = true).problem(false))
        assertNotNull(o.copy(remote = true).problem(true))
        assertNotNull(o.copy(popup = false, vibrate = false).problem(true))
        assertNull(o.copy(armed = false, sms = true).problem(false))
    }
    @Test fun catalogUniqueAndPinned() {
        assertTrue(catalog.size >= 10)
        assertEquals(catalog.size, catalog.distinctBy { it.sha }.size)
        catalog.forEach {
            assertTrue(it.sha.matches(Regex("[a-f0-9]{64}")))
            assertTrue(it.url.endsWith(".onnx"))
            assertTrue(it.revision.length == 40)
        }
    }
}
