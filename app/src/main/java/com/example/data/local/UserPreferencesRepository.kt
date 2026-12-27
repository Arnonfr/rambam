package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

private const val PRAYERS_BADGE_VISIT_LIMIT = 3

enum class ReaderDisplayStudy(val key: String) {
    RAMBAM_ONE("rambam_one"), RAMBAM_THREE("rambam_three"), CHUMASH("chumash"),
    SHNAYIM_MIKRA("shnayim_mikra"), TEHILLIM("tehillim"), TANYA("tanya"),
    HAYOM_YOM("hayom_yom"), MITZVOT("mitzvot"), PRAYERS("prayers")
}

data class ReaderDisplayOverrides(
    val fontSizeSp: Float? = null,
    val letterSpacingEm: Float? = null,
    val lineSpacingMultiplier: Float? = null,
    val fontFamily: String? = null,
    val showNikud: Boolean? = null,
    val tehillimShowNikud: Boolean? = null,
    val readerTheme: String? = null,
    val keepScreenOn: Boolean? = null,
    val torahTextMode: String? = null,
)

data class UserPreferences(
    val selectedTrack: String = "one", // "one" or "three"
    val dayBoundary: String = "midnight", // "midnight" or "sunset"
    val selectedCity: String = "ירושלים",
    val fontSizeSp: Float = 20f,
    val lineSpacingMultiplier: Float = 1.65f,
    val letterSpacingEm: Float = 0f,
    val fontFamily: String = "bonanova", // "bonanova", "sans", "serif", "libertinus"
    val showNikud: Boolean = true,
    val tehillimShowNikud: Boolean = false,
    val readerTheme: String = "light", // "light", "sepia", "dark"
    val lastOpenedChapterId: String? = null,
    val keepScreenOn: Boolean = true,
    val visibleStudies: Set<String> = setOf("rambam_one", "mitzvot", "chumash", "tehillim", "tanya"),
    val torahTextMode: String = "nikud", // "teamim", "nikud", "plain" (Chumash and שניים מקרא)
    val shnayimMikraScope: String = "day", // "day": today's aliya, "week": the whole parasha
    val completedAliyot: Set<String> = emptySet(),
    val tanyaBookView: Boolean = true,
    val tanyaBookShowNikud: Boolean = false,
    val sharedReaderDisplay: Boolean = true,
    val readerDisplayOverrides: Map<ReaderDisplayStudy, ReaderDisplayOverrides> = emptyMap(),
    val showStudyCompletions: Boolean = false,
) {
    fun forReader(study: ReaderDisplayStudy?): UserPreferences {
        if (sharedReaderDisplay || study == null) return this
        val overrides = readerDisplayOverrides[study] ?: return this
        return copy(
            fontSizeSp = overrides.fontSizeSp ?: fontSizeSp,
            letterSpacingEm = overrides.letterSpacingEm ?: letterSpacingEm,
            lineSpacingMultiplier = overrides.lineSpacingMultiplier ?: lineSpacingMultiplier,
            fontFamily = overrides.fontFamily ?: fontFamily,
            showNikud = overrides.showNikud ?: showNikud,
            tehillimShowNikud = overrides.tehillimShowNikud ?: tehillimShowNikud,
            readerTheme = overrides.readerTheme ?: readerTheme,
            keepScreenOn = overrides.keepScreenOn ?: keepScreenOn,
            torahTextMode = overrides.torahTextMode ?: torahTextMode,
        )
    }
}

class UserPreferencesRepository(private val context: Context) {

    private object PreferencesKeys {
        val SELECTED_TRACK = stringPreferencesKey("selected_track")
        val DAY_BOUNDARY = stringPreferencesKey("day_boundary")
        val SELECTED_CITY = stringPreferencesKey("selected_city")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LETTER_SPACING = floatPreferencesKey("letter_spacing_em")
        val LINE_SPACING = floatPreferencesKey("line_spacing_multiplier")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val SHOW_NIKUD = booleanPreferencesKey("show_nikud")
        val TEHILLIM_SHOW_NIKUD = booleanPreferencesKey("tehillim_show_nikud")
        val READER_THEME = stringPreferencesKey("reader_theme")
        val LAST_OPENED_CHAPTER_ID = stringPreferencesKey("last_opened_chapter_id")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val SHOW_STUDY_COMPLETIONS = booleanPreferencesKey("show_study_completions")
        val VISIBLE_STUDIES = stringSetPreferencesKey("visible_studies")
        val VISIBLE_STUDIES_V2_MIGRATED = booleanPreferencesKey("visible_studies_v2_migrated")
        val CHUMASH_FONT_SIZE = floatPreferencesKey("chumash_font_size")
        val CHUMASH_SHOW_TEAMIM = booleanPreferencesKey("chumash_show_teamim")
        val TORAH_TEXT_MODE = stringPreferencesKey("torah_text_mode")
        val SHNAYIM_MIKRA_SCOPE = stringPreferencesKey("shnayim_mikra_scope")
        val COMPLETED_ALIYOT = stringSetPreferencesKey("completed_aliyot")
        val TANYA_BOOK_VIEW = booleanPreferencesKey("tanya_book_view")
        val TANYA_BOOK_NIKUD = booleanPreferencesKey("tanya_book_nikud")
        val SHARED_READER_DISPLAY = booleanPreferencesKey("shared_reader_display")
        val PRAYERS_TAB_VISITS = intPreferencesKey("prayers_tab_visits")
    }

    val userPreferencesFlow: Flow<UserPreferences> = context.dataStore.data
        .map { preferences ->
            UserPreferences(
                showStudyCompletions = preferences[PreferencesKeys.SHOW_STUDY_COMPLETIONS] ?: false,
                selectedTrack = preferences[PreferencesKeys.SELECTED_TRACK] ?: "one",
                dayBoundary = preferences[PreferencesKeys.DAY_BOUNDARY] ?: "midnight",
                selectedCity = preferences[PreferencesKeys.SELECTED_CITY] ?: "ירושלים",
                fontSizeSp = preferences[PreferencesKeys.FONT_SIZE_SP] ?: preferences[PreferencesKeys.CHUMASH_FONT_SIZE] ?: 20f,
                letterSpacingEm = preferences[PreferencesKeys.LETTER_SPACING] ?: 0f,
                lineSpacingMultiplier = preferences[PreferencesKeys.LINE_SPACING] ?: 1.65f,
                fontFamily = preferences[PreferencesKeys.FONT_FAMILY] ?: "bonanova",
                showNikud = preferences[PreferencesKeys.SHOW_NIKUD] ?: true,
                tehillimShowNikud = preferences[PreferencesKeys.TEHILLIM_SHOW_NIKUD] ?: false,
                readerTheme = preferences[PreferencesKeys.READER_THEME] ?: "light",
                lastOpenedChapterId = preferences[PreferencesKeys.LAST_OPENED_CHAPTER_ID],
                keepScreenOn = preferences[PreferencesKeys.KEEP_SCREEN_ON] ?: true,
                visibleStudies = (preferences[PreferencesKeys.VISIBLE_STUDIES]
                    ?: setOf("rambam", "mitzvot", "chumash", "tehillim", "tanya")).let { studies ->
                    if ("rambam" in studies) studies - "rambam" +
                        "rambam_${preferences[PreferencesKeys.SELECTED_TRACK] ?: "one"}" else studies
                },
                // Before the three-way choice, the Chumash had only a cantillation switch.
                torahTextMode = preferences[PreferencesKeys.TORAH_TEXT_MODE]
                    ?: if (preferences[PreferencesKeys.CHUMASH_SHOW_TEAMIM] == true) "teamim" else "nikud",
                shnayimMikraScope = preferences[PreferencesKeys.SHNAYIM_MIKRA_SCOPE] ?: "day",
                completedAliyot = preferences[PreferencesKeys.COMPLETED_ALIYOT] ?: emptySet(),
                tanyaBookView = preferences[PreferencesKeys.TANYA_BOOK_VIEW] ?: true,
                tanyaBookShowNikud = preferences[PreferencesKeys.TANYA_BOOK_NIKUD] ?: false,
                sharedReaderDisplay = preferences[PreferencesKeys.SHARED_READER_DISPLAY] ?: true,
                readerDisplayOverrides = ReaderDisplayStudy.entries.associateWith { study ->
                    ReaderDisplayOverrides(
                        fontSizeSp = preferences[floatPreferencesKey(study.displayKey(PreferencesKeys.FONT_SIZE_SP))],
                        letterSpacingEm = preferences[floatPreferencesKey(study.displayKey(PreferencesKeys.LETTER_SPACING))],
                        lineSpacingMultiplier = preferences[floatPreferencesKey(study.displayKey(PreferencesKeys.LINE_SPACING))],
                        fontFamily = preferences[stringPreferencesKey(study.displayKey(PreferencesKeys.FONT_FAMILY))],
                        showNikud = preferences[booleanPreferencesKey(study.displayKey(PreferencesKeys.SHOW_NIKUD))],
                        tehillimShowNikud = preferences[booleanPreferencesKey(study.displayKey(PreferencesKeys.TEHILLIM_SHOW_NIKUD))],
                        readerTheme = preferences[stringPreferencesKey(study.displayKey(PreferencesKeys.READER_THEME))],
                        keepScreenOn = preferences[booleanPreferencesKey(study.displayKey(PreferencesKeys.KEEP_SCREEN_ON))],
                        torahTextMode = preferences[stringPreferencesKey(study.displayKey(PreferencesKeys.TORAH_TEXT_MODE))],
                    )
                },
            )
        }.distinctUntilChanged()

    val showNewPrayersBadge: Flow<Boolean> = context.dataStore.data
        .map { (it[PreferencesKeys.PRAYERS_TAB_VISITS] ?: 0) < PRAYERS_BADGE_VISIT_LIMIT }
        .distinctUntilChanged()

    suspend fun recordPrayersTabVisit() {
        context.dataStore.edit { preferences ->
            val visits = preferences[PreferencesKeys.PRAYERS_TAB_VISITS] ?: 0
            if (visits < PRAYERS_BADGE_VISIT_LIMIT) preferences[PreferencesKeys.PRAYERS_TAB_VISITS] = visits + 1
        }
    }

    suspend fun updateTrack(track: String) {
        context.dataStore.edit { it[PreferencesKeys.SELECTED_TRACK] = track }
    }

    suspend fun updateTanyaBookView(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.TANYA_BOOK_VIEW] = enabled }
    }

    suspend fun updateTanyaBookNikud(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.TANYA_BOOK_NIKUD] = enabled }
    }

    suspend fun updateDayBoundary(boundary: String) {
        context.dataStore.edit { it[PreferencesKeys.DAY_BOUNDARY] = boundary }
    }

    suspend fun updateCity(city: String) {
        context.dataStore.edit { it[PreferencesKeys.SELECTED_CITY] = city }
    }

    suspend fun updateSharedReaderDisplay(shared: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.SHARED_READER_DISPLAY] = shared }
    }

    private fun ReaderDisplayStudy.displayKey(key: Preferences.Key<*>) = "reader_display_${this.key}_${key.name}"

    private suspend fun <T> updateDisplayPreference(
        key: Preferences.Key<T>,
        scopedKey: (String) -> Preferences.Key<T>,
        value: T,
        study: ReaderDisplayStudy?,
    ) {
        context.dataStore.edit { preferences ->
            val useShared = preferences[PreferencesKeys.SHARED_READER_DISPLAY] ?: true
            val target = if (study != null && !useShared) scopedKey(study.displayKey(key)) else key
            preferences[target] = value
        }
    }

    suspend fun updateFontSize(sizeSp: Float, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.FONT_SIZE_SP, ::floatPreferencesKey, sizeSp.coerceIn(16f, 32f), study)

    suspend fun updateLetterSpacing(value: Float, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.LETTER_SPACING, ::floatPreferencesKey, value.coerceIn(0f, .12f), study)

    suspend fun updateLineSpacing(multiplier: Float, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.LINE_SPACING, ::floatPreferencesKey, multiplier.coerceIn(1.3f, 2.2f), study)

    suspend fun updateFontFamily(family: String, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.FONT_FAMILY, ::stringPreferencesKey, family, study)

    suspend fun updateShowNikud(show: Boolean, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.SHOW_NIKUD, ::booleanPreferencesKey, show, study)

    suspend fun updateTehillimShowNikud(show: Boolean, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.TEHILLIM_SHOW_NIKUD, ::booleanPreferencesKey, show, study)

    suspend fun updateReaderTheme(theme: String, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.READER_THEME, ::stringPreferencesKey, theme, study)

    suspend fun setLastOpenedChapterId(chapterId: String) {
        context.dataStore.edit { it[PreferencesKeys.LAST_OPENED_CHAPTER_ID] = chapterId }
    }

    suspend fun updateKeepScreenOn(keep: Boolean, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.KEEP_SCREEN_ON, ::booleanPreferencesKey, keep, study)

    suspend fun updateShowStudyCompletions(show: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.SHOW_STUDY_COMPLETIONS] = show }
    }

    suspend fun updateVisibleStudies(studies: Set<String>) {
        context.dataStore.edit { it[PreferencesKeys.VISIBLE_STUDIES] = studies }
    }

    suspend fun ensureStudyListV2Migrated() {
        context.dataStore.edit { preferences ->
            if (preferences[PreferencesKeys.VISIBLE_STUDIES_V2_MIGRATED] != true) {
                val current = preferences[PreferencesKeys.VISIBLE_STUDIES]
                    ?: setOf("rambam", "chumash", "tehillim", "tanya")
                preferences[PreferencesKeys.VISIBLE_STUDIES] = current + "mitzvot"
                preferences[PreferencesKeys.VISIBLE_STUDIES_V2_MIGRATED] = true
            }
        }
    }


    suspend fun updateShnayimMikraScope(scope: String) {
        context.dataStore.edit { it[PreferencesKeys.SHNAYIM_MIKRA_SCOPE] = scope }
    }

    suspend fun updateTorahTextMode(mode: String, study: ReaderDisplayStudy? = null) =
        updateDisplayPreference(PreferencesKeys.TORAH_TEXT_MODE, ::stringPreferencesKey, mode, study)

    suspend fun toggleAliyaCompletion(parasha: String, aliyaIndex: Int) {
        val key = "$parasha-$aliyaIndex"
        context.dataStore.edit { prefs ->
            val current = prefs[PreferencesKeys.COMPLETED_ALIYOT]?.toMutableSet() ?: mutableSetOf()
            if (current.contains(key)) {
                current.remove(key)
            } else {
                current.add(key)
            }
            prefs[PreferencesKeys.COMPLETED_ALIYOT] = current
        }
    }
}
