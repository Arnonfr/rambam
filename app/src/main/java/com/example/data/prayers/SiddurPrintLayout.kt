package com.example.data.prayers

internal data class SiddurPrintLine(val text: String, val centered: Boolean, val enlargedOpening: Boolean)

internal data class SiddurPrintParagraph(
    val sourcePage: Int,
    val pageHeading: String?,
    val fontScale: Float,
    val lines: List<SiddurPrintLine>
)

/** Line boundaries checked against Torah Ohr, Schulzinger Bros., 1940, scan pages 7 and 9–11.
 * https://commons.wikimedia.org/wiki/File:Siddur_Torah_Ohr_(Schulzinger_Bros._1940).pdf
 * Read the same prayer text as the standard reader, including its weekday instructions.
 */
internal object SiddurPrintLayout {
    private val word = Regex("[^\\s־]+־*")

    private class Layout(
        val page: Int,
        vararg val lineEnds: Int,
        val heading: String? = null,
        val scale: Float = 1f,
        val openingLines: Set<Int> = emptySet()
    )

    // Negative ends identify the shorter, centered lines in the print source. Indices
    // match the paragraphs returned by PrayerRepository after PrayerTextSelection.
    private val morning = Layout(7, 10, -12, heading = "השכמת הבקר", openingLines = setOf(0))
    private val blessings = listOf(
        Layout(9, 7, -13, 22, 29, 37, 46, 54, -58, 66, 73, 81, 89, 97, 104, -106,
            heading = "נוסח הברכות על הסדר", openingLines = setOf(0, 8)),
        Layout(9, 8, -14, 22, 30, 38),
        Layout(10, 8, heading = "השכמת הבקר"),
        Layout(10, 9),
        Layout(10, 8, -10),
        Layout(10, 8, -9),
        Layout(10, -7, scale = .72f),
        Layout(10, 8, -10),
        Layout(10, 8, -9),
        Layout(10, 8, -9),
        Layout(10, 9),
        Layout(10, 9),
        Layout(10, 9),
        Layout(10, 8, -11),
        Layout(10, 8, 16, 28, 39, 48, 58, scale = .88f),
        Layout(11, 8, -10, heading = "השכמת הבקר", scale = .88f),
        Layout(11, 12, 24, 33, 43, 55, -57, scale = .88f),
        Layout(11, 8, -13),
        Layout(11, 10, 18, 27, -34, scale = .91f),
        Layout(11, 9, 17, -20),
        Layout(11, 13, 22, 34, 45, scale = .88f, openingLines = setOf(0)),
        Layout(11, 10, 20, 32, 41, 52, -57, scale = .88f)
    )

    fun resolve(sectionId: String, paragraphIndex: Int, text: String): SiddurPrintParagraph? {
        val layout = when (sectionId) {
            "morning" -> morning.takeIf { paragraphIndex == 0 }
            "blessings" -> blessings.getOrNull(paragraphIndex)
            else -> null
        } ?: return null
        val words = word.findAll(text).toList()
        if (words.size != kotlin.math.abs(layout.lineEnds.last())) return null

        var start = 0
        val lines = layout.lineEnds.mapIndexed { index, end ->
            val next = kotlin.math.abs(end)
            SiddurPrintLine(
                text.substring(words[start].range.first, words[next - 1].range.last + 1),
                centered = end < 0,
                enlargedOpening = index in layout.openingLines
            ).also { start = next }
        }
        return SiddurPrintParagraph(layout.page, layout.heading, layout.scale, lines)
    }
}
