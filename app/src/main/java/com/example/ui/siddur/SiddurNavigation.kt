package com.example.ui.siddur

import android.content.Context
import com.example.data.siddur.SiddurFlowBlock
import com.example.data.siddur.SiddurService

internal data class SiddurSection(
    val title: String,
    val anchor: String,
    val page: Int,
    val flowIndex: Int,
)

internal val SiddurService.sectionTitles: Map<String, String>
    get() = when (this) {
        SiddurService.SHACHARIT -> mapOf(
            "morning-blessings" to "ברכות השחר",
            "hodu" to "הודו",
            "baruch-sheamar" to "פסוקי דזמרה",
            "shema-yisrael" to "קריאת שמע",
            "weekday-amidah" to "עמידה",
            "viduy-shacharit" to "תחנון",
            "aleinu-shacharit" to "עלינו לשבח",
        )
        SiddurService.MINCHA -> mapOf(
            "minchah-ashrei" to "אשרי",
            "minchah-amidah" to "עמידה",
            "tachanun-minchah" to "תחנון",
        )
        SiddurService.MAARIV -> mapOf(
            "maariv-weeknights" to "והוא רחום",
            "barchu-maariv" to "ברכו",
            "shema-maariv" to "קריאת שמע",
            "amidah-maariv" to "עמידה",
            "aleinu-maariv" to "עלינו לשבח",
        )
        SiddurService.GRACE -> mapOf(
            "grace-opening" to "לפני ברכת המזון",
            "grace-zimun" to "זימון",
            "grace-hazan" to "ברכת הזן",
            "grace-nodeh" to "ברכת הארץ",
            "grace-rachem" to "בונה ירושלים",
            "grace-hatov" to "הטוב והמטיב",
            "grace-harachaman" to "הרחמן",
        )
    }
internal fun Context.siddurPrefs() = getSharedPreferences("siddur_reader", Context.MODE_PRIVATE)

internal val SiddurService.sectionPreferenceKey: String get() = "section_$id"

/** Off by default: a prayer opens at its beginning. The reader can choose to continue where they stopped. */
internal const val REMEMBER_POSITION_KEY = "remember_position"

internal fun SiddurService.sectionTitle(anchor: String?): String {
    val titles = sectionTitles
    return anchor?.let(titles::get) ?: titles.getValue(defaultSectionAnchor)
}

internal fun siddurSections(
    service: SiddurService,
    blocks: List<Pair<Int, SiddurFlowBlock>>,
): Pair<List<Pair<Int, SiddurFlowBlock>>, List<SiddurSection>> {
    val titles = service.sectionTitles
    val text = mutableListOf<Pair<Int, SiddurFlowBlock>>()
    val sections = mutableListOf<SiddurSection>()
    for ((page, block) in blocks) {
        if (block.kind != "heading") {
            text += page to block
            continue
        }
        val title = titles[block.anchor] ?: continue
        sections += SiddurSection(title, block.anchor, page, text.size)
    }
    return text to sections.filter { it.flowIndex in text.indices }
}

internal val SiddurService.defaultSectionAnchor: String
    get() = when (this) {
        SiddurService.SHACHARIT -> "hodu"
        SiddurService.MINCHA -> "minchah-ashrei"
        SiddurService.MAARIV -> "maariv-weeknights"
        SiddurService.GRACE -> "grace-opening"
    }
