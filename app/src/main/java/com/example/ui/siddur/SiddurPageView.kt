package com.example.ui.siddur

import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import com.example.data.siddur.*
import kotlin.math.max
import kotlin.math.min

/** Colours of the printed page in each reader theme. */
data class SiddurPaper(val paper: Color, val ink: Color, val muted: Color, val rule: Color, val edge: Color)

fun siddurPaper(theme: String) = when (theme) {
    "dark", "oled" -> SiddurPaper(Color(0xFF17171A), Color(0xFFEDE6D8), Color(0xFFC9BFAE), Color(0xFFB3A796), Color(0xFF2C2C30))
    "sepia" -> SiddurPaper(Color(0xFFF5EEDA), Color(0xFF231F1A), Color(0xFF504331), Color(0xFF6F6257), Color(0xFFE2D7BC))
    else -> SiddurPaper(Color(0xFFFFFDF8), Color(0xFF231F1A), Color(0xFF504331), Color(0xFF6F6257), Color(0xFFE9E4D9))
}

internal sealed interface Op
private class TextOp(val layout: TextLayoutResult, val x: Float, val y: Float, val color: Color) : Op
private class LineOp(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val stroke: Float, val color: Color) : Op

internal class Laid(val ops: List<Op>, val height: Float, val anchors: Map<String, Int>)

/**
 * Lays a printed page out like the reference HTML renderer: font size relative to a 330-unit text width,
 * explicit printed line breaks, justified lines, last line aligned per band, enlarged words/letters,
 * inline labels, rules, guide words, two columns and the catchword.
 */
private class PageComposer(
    private val measurer: TextMeasurer, private val density: Density,
    private val family: FontFamily, private val colors: SiddurPaper, private val width: Float,
    private val reference: Float,
) {
    private val ops = mutableListOf<Op>()
    private val styles = mutableMapOf<Pair<Float, Boolean>, TextStyle>()
    /** Instructions and explanations are not the prayer text: they are set in Frank Ruhl, as the user asked. */
    private val explanationFamily = com.example.ui.theme.FrankRuhlFontFamily
    private val unit = width / reference // px per layout unit (cqi-like)
    private val target = width * 308f / 330f

    private fun style(px: Float, explanation: Boolean) = styles.getOrPut(px to explanation) {
        with(density) {
            TextStyle(fontFamily = if (explanation) explanationFamily else family, fontSize = px.toSp(), textDirection = TextDirection.Rtl)
        }
    }
    private fun measure(text: AnnotatedString, px: Float, maxWidth: Int? = null, explanation: Boolean = false): TextLayoutResult =
        measurer.measure(if (explanation) text else printGershayim(text), style(px, explanation), softWrap = maxWidth != null, maxLines = if (maxWidth == null) 1 else 20,
            constraints = if (maxWidth == null) Constraints() else Constraints(maxWidth = maxWidth))
    private fun widthOf(r: TextLayoutResult) =
        if (r.lineCount == 0) 0f else r.multiParagraph.getLineRight(0) - r.multiParagraph.getLineLeft(0)
    private fun spaceAt(px: Float, explanation: Boolean = false): Float {
        val two = widthOf(measure(AnnotatedString("א א"), px, explanation = explanation))
        val one = widthOf(measure(AnnotatedString("א"), px, explanation = explanation))
        return max(two - 2 * one, px * .22f)
    }

    private class Token(val text: AnnotatedString, val scale: Float, val label: Boolean)

    private fun tokensFor(band: SiddurBand, rows: List<String>): List<List<Token>> {
        var index = 0
        return rows.map { row ->
            row.split(' ').filter { it.isNotEmpty() }.flatMap { word ->
                val i = index++
                val (wordText, scale) = band.words[i] ?: (word to 1f)
                val labels = band.labels[i].orEmpty()
                val before = labels.filter { !it.after }.map { Token(AnnotatedString(it.text), .55f, true) }
                val after = labels.filter { it.after }.map { Token(AnnotatedString(it.text), .55f, true) }
                val letter = band.letters[i]
                val text = if (letter != null && wordText.contains(letter.first)) buildAnnotatedString {
                    val start = wordText.indexOf(letter.first)
                    var end = start + letter.first.length
                    while (end < wordText.length && Character.getType(wordText[end]).let {
                            it == Character.NON_SPACING_MARK.toInt() || it == Character.ENCLOSING_MARK.toInt() }) end++
                    append(wordText.substring(0, start))
                    pushStyle(SpanStyle(fontSize = letter.second.em)); append(wordText.substring(start, end)); pop()
                    append(wordText.substring(end))
                } else AnnotatedString(wordText)
                before + Token(text, scale, false) + after
            }
        }
    }

    private fun wrap(text: String, px: Float, limit: Float, explanation: Boolean = false): List<String> {
        val rows = mutableListOf<String>(); var row = ""
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            val next = if (row.isEmpty()) word else "$row $word"
            if (row.isNotEmpty() && widthOf(measure(AnnotatedString(next), px, explanation = explanation)) > limit) { rows += row; row = word } else row = next
        }
        if (row.isNotEmpty()) rows += row
        return rows
    }

    private var lastBottomMargin = 0f

    /** Returns the y after the band. [left]/[avail] describe the column the band occupies. */
    fun band(band: SiddurBand, top: Float, left: Float, avail: Float, fitWidth: Float, stretchTo: Float? = null,
             collapse: Boolean = true): Float {
        val base = band.size * unit
        // Small rubrics (up to the Shulchan Aruch headings) are instructions and laws; larger ones are prayer titles.
        val explanation = band.kind == "rubric" && band.size <= 13f
        val rows = band.lines ?: wrap(band.text, base, target, explanation)
        val tokenRows = tokensFor(band, rows)
        fun measureRows(px: Float) = tokenRows.map { row ->
            row.map { token -> measure(token.text, px * token.scale, explanation = explanation || token.label) }
        }
        val space0 = spaceAt(base, explanation)
        val atBaseSize = measureRows(base)
        val longest = atBaseSize.maxOfOrNull { row ->
            row.sumOf { widthOf(it).toDouble() }.toFloat() + space0 * (row.size - 1).coerceAtLeast(0)
        } ?: 0f
        var px = base * if (longest > 0) min(1f, min(target, fitWidth) / longest) else 1f
        // Measure at the final size; shrink a little more if a line still overflows the column.
        var measured = if (px == base) atBaseSize else measureRows(px)
        var space = if (px == base) space0 else spaceAt(px, explanation)
        for (attempt in 1..3) {
            val worst = measured.maxOfOrNull { row -> row.sumOf { widthOf(it).toDouble() }.toFloat() + space * (row.size - 1) } ?: 0f
            if (worst <= avail * 1.001f) break
            px *= avail / worst * .985f
            measured = measureRows(px)
            space = spaceAt(px, explanation)
        }
        val rubric = band.kind == "rubric"
        val lineFactor = if (rubric) 1.35f else 1.13f
        val ref = measure(AnnotatedString("א"), px, explanation = explanation)
        val leadPx = band.lead * px
        var y = top + if (collapse) max(leadPx - lastBottomMargin, 0f) else leadPx
        val rowHeights = tokenRows.map { row -> lineFactor * px * max(1f, row.filter { !it.label }.maxOfOrNull { it.scale } ?: 1f) }
        val natural = rowHeights.sum()
        val extra = if (stretchTo != null && tokenRows.size > 1) max(0f, stretchTo - (y - top) - natural) / (tokenRows.size - 1) else 0f
        tokenRows.forEachIndexed { r, row ->
            val results = measured[r]
            val h = rowHeights[r]
            val baseline = y + (h - ref.size.height) / 2f + ref.firstBaseline
            val widths = results.map { widthOf(it) }
            val sum = widths.sum()
            val isLast = r == tokenRows.lastIndex
            val alignment = band.lineAlign[r] ?: if (!isLast) "justify" else band.align
            val indent = (band.lineIndent[r] ?: 0f).coerceIn(0f, .6f) * avail
            val lineAvail = avail - indent
            val gap = if (alignment == "justify" && row.size > 1) max(space * .6f, (lineAvail - sum) / (row.size - 1)) else space
            val total = sum + gap * (row.size - 1)
            var xRight = when (alignment) {
                "left" -> left + total
                "center" -> left + (lineAvail + total) / 2f
                else -> left + lineAvail
            }
            if (alignment == "justify" && row.size == 1) xRight = left + lineAvail
            results.forEachIndexed { k, res ->
                val w = widths[k]
                val color = if (row[k].label) colors.muted else colors.ink
                ops += TextOp(res, xRight - w - res.multiParagraph.getLineLeft(0), baseline - res.firstBaseline, color)
                xRight -= w + gap
            }
            y += h + if (r < tokenRows.lastIndex) extra else 0f
        }
        lastBottomMargin = (if (rubric) .25f else .12f) * px
        return y + lastBottomMargin
    }

    fun page(page: SiddurPage): Laid {
        ops.clear(); lastBottomMargin = 0f
        val anchors = mutableMapOf<String, Int>()
        val folioPx = 15f * unit
        var y = 0f
        val folio = listOf(page.number.toString() to "right", page.folioTitle to "center", page.folioLeaf to "left")
        var folioH = folioPx * 1.25f
        for ((text, side) in folio) {
            if (text.isBlank()) continue
            val r = measure(AnnotatedString(text), folioPx)
            val w = widthOf(r)
            val x = when (side) { "right" -> width - w; "left" -> 0f; else -> (width - w) / 2f } - r.multiParagraph.getLineLeft(0)
            ops += TextOp(r, x, 0f, colors.ink); folioH = max(folioH, r.size.height.toFloat())
        }
        y += folioH + 8f * unit
        for (item in page.printed) {
            when (item) {
                is SiddurBand -> {
                    if (item.anchor.isNotBlank()) anchors[item.anchor] = y.toInt()
                    y = band(item, y, 0f, width, width)
                }
                is SiddurRule -> {
                    val top = y + 2f * width / 100f
                    if (item.double) {
                        ops += LineOp(0f, top, width, top, 1.2f, colors.rule)
                        ops += LineOp(0f, top + 3.2f, width, top + 3.2f, 1.2f, colors.rule)
                    } else ops += LineOp(width * .42f, top, width * .58f, top, 1.2f, colors.rule)
                    y = top + 3.5f + 1.3f * width / 100f; lastBottomMargin = 0f
                }
                is SiddurGuide -> {
                    val r = measure(AnnotatedString(item.text), 10f * unit)
                    ops += TextOp(r, 14f * unit - r.multiParagraph.getLineLeft(0), y + 4f * unit, colors.ink)
                    y += 4f * unit + r.size.height; lastBottomMargin = 0f
                }
                is SiddurAna -> y = ana(item, y)
                is SiddurColumns -> y = columns(item, y)
            }
        }
        if (page.catchword.isNotBlank()) {
            val r = measure(AnnotatedString(page.catchword), 10f * unit)
            ops += TextOp(r, 14f * unit - r.multiParagraph.getLineLeft(0), y + 4f * unit, colors.ink)
            y += 4f * unit + r.size.height
        }
        return Laid(ops.toList(), y, anchors)
    }

    private fun ana(item: SiddurAna, top: Float): Float {
        val px = item.size * unit
        var y = top + item.lead * px
        val gap = 8f * unit
        for ((verse, initials) in item.pairs) {
            val ini = measure(AnnotatedString(initials), px * .76f)
            val iw = widthOf(ini)
            val v = measure(AnnotatedString(verse), px, maxWidth = (width - iw - gap).toInt().coerceAtLeast(1))
            val vw = v.size.width.toFloat()
            ops += TextOp(v, width - vw, y, colors.ink)
            ops += TextOp(ini, -ini.multiParagraph.getLineLeft(0), y + v.firstBaseline - ini.firstBaseline, colors.ink)
            y += max(v.size.height.toFloat(), px * 1.27f)
        }
        lastBottomMargin = .12f * px
        return y + lastBottomMargin
    }

    private fun columns(item: SiddurColumns, top: Float): Float {
        val start = top + item.lead * 7f * width / 100f
        val half = width / 2f
        val pad = 3f * unit
        val fit = (width - 34f * unit) / 2f
        val labelPx = 3.1f * width / 100f
        fun render(stretch: Float?, record: Boolean): List<Float> {
            val before = ops.size
            val bottoms = item.columns.mapIndexed { i, column ->
                val left = if (i == 0) half + pad else pad
                val inner = half - 2 * pad
                var y = start
                val label = measure(AnnotatedString(column.label.ifBlank { " " }), labelPx)
                if (column.label.isNotBlank()) {
                    val w = widthOf(label)
                    ops += TextOp(label, left + (inner - w) / 2f - label.multiParagraph.getLineLeft(0), y, colors.ink)
                }
                y += max(labelPx * 1.15f, label.size.height.toFloat())
                lastBottomMargin = 0f
                band(column.band, y, left, inner, min(fit, inner), stretch?.let { it - y }, collapse = false)
            }
            if (!record) while (ops.size > before) ops.removeAt(ops.lastIndex)
            return bottoms
        }
        var bottoms = render(null, record = !item.balanced)
        if (item.balanced) bottoms = render(bottoms.max(), record = true)
        val bottom = bottoms.maxOrNull() ?: start
        if (item.columns.size > 1) ops += LineOp(half, start, half, bottom, 1f, colors.rule)
        lastBottomMargin = 0f
        return bottom
    }
}

/**
 * In the siddur face, U+05F4 is drawn as two hairlines. Its right double quote is the heavy wedge pair of the
 * printed page, so gershayim between letters use that glyph. One character for one, so styled ranges stay put.
 */
internal fun printGershayim(text: AnnotatedString): AnnotatedString {
    if (text.text.none { it == '״' || it == '"' }) return text
    val chars = text.text.toCharArray()
    for (i in chars.indices) if (chars[i] == '״' || (chars[i] == '"' && i > 0 && i < chars.lastIndex)) chars[i] = '”'
    return AnnotatedString(String(chars), text.spanStyles, text.paragraphStyles)
}

internal class SiddurPageLayouts(
    private val measurer: TextMeasurer,
    private val density: Density,
    private val family: FontFamily,
    private val colors: SiddurPaper,
    private val reference: Float,
    private val background: TextMeasurer? = null,
) {
    private val pages = LruCache<Pair<Int, Float>, Laid>(16)

    fun layout(page: SiddurPage, width: Float): Laid {
        val key = page.number to width
        return pages.get(key) ?: PageComposer(measurer, density, family, colors, width, reference)
            .page(page).also { pages.put(key, it) }
    }

    /**
     * Lays out pages ahead of the reader on a background thread, with its own measurer, so a fast scroll
     * finds them ready instead of measuring hundreds of words in the middle of a frame.
     */
    fun prefetch(page: SiddurPage, width: Float) {
        val key = page.number to width
        if (background == null || pages.get(key) != null) return
        pages.put(key, PageComposer(background, density, family, colors, width, reference).page(page))
    }
}

@Composable
internal fun rememberSiddurPageLayouts(reference: Float, family: FontFamily, colors: SiddurPaper): SiddurPageLayouts {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 384)
    val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    return remember(measurer, density, family, colors, reference, resolver) {
        SiddurPageLayouts(measurer, density, family, colors, reference,
            TextMeasurer(resolver, density, androidx.compose.ui.unit.LayoutDirection.Rtl, cacheSize = 0))
    }
}

@Composable
internal fun SiddurPageView(page: SiddurPage, layouts: SiddurPageLayouts, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val laid = remember(page, widthPx, layouts) {
            layouts.layout(page, widthPx)
        }
        Canvas(Modifier.fillMaxWidth().height(with(density) { laid.height.toDp() }).testTag("siddur_page_${page.number}")) {
            for (op in laid.ops) when (op) {
                is TextOp -> drawText(op.layout, color = op.color, topLeft = Offset(op.x, op.y))
                is LineOp -> drawLine(op.color, Offset(op.x0, op.y0), Offset(op.x1, op.y1), op.stroke)
            }
        }
    }
}
