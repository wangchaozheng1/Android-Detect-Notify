package ai.onnxruntime.example.objectdetection

import org.junit.Assert.*
import org.junit.Test

class ProfileTest {
    @Test fun profilesAndFallback() {
        val o = Options()
        assertEquals("GPU",o.provider)
        assertEquals(3,tiers.size)
        assertEquals("GPU32",o.profile(2).provider)
        assertTrue(o.profile(0).eco)
        assertEquals("GPU",o.profile(0).provider)
        assertEquals("CPU",o.profile(0).engineChoice("CPU").provider)
        assertEquals("gpu_swift.tflite",o.profile(0).gpuAsset)
        assertEquals("hd640.onnx",o.engineChoice("CPU").file)
        assertEquals("GPU",o.engineChoice("CPU").engineChoice("GPU").provider)
        assertEquals("CPU",o.selectFile("opt-road.onnx").provider)
        assertEquals("CPU",o.copy(fishing=true).provider)
    }
    @Test fun scenesAndLabels() {
        val o = scenes.first().apply(Options()).renameTarget("人")
        assertEquals("门口访客",o.sceneTitle)
        assertEquals("人",o.reportName)
        assertEquals("person",o.target)
        assertEquals("cat",o.copy(target="cat").reportName)
        assertEquals("人",o.profile(0).reportName)
        assertEquals("person",o.selectFile("user-1-custom.onnx").reportName)
        assertEquals("person",o.renameTarget("").reportName)
        assertEquals("钓鱼看漂",o.copy(fishing=true).sceneTitle)
        assertEquals("水下鱼类",o.selectFile("opt-fish.onnx").sceneTitle)
    }
    @Test fun missingMetadata() {
        val coco = List(80) { "c$it" }
        assertEquals(coco,unnamedLabels(longArrayOf(1,84,8400),coco))
        assertEquals(listOf("类别 0","类别 1"),unnamedLabels(longArrayOf(1,8400,6),coco))
        assertTrue(runCatching { unnamedLabels(longArrayOf(1,3,8400),coco) }.isFailure)
    }
}
