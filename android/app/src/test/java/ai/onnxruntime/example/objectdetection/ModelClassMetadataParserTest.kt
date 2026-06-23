package ai.onnxruntime.example.objectdetection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelClassMetadataParserTest {
    @Test
    fun parsesUltralyticsPythonDictNames() {
        val classes = ModelClassMetadataParser.parseNames("{0: 'person', 1: 'bicycle', 2: 'car'}")

        assertEquals(listOf("person", "bicycle", "car"), classes)
    }

    @Test
    fun parsesJsonLikeDictNamesByNumericKeyOrder() {
        val classes = ModelClassMetadataParser.parseNames(
            """{"2": "car", "0": "person", "1": "bicycle"}"""
        )

        assertEquals(listOf("person", "bicycle", "car"), classes)
    }

    @Test
    fun parsesQuotedListNames() {
        val classes = ModelClassMetadataParser.parseNames("['person', 'bicycle', 'car']")

        assertEquals(listOf("person", "bicycle", "car"), classes)
    }

    @Test
    fun returnsEmptyListForUnparseableNames() {
        val classes = ModelClassMetadataParser.parseNames("not class metadata")

        assertTrue(classes.isEmpty())
    }

    @Test
    fun readsKnownClassMetadataKeys() {
        val classes = ModelClassMetadataParser.fromMetadata(
            mapOf("author" to "ultralytics", "names" to "{0: 'person', 1: 'bicycle'}")
        )

        assertEquals(listOf("person", "bicycle"), classes)
    }
}
