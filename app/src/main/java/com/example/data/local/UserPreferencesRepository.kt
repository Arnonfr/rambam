package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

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
    val tanyaBookView: Boolean = false,
    val tanyaBookShowNikud: Boolean = false,
    val siddurBookView: Boolean = false
)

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
        val VISIBLE_STUDIES = stringSetPreferencesKey("visible_studies")
        val VISIBLE_STUDIES_V2_MIGRATED = booleanPreferencesKey("visible_studies_v2_migrated")
        val CHUMASH_FONT_SIZE = floatPreferencesKey("chumash_font_size")
        val CHUMASH_SHOW_TEAMIM = booleanPreferencesKey("chumash_show_teamim")
        val TORAH_TEXT_MODE = stringPreferencesKey("torah_text_mode")
        val SHNAYIM_MIKRA_SCOPE = stringPreferencesKey("shnayim_mikra_scope")
        val COMPLETED_ALIYOT = stringSetPreferencesKey("completed_aliyot")
        val TANYA_BOOK_VIEW = booleanPreferencesKey("tanya_book_view")
        val TANYA_BOOK_NIKUD = booleanPreferencesKey("tanya_book_nikud")
        val SIDDUR_BOOK_VIEW = booleanPreferencesKey("siddur_book_view")
    }

    val userPreferencesFlow: Flow<UserPreferences> = context.dataStore.data
        .map { preferences ->
            UserPreferences(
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
                tanyaBookView = preferences[PreferencesKeys.TANYA_BOOK_VIEW] ?: false,
                tanyaBookShowNikud = preferences[PreferencesKeys.TANYA_BOOK_NIKUD] ?: false,
                siddurBookView = preferences[PreferencesKeys.SIDDUR_BOOK_VIEW] ?: false
            )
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

    suspend fun updateSiddurBookView(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.SIDDUR_BOOK_VIEW] = enabled }
    }

    suspend fun updateDayBoundary(boundary: String) {
        context.dataStore.edit { it[PreferencesKeys.DAY_BOUNDARY] = boundary }
    }

    suspend fun updateCity(city: String) {
        context.dataStore.edit { it[PreferencesKeys.SELECTED_CITY] = city }
    }

    suspend fun updateFontSize(sizeSp: Float) {
        context.dataStore.edit { it[PreferencesKeys.FONT_SIZE_SP] = sizeSp.coerceIn(16f, 32f) }
    }

    suspend fun updateLetterSpacing(value: Float) {
        context.dataStore.edit { it[PreferencesKeys.LETTER_SPACING] = value.coerceIn(0f, .12f) }
    }

    suspend fun updateLineSpacing(multiplier: Float) {
        context.dataStore.edit { it[PreferencesKeys.LINE_SPACING] = multiplier.coerceIn(1.3f, 2.2f) }
    }

    suspend fun updateFontFamily(family: String) {
        context.dataStore.edit { it[PreferencesKeys.FONT_FAMILY] = family }
    }

    suspend fun updateShowNikud(show: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.SHOW_NIKUD] = show }
    }

    suspend fun updateTehillimShowNikud(show: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.TEHILLIM_SHOW_NIKUD] = show }
    }

    suspend fun updateReaderTheme(theme: String) {
        context.dataStore.edit { it[PreferencesKeys.READER_THEME] = theme }
    }

    suspend fun setLastOpenedChapterId(chapterId: String) {
        context.dataStore.edit { it[PreferencesKeys.LAST_OPENED_CHAPTER_ID] = chapterId }
    }

    suspend fun updateKeepScreenOn(keep: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.KEEP_SCREEN_ON] = keep }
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

    suspend fun updateTorahTextMode(mode: String) {
        context.dataStore.edit { it[PreferencesKeys.TORAH_TEXT_MODE] = mode }
    }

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
