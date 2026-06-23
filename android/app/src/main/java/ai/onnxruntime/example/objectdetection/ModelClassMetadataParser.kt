package ai.onnxruntime.example.objectdetection

internal object ModelClassMetadataParser {
    private val metadataKeys = listOf("names", "classes", "class_names", "labels")
    private val dictEntryRegex = Regex("""['"]?(\d+)['"]?\s*:\s*['"]([^'"]+)['"]""")
    private val quotedValueRegex = Regex("""['"]([^'"]+)['"]""")

    fun fromMetadata(metadata: Map<String, String>): List<String> {
        val valuesByLowercaseKey = metadata.entries.associate { it.key.lowercase() to it.value }
        for (key in metadataKeys) {
            val parsed = parseNames(valuesByLowercaseKey[key])
            if (parsed.isNotEmpty()) {
                return parsed
            }
        }
        return emptyList()
    }

    fun parseNames(value: String?): List<String> {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return emptyList()
        }

        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            val entries = dictEntryRegex.findAll(trimmed)
                .mapNotNull { match ->
                    val index = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                    val name = match.groupValues[2].trim()
                    if (name.isEmpty()) {
                        null
                    } else {
                        index to name
                    }
                }
                .toList()

            if (entries.isNotEmpty()) {
                return entries.sortedBy { it.first }.map { it.second }
            }
        }

        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            return quotedValueRegex.findAll(trimmed)
                .map { it.groupValues[1].trim() }
                .filter { it.isNotEmpty() }
                .toList()
        }

        return emptyList()
    }
}
