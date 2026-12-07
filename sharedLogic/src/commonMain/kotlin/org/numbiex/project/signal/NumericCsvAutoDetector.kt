package org.numbiex.project.signal

data class NumericCsvDetection(
    val preset: NumericCsvPreset,
    val exampleLines: List<String>,
    val detectedHeader: Boolean,
)

/** Proposes a tested mapping from a short sample of unquoted numeric CSV lines. */
object NumericCsvAutoDetector {
    fun detect(rawLines: List<String>): NumericCsvDetection? {
        val lines =
            rawLines
                .asSequence()
                .map(String::trim)
                .filter(String::isNotEmpty)
                .take(NumericCsvPresetEngine.MAX_EXAMPLE_LINES)
                .toList()
        if (lines.size !in NumericCsvPresetEngine.MIN_EXAMPLE_LINES..NumericCsvPresetEngine.MAX_EXAMPLE_LINES) return null
        if (lines.any { it.length > NumericCsvPresetEngine.MAX_LINE_LENGTH || '"' in it }) return null

        return listOf(',', ';', '\t')
            .mapNotNull { delimiter ->
                val split = lines.map { it.split(delimiter).map(String::trim) }
                val width = split.first().size
                if (width !in 1..NumericCsvPresetEngine.MAX_COLUMNS || split.any { it.size != width }) return@mapNotNull null
                val firstLooksHeader = split.first().any { it.toDoubleOrNull() == null }
                val headers = if (firstLooksHeader) split.first() else emptyList()
                val rows = if (firstLooksHeader) split.drop(1) else split
                if (rows.size < NumericCsvPresetEngine.MIN_EXAMPLE_LINES) return@mapNotNull null
                val numericColumns =
                    (0 until width).filter { index ->
                        rows.all { row -> row[index].toDoubleOrNull()?.isFinite() == true }
                    }
                if (numericColumns.isEmpty()) return@mapNotNull null
                val sequenceColumn =
                    headers
                        .indexOfFirst { it.contains("seq", true) || it.equals("index", true) }
                        .takeIf { it >= 0 }
                        ?.takeIf { it in numericColumns }
                        ?: numericColumns.firstOrNull { column -> looksLikeSequence(rows.map { it[column] }) }
                val timeColumn =
                    headers
                        .indexOfFirst { it.contains("time", true) || it.contains("timestamp", true) }
                        .takeIf { it >= 0 }
                        ?.takeIf { it in numericColumns && it != sequenceColumn }
                        ?: numericColumns.firstOrNull { column -> column != sequenceColumn && looksLikeTime(rows.map { it[column] }) }
                val valueColumns = numericColumns.filter { it != sequenceColumn && it != timeColumn }
                if (valueColumns.isEmpty()) return@mapNotNull null
                val preset =
                    NumericCsvPreset(
                        name = "Auto-detected CSV",
                        delimiter = delimiter,
                        sequenceColumn = sequenceColumn,
                        deviceTimeMillisColumn = timeColumn,
                        channels =
                            valueColumns.mapIndexed { index, column ->
                                val label =
                                    headers.getOrNull(column)?.takeIf(String::isNotBlank)
                                        ?: "Signal ${index + 1}"
                                CsvChannelMapping(label, inferUnit(label), column)
                            },
                    )
                val examples =
                    rows
                        .take(NumericCsvPresetEngine.MAX_EXAMPLE_LINES)
                        .map { it.joinToString(delimiter.toString()) }
                if (!NumericCsvPresetEngine.evaluate(preset, examples).passed) {
                    null
                } else {
                    NumericCsvDetection(preset, examples, firstLooksHeader)
                }
            }.maxByOrNull { detection ->
                detection.preset.channels.size * 10 +
                    (if (detection.preset.sequenceColumn != null) 2 else 0) +
                    (if (detection.detectedHeader) 1 else 0)
            }
    }

    private fun looksLikeSequence(values: List<String>): Boolean {
        val numbers = values.map { it.toLongOrNull() ?: return false }
        return numbers.size >= 3 && numbers.zipWithNext().all { (a, b) -> b == a + 1L }
    }

    private fun looksLikeTime(values: List<String>): Boolean {
        val numbers = values.map { it.toLongOrNull() ?: return false }
        return numbers.size >= 3 && numbers.zipWithNext().all { (a, b) -> b > a } &&
            numbers
                .zipWithNext()
                .map { it.second - it.first }
                .distinct()
                .size <= 2
    }

    private fun inferUnit(name: String): String =
        when {
            name.contains("temp", true) -> "°C"
            name.contains("humid", true) || name.contains("moist", true) -> "%"
            name.contains("volt", true) -> "V"
            name.contains("pressure", true) -> "hPa"
            else -> ""
        }
}
