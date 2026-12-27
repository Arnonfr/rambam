@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.ui.screens

import com.example.data.local.CompletionText
import com.example.data.local.SavedStudyCompletion
import com.example.domain.content.CompletionReaderRow
import com.example.ui.components.ManualStudyCompletionControls
import com.example.ui.components.ReaderAutoScrollButton
import com.example.ui.components.rememberManualStudyCompletionState

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.local.UserPreferences
import com.example.domain.tehillim.DailyTehillimLesson
import com.example.domain.tehillim.TehillimChapter
import com.example.ui.components.FloatingReaderBar
import com.example.ui.components.CompactReaderHeader
import com.example.ui.components.EndOfLessonPullIndicator
import com.example.ui.components.ReaderTypographySheet
import com.example.ui.components.StudyTextBlock
import com.example.ui.components.TehillimScopeToggle
import com.example.ui.components.endOfLessonPull
import com.example.ui.components.rememberReaderViewportState
import com.example.ui.components.rememberReaderStop
import com.example.ui.components.RecordReadingStart
import com.example.ui.components.StoppedHereBadge
import com.example.ui.components.rememberEndOfLessonPullState
import com.example.ui.theme.*
import com.example.ui.util.HebrewTextNormalizer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

enum class TehillimTab {
    DAILY,
    ELUL
}

sealed interface TehillimUiRow {
    val key: String

    data class ChapterHeader(
        val chapter: TehillimChapter
    ) : TehillimUiRow {
        override val key: String = "hdr_${chapter.chapterNumber}"
    }

    data class VerseRow(
        val chapter: TehillimChapter,
        val verse: com.example.domain.tehillim.TehillimVerse,
        val indexInChapter: Int,
        val totalInChapter: Int
    ) : TehillimUiRow {
        override val key: String = "ch_${chapter.chapterNumber}_v_${verse.verseNumber}"
    }
}

@Composable
fun TehillimReaderScreen(
    onSaveCompletion: (SavedStudyCompletion) -> Unit = {},
    onOpenPersonalPsalms: (() -> Unit)? = null,
    lesson: DailyTehillimLesson?,
    isLoading: Boolean,
    onBack: () -> Unit,
    onCompleted: () -> Unit = {},
    preferences: UserPreferences,
    onFontSizeChange: (Float) -> Unit = {},
    onLineSpacingChange: (Float) -> Unit = {},
    onFontFamilyChange: (String) -> Unit = {},
    onNikudToggle: (Boolean) -> Unit = {},
    onThemeChange: (String) -> Unit = {},
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    hebrewDateText: String = "",
    onNextDay: (() -> Unit)? = null,
    onPrevDay: (() -> Unit)? = null,
    onOpenDatePicker: () -> Unit = {},
    onSavePosition: (com.example.domain.tehillim.TehillimVerse, TehillimChapter) -> Unit = { _, _ -> },
    savedPosition: com.example.data.local.ReadingPositionEntity? = null,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val readerPreferences = preferences.copy(showNikud = preferences.tehillimShowNikud)
    var activeTab by remember { mutableStateOf(TehillimTab.DAILY) }
    var showTypographySheet by remember { mutableStateOf(false) }
    val resumePosition = remember(lesson?.dayOfMonth) { savedPosition }

    // Keep screen on during study
    val context = LocalContext.current
    DisposableEffect(preferences.keepScreenOn) {
        val window = (context as? Activity)?.window
        if (preferences.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    if (isLoading || lesson == null) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
        androidx.compose.foundation.LocalOverscrollConfiguration provides null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        when (preferences.readerTheme) {
                            "dark", "oled" -> Color(0xFF121214)
                            "sepia" -> Color(0xFFF4ECD8)
                            else -> MaterialTheme.colorScheme.background
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = when (preferences.readerTheme) {
                        "dark", "oled" -> GoldAccent
                        "sepia" -> Color(0xFF8C6D4F)
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
            }
        }
        return
    }

    // Content List for the active tab
    val activeChapters = if (activeTab == TehillimTab.DAILY) {
        lesson.chapters
    } else {
        lesson.elulChapters
    }

    // Flatten chapters and verses into UI rows
    val flatRows = remember(activeChapters) {
        val rows = mutableListOf<TehillimUiRow>()
        activeChapters.forEach { chapter ->
            rows.add(TehillimUiRow.ChapterHeader(chapter))
            val totalVerses = chapter.verses.size
            chapter.verses.forEachIndexed { idx, verse ->
                rows.add(
                    TehillimUiRow.VerseRow(
                        chapter = chapter,
                        verse = verse,
                        indexInChapter = idx,
                        totalInChapter = totalVerses
                    )
                )
            }
        }
        rows
    }
    val introCount = 1 + if (activeTab == TehillimTab.ELUL && lesson.elulDaysDescription != null) 1 else 0
    val fallbackIndex = flatRows.indexOfFirst { row -> row is TehillimUiRow.VerseRow &&
        row.chapter.chapterNumber == resumePosition?.chapterNumber &&
        row.verse.verseNumber == ((resumePosition?.halachaIndex ?: -1) + 1) }
    val listState = rememberReaderViewportState("tehillim_${activeTab.name}", lesson.date.toString(),
        listOf("tehillim_intro_card") + (if (introCount > 1) listOf("tehillim_elul_desc") else emptyList()) + flatRows.map { it.key },
        if (activeTab == TehillimTab.DAILY && fallbackIndex >= 0) fallbackIndex + introCount else 0)
    val stopKey = if (activeTab != TehillimTab.DAILY) null else rememberReaderStop("tehillim", lesson.date, "tehillim_${activeTab.name}",
        flatRows.map { it.key }, flatRows.filterIsInstance<TehillimUiRow.VerseRow>().map { it.key }, fallbackIndex)
    if (activeTab == TehillimTab.DAILY) RecordReadingStart(listState, "tehillim", lesson.date, flatRows.isNotEmpty())
    val completionPullState = rememberEndOfLessonPullState(
        key = lesson.date to activeTab,
        canScrollForward = { listState.canScrollForward },
        onCompleted = onCompleted,
        onExitAfterCompletion = onBack
    )

    // Identify current active chapter and verse from scroll index
    fun getActiveVerseInfo(visibleListIndex: Int): Pair<TehillimUiRow.VerseRow?, TehillimUiRow.ChapterHeader?> {
        val visibleIndex = (visibleListIndex - introCount).coerceAtLeast(0)
        val direct = flatRows.getOrNull(visibleIndex)
        if (direct is TehillimUiRow.VerseRow) return Pair(direct, null)
        if (direct is TehillimUiRow.ChapterHeader) return Pair(null, direct)

        // Preceding lookup
        for (i in visibleIndex downTo 0) {
            val r = flatRows.getOrNull(i)
            if (r is TehillimUiRow.VerseRow) return Pair(r, null)
            if (r is TehillimUiRow.ChapterHeader) return Pair(null, r)
        }
        return Pair(null, null)
    }

    // Dynamic Text indicator for the bottom bar, formatted as "תהילים · פרק א׳ · פסוק ב׳"
    val currentVerseText = remember(flatRows, activeTab) {
        derivedStateOf {
            val (activeVerse, activeHeader) = getActiveVerseInfo(listState.firstVisibleItemIndex)
            val prefix = if (activeTab == TehillimTab.ELUL) "אלול" else "תהילים"
            if (activeVerse != null) {
                val chName = activeVerse.chapter.chapterHebrew
                val verseNum = activeVerse.verse.verseHebrew
                "$prefix · $chName · $verseNum"
            } else if (activeHeader != null) {
                "$prefix · ${activeHeader.chapter.chapterHebrew}"
            } else {
                if (activeTab == TehillimTab.ELUL) "פרקי אלול/תשרי" else "ספר התהילים"
            }
        }
    }

    // Scroll progress along the active chapters list (0.0 to 1.0)
    val scrollProgress by remember(flatRows) {
        derivedStateOf {
            if (flatRows.size <= 1) 0f
            else {
                val progress = listState.firstVisibleItemIndex.toFloat() / (flatRows.size - 1).toFloat()
                progress.coerceIn(0f, 1f)
            }
        }
    }

    val manualCompletion = rememberManualStudyCompletionState(lesson.date to activeTab)
    val completionRows = remember(flatRows, activeTab) { flatRows.mapIndexedNotNull { index, row ->
        (row as? TehillimUiRow.VerseRow)?.let { CompletionReaderRow(index + 1 +
            (if (activeTab == TehillimTab.ELUL && lesson.elulDaysDescription != null) 1 else 0), CompletionText(
            it.key, "${it.chapter.chapterHebrew} · פסוק ${it.verse.verseHebrew}",
            it.verse.textWithTeamim, it.verse.textPlainNikud)) }
    } }

    val hasScrolledToSavedPosition = flatRows.isNotEmpty()

    LaunchedEffect(listState, flatRows, hasScrolledToSavedPosition, activeTab) {
        if (!hasScrolledToSavedPosition || activeTab != TehillimTab.DAILY) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .collectLatest { visibleIndex ->
                delay(250)
                getActiveVerseInfo(visibleIndex).first?.let { activeVerse ->
                    onSavePosition(activeVerse.verse, activeVerse.chapter)
                }
            }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, flatRows, hasScrolledToSavedPosition, activeTab) {
        fun saveVisibleRow() {
            if (!hasScrolledToSavedPosition || activeTab != TehillimTab.DAILY) return
            getActiveVerseInfo(listState.firstVisibleItemIndex).first?.let { activeVerse ->
                onSavePosition(activeVerse.verse, activeVerse.chapter)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                saveVisibleRow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            saveVisibleRow()
        }
    }

    val activeFontFamily = FontStyleOption.fromId(preferences.fontFamily).fontFamily

    // Background color based on chosen theme preference
    val backgroundColor = when (preferences.readerTheme) {
        "dark", "oled" -> Color(0xFF121214)
        "sepia" -> Color(0xFFF5EEDA)
        else -> MaterialTheme.colorScheme.background
    }

    val textColor = when (preferences.readerTheme) {
        "dark", "oled" -> Color(0xFFE2E2E6)
        "sepia" -> Color(0xFF3C3020)
        else -> MaterialTheme.colorScheme.onBackground
    }

    val themeSurfaceColor = when (preferences.readerTheme) {
        "dark", "oled" -> Color(0xFF1E222A)
        "sepia" -> Color(0xFF4A3828)
        else -> DeepNavy
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
        androidx.compose.foundation.LocalOverscrollConfiguration provides null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .endOfLessonPull(completionPullState)
                    .padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 64.dp, bottom = 220.dp)
            ) {
                // Header card explaining the standard day of the month portion
                // Retain the zero-height slot so existing saved paragraph indices stay valid.
                item(key = "tehillim_intro_card") { }

                // If on Elul/Tishrei tab, render the beautiful contextual banner
                if (activeTab == TehillimTab.ELUL && lesson.elulDaysDescription != null) {
                    item(key = "tehillim_elul_desc") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = when (preferences.readerTheme) {
                                "dark", "oled" -> Color(0xFF23252E)
                                "sepia" -> Color(0xFFEADFCA)
                                else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            },
                            border = BorderStroke(
                                1.dp,
                                when (preferences.readerTheme) {
                                    "dark", "oled" -> Color(0xFF333742)
                                    "sepia" -> Color(0xFFD6C8B0)
                                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stars,
                                    contentDescription = null,
                                    tint = GoldAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = lesson.elulDaysDescription,
                                    fontSize = 13.sp,
                                    color = when (preferences.readerTheme) {
                                        "dark", "oled" -> Color(0xFFE2E2E6)
                                        "sepia" -> Color(0xFF534230)
                                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    lineHeight = 19.sp,
                                    textAlign = TextAlign.Start,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                        }
                    }
                }

                // Render the flat chapters and verses list
                itemsIndexed(
                    items = flatRows,
                    key = { _, row -> row.key }
                ) { _, row ->
                    when (row) {
                        is TehillimUiRow.ChapterHeader -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 32.dp, bottom = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = row.chapter.chapterHebrew,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when (preferences.readerTheme) {
                                        "dark", "oled" -> GoldAccent
                                        "sepia" -> Color(0xFF8C6D4F)
                                        else -> PurplePrimary
                                    },
                                    fontFamily = activeFontFamily,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(
                                    modifier = Modifier.width(40.dp),
                                    thickness = 1.5.dp,
                                    color = GoldAccent.copy(alpha = 0.8f)
                                )
                            }
                        }

                        is TehillimUiRow.VerseRow -> {
                            StudyTextBlock(
                                indexLetter = row.verse.verseHebrew,
                                textWithNikud = row.verse.textPlainNikud,
                                textPlain = HebrewTextNormalizer.stripMarks(row.verse.textPlainNikud),
                                preferences = readerPreferences,
                                fontFamily = activeFontFamily,
                                textColor = textColor,
                                fontSizeSp = preferences.fontSizeSp,
                                isReadingAnchor = row.key == stopKey,
                                anchorColor = Color(0xFF9FDEEF),
                                modifier = Modifier.padding(bottom = 18.dp),
                                testTag = "tehillim_verse_${row.chapter.chapterNumber}_${row.verse.verseNumber}"
                            )
                        }
                    }
                }
            }

            CompactReaderHeader(
                title = "תהילים",
                location = currentVerseText.value,
                accentColor = Color(0xFF9FDEEF),
                scrollProgress = scrollProgress,
                readerTheme = preferences.readerTheme,
                autoScroll = { ReaderAutoScrollButton(manualCompletion.autoScroll, listState, preferences.readerTheme) },
                modifier = Modifier.align(Alignment.TopCenter),
                trailingAction = {
                    onOpenPersonalPsalms?.let { TehillimScopeToggle(personal = false, preferences.readerTheme, it) }
                }
            )

            StoppedHereBadge(listState, if (stopKey == null) -1 else flatRows.indexOfFirst { it.key == stopKey } + introCount, Color(0xFF9FDEEF), Modifier.align(Alignment.TopStart))

            ManualStudyCompletionControls(manualCompletion, listState, completionRows,
                track = "tehillim", studyDate = lesson.date, dateLabel = hebrewDateText,
                title = if (activeTab == TehillimTab.ELUL) "תהילים · תוספת אלול" else "תהילים",
                onSave = onSaveCompletion)

            EndOfLessonPullIndicator(
                state = completionPullState,
                accentColor = Color(0xFF9FDEEF),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp)
            )

            // Unified bottom bar container
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Compact Segment Switcher for "יומי" / "ג״פ אלול"
                if (lesson.elulChapters.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = themeSurfaceColor.copy(alpha = 0.95f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                        modifier = Modifier.padding(bottom = 4.dp).shadow(4.dp, RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(2.dp)
                        ) {
                            // Tab 1: Daily ("יומי")
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (activeTab == TehillimTab.DAILY) Color.White.copy(alpha = 0.15f)
                                        else Color.Transparent
                                    )
                                    .clickable { activeTab = TehillimTab.DAILY }
                                    .padding(vertical = 5.dp, horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "יומי",
                                    fontSize = 11.sp,
                                    fontWeight = if (activeTab == TehillimTab.DAILY) FontWeight.Bold else FontWeight.Medium,
                                    color = if (activeTab == TehillimTab.DAILY) GoldAccent else Color.White.copy(alpha = 0.8f)
                                )
                            }

                            // Tab 2: Elul ("ג״פ אלול")
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (activeTab == TehillimTab.ELUL) Color.White.copy(alpha = 0.15f)
                                        else Color.Transparent
                                    )
                                    .clickable { activeTab = TehillimTab.ELUL }
                                    .padding(vertical = 5.dp, horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "ג״פ אלול",
                                    fontSize = 11.sp,
                                    fontWeight = if (activeTab == TehillimTab.ELUL) FontWeight.Bold else FontWeight.Medium,
                                    color = if (activeTab == TehillimTab.ELUL) GoldAccent else Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }

                val displayDate = if (hebrewDateText.isNotBlank()) hebrewDateText else "תהלים"
                FloatingReaderBar(
                    currentHalachaText = "",
                    hebrewDateText = displayDate,
                    studyDate = lesson.date,
                    scrollProgress = scrollProgress,
                    onBack = onBack,
                    onOpenDatePicker = onOpenDatePicker,
                    onTypographyClick = { showTypographySheet = true },
                    readerTheme = preferences.readerTheme,
                    onNextDay = onNextDay,
                    autoScroll = manualCompletion.autoScroll,
                    onPrevDay = onPrevDay
                )
            }
        }

        if (showTypographySheet) {
            ReaderTypographySheet(
                preferences = readerPreferences,
                fontSizeSp = preferences.fontSizeSp,
                onDismiss = { showTypographySheet = false },
                onFontSizeChange = onFontSizeChange,
                onLineSpacingChange = onLineSpacingChange,
                onFontFamilyChange = onFontFamilyChange,
                onNikudToggle = onNikudToggle,
                onThemeChange = onThemeChange,
                onKeepScreenOnChange = onKeepScreenOnChange,
                nikudOnly = true
            )
        }
    }
}
