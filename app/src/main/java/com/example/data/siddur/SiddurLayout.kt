package com.example.data.siddur

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Page-faithful layout of Siddur Tehillat Hashem (schema v2, see assets/siddur_layout.json). */
data class SiddurLabel(val text: String, val after: Boolean)

sealed interface SiddurPrint

data class SiddurBand(
    val kind: String,
    val text: String,
    val size: Float,
    val lines: List<String>?,
    val align: String,
    val lead: Float,
    val anchor: String,
    val words: Map<Int, Pair<String, Float>>,
    val letters: Map<Int, Pair<String, Float>>,
    val labels: Map<Int, List<SiddurLabel>>,
    val lineAlign: Map<Int, String>,
    /** Right-hand indent of a printed line, as a fraction of the column width. */
    val lineIndent: Map<Int, Float> = emptyMap(),
) : SiddurPrint

data class SiddurAna(val size: Float, val lead: Float, val pairs: List<Pair<String, String>>) : SiddurPrint
data class SiddurRule(val double: Boolean) : SiddurPrint
data class SiddurGuide(val text: String) : SiddurPrint
data class SiddurColumn(val label: String, val band: SiddurBand)
data class SiddurColumns(val lead: Float, val balanced: Boolean, val columns: List<SiddurColumn>) : SiddurPrint

data class SiddurFlowOption(val label: String, val text: String)
data class SiddurFlowBlock(
    val kind: String,
    val text: String,
    val anchor: String,
    val continuation: Boolean,
    val condition: String?,
    val options: List<SiddurFlowOption>,
)

data class SiddurPage(
    val number: Int,
    val folioTitle: String,
    val folioLeaf: String,
    val catchword: String,
    val printed: List<SiddurPrint>,
    val blocks: List<SiddurFlowBlock>,
)

data class SiddurBook(val referenceWidth: Float, val edition: String, val pages: List<SiddurPage>) {
    fun page(number: Int) = pages.firstOrNull { it.number == number }
}

/**
 * A weekday service = a page range, optionally cut at section anchors in the continuous-reading mode.
 * [parts] groups the section headings for the table of contents: (part title, first heading of the part).
 */
enum class SiddurService(val id: String, val title: String, val firstPage: Int, val lastPage: Int,
                         val startAnchor: String? = null, val endAnchor: String? = null,
                         val parts: List<Pair<String, String>> = emptyList()) {
    SHACHARIT("siddur_shacharit", "שחרית לחול", 6, 86, parts = listOf(
        "השכמת הבוקר" to "מודה אני", "ברכות השחר" to "ברכות השחר", "ציצית ותפילין" to "ברכת ציצית",
        "תפלת השחר" to "תפלת השחר", "קרבנות" to "אתה הוא יי האלהים", "הודו ופסוקי דזמרה" to "הודו",
        "קריאת שמע וברכותיה" to "ברכו", "שמונה עשרה" to "תפילת העמידה", "תחנון" to "וידוי",
        "קריאת התורה" to "סדר קריאת התורה לחול", "אשרי ובא לציון" to "אשרי", "שיר של יום" to "שיר של יום",
        "סיום התפילה" to "אין כאלהינו", "אחרי התפילה" to "שש זכירות")),
    MINCHA("siddur_mincha", "מנחה לחול", 96, 106, endAnchor = "maariv-weeknights", parts = listOf(
        "אשרי" to "מנחה: אשרי", "שמונה עשרה" to "שמונה עשרה", "תחנון" to "תחנון", "סיום התפילה" to "עלינו")),
    MAARIV("siddur_maariv", "ערבית לחול", 106, 118, startAnchor = "maariv-weeknights", parts = listOf(
        "פתיחה" to "תפלת ערבית לחול", "קריאת שמע וברכותיה" to "ברכו", "שמונה עשרה" to "שמונה עשרה",
        "למוצאי שבת" to "ויהי נעם", "סיום התפילה" to "עלינו"));

    companion object {
        fun byId(id: String?) = entries.firstOrNull { it.id == id }

        /**
         * The prayer whose time it is now, with a short note on until when (Chabad.org zmanim of the selected place).
         * Shacharit until midday, Mincha until sunset, Maariv from sunset until dawn. Without zmanim: by the clock.
         */
        fun upcoming(now: java.time.Instant, day: com.example.domain.zmanim.ZmanimDay?): Pair<SiddurService, String> {
            val zone = day?.zone ?: java.time.ZoneId.systemDefault()
            val local = now.atZone(zone)
            val fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
            fun at(id: com.example.domain.zmanim.ZmanId) = day?.takeIf { it.date == local.toLocalDate() }
                ?.times?.firstOrNull { it.id == id }?.displayedInstant
            val dawn = at(com.example.domain.zmanim.ZmanId.DAWN)
            val noon = at(com.example.domain.zmanim.ZmanId.NOON)
            val sunset = at(com.example.domain.zmanim.ZmanId.SUNSET)
            fun hhmm(i: java.time.Instant) = i.atZone(zone).format(fmt)
            return if (dawn != null && noon != null && sunset != null) when {
                now < dawn -> MAARIV to "עד עלות השחר ${hhmm(dawn)}"
                now < noon -> SHACHARIT to "עד חצות היום ${hhmm(noon)}"
                now < sunset -> MINCHA to "עד השקיעה ${hhmm(sunset)}"
                else -> MAARIV to "מהשקיעה ${hhmm(sunset)}"
            } else when (local.hour) {
                in 4..11 -> SHACHARIT to "תפילת הבוקר"
                in 12..16 -> MINCHA to "תפילת אחר הצהריים"
                else -> MAARIV to "תפילת הערב"
            }
        }
    }
}

object SiddurRepository {
    @Volatile private var cached: SiddurBook? = null

    fun load(context: Context): SiddurBook = cached ?: synchronized(this) {
        // AAPT inflates files ending in .gz and removes the suffix when packaging assets.
        val book = cached
        if (book != null) book else {
            val json = context.assets.open("siddur_layout.json.gzip").use { asset ->
                java.util.zip.GZIPInputStream(asset).bufferedReader().use { JSONObject(it.readText()) }
            }
            parse(json).also { cached = it }
        }
    }

    fun parse(json: JSONObject): SiddurBook {
        val pages = json.getJSONArray("pages").objects().map { p ->
            SiddurPage(
                number = p.getInt("number"),
                folioTitle = p.optString("folioTitle", ""),
                folioLeaf = p.optString("folioLeaf", ""),
                catchword = p.optString("catchword", ""),
                printed = p.optJSONArray("printed").objects().mapNotNull(::printItem),
                blocks = p.optJSONArray("blocks").objects().map { b ->
                    SiddurFlowBlock(
                        kind = b.optString("kind", "prayer"), text = b.optString("text", ""),
                        anchor = b.optString("anchor", ""), continuation = b.optBoolean("continuation", false),
                        condition = b.optString("readingCondition", "").ifBlank { null },
                        options = b.optJSONArray("options").objects().map {
                            SiddurFlowOption(it.optString("label", ""), it.optString("text", ""))
                        })
                })
        }.sortedBy { it.number }
        return SiddurBook(json.optDouble("referenceTextWidth", 330.0).toFloat(),
            json.optJSONObject("printEdition")?.optString("name", "").orEmpty(), pages)
    }

    private fun printItem(o: JSONObject): SiddurPrint? = when (o.optString("kind")) {
        "rule" -> SiddurRule(o.optString("style") == "double")
        "guide" -> SiddurGuide(o.optString("text", ""))
        "ana" -> SiddurAna(o.optDouble("size", 16.0).toFloat(), o.optDouble("lead", 0.14).toFloat(),
            o.optJSONArray("pairs").arrays().map { it.optString(0, "") to it.optString(1, "") })
        "columns" -> SiddurColumns(o.optDouble("lead", 0.3).toFloat(), o.optBoolean("balanceRows", false),
            o.optJSONArray("columns").objects().mapNotNull { c ->
                c.optJSONObject("band")?.let { band(it) }?.let { SiddurColumn(c.optString("label", ""), it) }
            })
        "text", "rubric", "repeated" -> band(o)
        else -> null
    }

    private fun band(o: JSONObject) = SiddurBand(
        kind = o.optString("kind", "text"),
        text = o.optString("text", ""),
        size = o.optDouble("size", 32.0).toFloat(),
        lines = o.optJSONArray("lines")?.let { a -> (0 until a.length()).map { a.getString(it) } },
        align = o.optString("align", "center"),
        lead = o.optDouble("lead", 0.14).toFloat(),
        anchor = o.optString("anchor", ""),
        words = o.optJSONObject("words").entries { a -> a.optString(0, "") to a.optDouble(1, 1.0).toFloat() },
        letters = o.optJSONObject("letters").entries { a -> a.optString(0, "") to a.optDouble(1, 1.0).toFloat() },
        labels = o.optJSONObject("labels")?.let { obj ->
            obj.keys().asSequence().mapNotNull { k ->
                k.toIntOrNull()?.let { i -> i to obj.optJSONArray(k).objects().map {
                    SiddurLabel(it.optString("text", ""), it.optBoolean("after", false)) } }
            }.toMap()
        }.orEmpty(),
        lineAlign = o.optJSONObject("lineAlign")?.let { obj ->
            obj.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to obj.optString(k) } }.toMap()
        }.orEmpty(),
        lineIndent = o.optJSONObject("lineIndent")?.let { obj ->
            obj.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to obj.optDouble(k, 0.0).toFloat() } }.toMap()
        }.orEmpty(),
    )

    private fun <T> JSONObject?.entries(read: (JSONArray) -> T): Map<Int, T> {
        if (this == null) return emptyMap()
        return keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { i -> optJSONArray(k)?.let { i to read(it) } } }.toMap()
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.arrays(): List<JSONArray> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONArray(it) }
}
