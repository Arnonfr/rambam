package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ReaderDisplayStudy
import com.example.data.local.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GlobalReaderPreferencesTest {
    @Test fun sharedDisplayIsDefaultAndPerStudyEditsSurviveReturningToSharedMode() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = UserPreferencesRepository(context)
        val initial = repository.userPreferencesFlow.first()
        assertTrue(initial.sharedReaderDisplay)
        val tanya = ReaderDisplayStudy.TANYA
        val chumash = ReaderDisplayStudy.CHUMASH
        try {
            repository.updateTanyaBookView(true)
            repository.updateFontFamily("sans", tanya)
            assertEquals("sans", repository.userPreferencesFlow.first().forReader(chumash).fontFamily)

            repository.updateSharedReaderDisplay(false)
            repository.updateFontFamily("serif", tanya)
            repository.updateFontSize(24f, tanya)
            repository.updateReaderTheme("sepia", tanya)
            repository.updateTorahTextMode("teamim", chumash)
            val scoped = UserPreferencesRepository(context).userPreferencesFlow.first()
            assertEquals("serif", scoped.forReader(tanya).fontFamily)
            assertEquals(24f, scoped.forReader(tanya).fontSizeSp)
            assertEquals("sepia", scoped.forReader(tanya).readerTheme)
            assertEquals("teamim", scoped.forReader(chumash).torahTextMode)
            assertEquals("sans", scoped.forReader(chumash).fontFamily)
            assertEquals(initial.fontSizeSp, scoped.forReader(chumash).fontSizeSp)
            assertTrue(scoped.forReader(tanya).tanyaBookView)

            repository.updateSharedReaderDisplay(true)
            assertEquals("sans", repository.userPreferencesFlow.first().forReader(tanya).fontFamily)
            repository.updateSharedReaderDisplay(false)
            assertEquals("serif", repository.userPreferencesFlow.first().forReader(tanya).fontFamily)
        } finally {
            repository.updateSharedReaderDisplay(initial.sharedReaderDisplay)
            repository.updateFontFamily(initial.fontFamily)
            repository.updateTanyaBookView(initial.tanyaBookView)
        }
    }

    @Test fun tehillimNikudDefaultsOffAndPersistsSeparately() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = UserPreferencesRepository(context)
        val initial = repository.userPreferencesFlow.first()
        assertFalse(initial.tehillimShowNikud)
        try {
            repository.updateTehillimShowNikud(true)
            val updated = UserPreferencesRepository(context).userPreferencesFlow.first()
            assertTrue(updated.tehillimShowNikud)
            assertEquals(initial.showNikud, updated.showNikud)
            assertEquals(initial.torahTextMode, updated.torahTextMode)
            repository.updateTehillimShowNikud(false)
            assertFalse(repository.userPreferencesFlow.first().tehillimShowNikud)
        } finally {
            repository.updateTehillimShowNikud(initial.tehillimShowNikud)
        }
    }

    @Test fun readerChangesPersistGloballyAsAbsoluteValuesWithoutChangingTanyaPrintMode() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = UserPreferencesRepository(context)
        val original = repository.userPreferencesFlow.first()
        try {
        repository.updateTanyaBookView(true)
        repository.updateFontSize(32f)
        repository.updateFontSize(21f)
        repository.updateLineSpacing(1.8f)
        repository.updateLetterSpacing(.08f)
        repository.updateFontFamily("sans")
        repository.updateReaderTheme("sepia")
        repository.updateShowNikud(false)
        val prefs = UserPreferencesRepository(context).userPreferencesFlow.first()
        assertEquals(21f, prefs.fontSizeSp)
        assertEquals(1.8f, prefs.lineSpacingMultiplier)
        assertEquals(.08f, prefs.letterSpacingEm)
        assertEquals("sans", prefs.fontFamily)
        assertEquals("sepia", prefs.readerTheme)
        assertFalse(prefs.showNikud)
        assertTrue(prefs.tanyaBookView)
        } finally {
            repository.updateFontSize(original.fontSizeSp)
            repository.updateLineSpacing(original.lineSpacingMultiplier)
            repository.updateLetterSpacing(original.letterSpacingEm)
            repository.updateFontFamily(original.fontFamily)
            repository.updateReaderTheme(original.readerTheme)
            repository.updateShowNikud(original.showNikud)
            repository.updateTanyaBookView(original.tanyaBookView)
        }
    }
}
