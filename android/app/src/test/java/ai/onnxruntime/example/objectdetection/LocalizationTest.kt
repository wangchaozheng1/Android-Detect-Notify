package ai.onnxruntime.example.objectdetection

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class LocalizationTest {
    private fun messages(folder: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/strings.xml"))
        val tags = doc.getElementsByTagName("string")
        return (0 until tags.length).associate {
            val node = tags.item(it)
            node.attributes.getNamedItem("name").nodeValue to node.textContent
        }.also { assertEquals(tags.length, it.size) }
    }

    @Test fun translationsPreserveArgumentsAndBotKeyword() {
        val base = messages("values")
        val format = Regex("""%\d+\$[.0-9]*[sdf]""")
        fun slots(s: String) = format.findAll(s).map { it.value }.sorted().toList()
        for (dir in listOf("values-zh", "values-ru")) {
            val translated = messages(dir)
            assertEquals(dir, base.keys, translated.keys)
            base.forEach { (key, text) ->
                val value = translated.getValue(key)
                assertTrue(key, value.trim('"').isNotBlank())
                assertEquals(key, slots(text), slots(value))
                if ("ONNX 视觉" in text) assertTrue(key, "ONNX 视觉" in value)
            }
        }
    }

    @Test fun legacySceneIdsRemainStable() {
        assertEquals("门口访客", scenes.first().apply(Options()).scene)
        assertEquals(scenes.size, scenes.map { it.key }.distinct().size)
    }
}
