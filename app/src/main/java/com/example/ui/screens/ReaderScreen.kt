@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.ui.screens

import com.example.ui.components.ReaderAudioOverlay

import com.example.data.local.CompletionText
import com.example.data.local.SavedStudyCompletion
import com.example.domain.content.CompletionReaderRow
import com.example.ui.components.ManualStudyCompletionControls
import com.example.ui.components.ReaderAutoScrollButton
import com.example.ui.components.rememberManualStudyCompletionState

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.ChapterEntity
import com.example.data.local.ContentSectionEntity
import com.example.data.local.HalachaEntity
import com.example.data.local.ReadingPositionEntity
import com.example.data.local.UserPreferences
import com.example.domain.schedule.DailyLessonResult
import com.example.domain.RambamDiagrams
import com.example.ui.components.RambamDiagramBlock
import com.example.ui.ReaderChapterData
import com.example.ui.components.FloatingReaderBar
import com.example.ui.components.CompactReaderHeader
import com.example.ui.components.EndOfLessonPullIndicator
import com.example.ui.components.ReaderTypographySheet
import com.example.ui.components.StudyTextBlock
import com.example.ui.components.endOfLessonPull
import com.example.ui.components.rememberReaderViewportState
import com.example.ui.components.rememberReaderStop
import com.example.ui.components.RecordReadingStart
import com.example.ui.components.StoppedHereBadge
import com.example.ui.components.rememberEndOfLessonPullState
import com.example.ui.theme.*
import com.example.ui.util.HebrewNumberFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

sealed interface ReaderUiRow {
    val key: String

    data class ChapterHeader(
        val chapter: ChapterEntity,
        val section: ContentSectionEntity?,
        val chapterIndexInLesson: Int,
        val totalChaptersInLesson: Int
    ) : ReaderUiRow {
        override val key: String = "header_${chapter.id}"
    }

    data class HalachaRow(
        val chapter: ChapterEntity,
        val halacha: HalachaEntity,
        val indexInChapter: Int,
        val totalInChapter: Int,
        val chapterIndexInLesson: Int,
        val totalChaptersInLesson: Int
    ) : ReaderUiRow {
        override val key: String = "halacha_${halacha.id}"
    }

    data class ChapterTransition(
        val completedChapter: ChapterEntity,
        val nextChapter: ChapterEntity,
        val isCompleted: Boolean,
        val chapterIndexInLesson: Int,
        val totalChaptersInLesson: Int
    ) : ReaderUiRow {
        override val key: String = "transition_${completedChapter.id}"
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    audioControls: (@Composable () -> Unit)? = null,
    audioPlaying: Boolean = false,
    audioLoading: Boolean = false,
    onSaveCompletion: (SavedStudyCompletion) -> Unit = {},
    chapter: ChapterEntity,
    section: ContentSectionEntity?,
    halachot: List<HalachaEntity>,
    activeChaptersList: List<ReaderChapterData> = emptyList(),
    savedPosition: ReadingPositionEntity?,
    isCompleted: Boolean,
    preferences: UserPreferences,
    dailyLesson: DailyLessonResult?,
    completedChapterIds: Set<String> = emptySet(),
    onOpenChapter: (String) -> Unit = {},
    onSaveImmediate: (chapterId: String, halachaIndex: Int, scrollOffsetFraction: Float) -> Unit = { _, _, _ -> },
    onBack: () -> Unit,
    onScrollChanged: (chapterId: String, halachaIndex: Int, scrollOffsetFraction: Float) -> Unit,
    onMarkCompleted: (String) -> Unit,
    onNextChapter: () -> Unit,
    onPreviousChapter: () -> Unit,
    onJumpToToday: () -> Unit,
    onOpenDatePicker: () -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onFontFamilyChange: (String) -> Unit,
    onNikudToggle: (Boolean) -> Unit,
    onThemeChange: (String) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onNextDay: (() -> Unit)? = null,
    onPrevDay: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)

    var showTypographySheet by remember { mutableStateOf(false) }
    var showAudio by rememberSaveable(dailyLesson?.studyDate) { mutableStateOf(false) }
    val readerScope = rememberCoroutineScope()
    val resumePosition = remember(chapter.id, dailyLesson?.studyDate) { savedPosition }

    // Keep screen on during study
    val context = LocalContext.current
    val usageAnalytics = remember(context) { com.example.data.analytics.AudioAnalytics.get(context) }
    val usageType = if(preferences.selectedTrack == "three") "rambam_three" else "rambam_one"
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if(audioControls != null) usageAnalytics.available(usageType)
    }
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

    // Build the continuous list of chapters
    val continuousChapters = remember(activeChaptersList, chapter.id, halachot) {
        if (activeChaptersList.isNotEmpty()) {
            activeChaptersList
        } else {
            listOf(
                ReaderChapterData(
                    chapter = chapter,
                    section = section,
                    halachot = halachot,
                    isCompleted = isCompleted
                )
            )
        }
    }

    // Flatten all chapters into continuous UI rows
    val flatRows = remember(continuousChapters, completedChapterIds) {
        val rows = mutableListOf<ReaderUiRow>()
        val totalChapters = continuousChapters.size

        continuousChapters.forEachIndexed { chIdx, chData ->
            // Chapter Title Header
            rows.add(
                ReaderUiRow.ChapterHeader(
                    chapter = chData.chapter,
                    section = chData.section,
                    chapterIndexInLesson = chIdx + 1,
                    totalChaptersInLesson = totalChapters
                )
            )

            // All Halachot in this chapter
            val hCount = chData.halachot.size
            chData.halachot.forEachIndexed { hIdx, hItem ->
                rows.add(
                    ReaderUiRow.HalachaRow(
                        chapter = chData.chapter,
                        halacha = hItem,
                        indexInChapter = hIdx,
                        totalInChapter = hCount,
                        chapterIndexInLesson = chIdx + 1,
                        totalChaptersInLesson = totalChapters
                    )
                )
            }

            // Continuous transition between chapters in a multi-chapter lesson
            if (chIdx < continuousChapters.lastIndex) {
                val nextChData = continuousChapters[chIdx + 1]
                val isDone = completedChapterIds.contains(chData.chapter.id)
                rows.add(
                    ReaderUiRow.ChapterTransition(
                        completedChapter = chData.chapter,
                        nextChapter = nextChData.chapter,
                        isCompleted = isDone,
                        chapterIndexInLesson = chIdx + 1,
                        totalChaptersInLesson = totalChapters
                    )
                )
            }
        }

        rows
    }

    // Find initial row index to scroll to
    val initialListIndex = remember(flatRows) {
        if (resumePosition != null) {
            val halachaTarget = flatRows.indexOfFirst { row ->
                row is ReaderUiRow.HalachaRow &&
                row.chapter.id == resumePosition.chapterId &&
                row.indexInChapter == resumePosition.halachaIndex
            }
            if (halachaTarget >= 0) halachaTarget
            else {
                val chapterHeaderTarget = flatRows.indexOfFirst { row ->
                    row is ReaderUiRow.ChapterHeader && row.chapter.id == resumePosition.chapterId
                }
                if (chapterHeaderTarget >= 0) chapterHeaderTarget else 0
            }
        } else 0
    }

    val initialOffset = remember(flatRows) {
        if (resumePosition != null) {
            (resumePosition.scrollOffsetFraction.coerceIn(0f, 1f) * 300).toInt()
        } else 0
    }

    val listState = rememberReaderViewportState(
        contentId = "rambam_${preferences.selectedTrack}",
        assignmentDate = dailyLesson?.studyDate ?: chapter.id,
        rowKeys = flatRows.map { it.key }, fallbackIndex = initialListIndex, fallbackOffset = initialOffset
    )
    val stopKey = rememberReaderStop(preferences.selectedTrack, dailyLesson?.studyDate.orEmpty(), "rambam_${preferences.selectedTrack}",
        flatRows.map { it.key }, flatRows.filterIsInstance<ReaderUiRow.HalachaRow>().map { it.key },
        if (resumePosition != null) initialListIndex else -1)
    RecordReadingStart(listState, preferences.selectedTrack, dailyLesson?.studyDate.orEmpty(), flatRows.isNotEmpty())
    val completionPullState = rememberEndOfLessonPullState(
        key = dailyLesson?.studyDate ?: chapter.id,
        canScrollForward = { listState.canScrollForward },
        onCompleted = {
            continuousChapters
                .filterNot { completedChapterIds.contains(it.chapter.id) }
                .forEach { onMarkCompleted(it.chapter.id) }
        },
        onExitAfterCompletion = onBack
    )

    val manualCompletion = rememberManualStudyCompletionState(dailyLesson?.studyDate to chapter.id)
    val completionRows = remember(flatRows) { flatRows.mapIndexedNotNull { index, row ->
        (row as? ReaderUiRow.HalachaRow)?.let { CompletionReaderRow(index, CompletionText(
            it.key, "${it.chapter.chapterHebrew} · ${it.halacha.halachaHebrew}",
            it.halacha.textWithNikud, it.halacha.textPlain)) }
    } }

    // Helper to extract active halacha or chapter header from visible row
    fun getActiveHalachaInfo(visibleIndex: Int): Pair<ReaderUiRow.HalachaRow?, ReaderUiRow.ChapterHeader?> {
        val direct = flatRows.getOrNull(visibleIndex)
        if (direct is ReaderUiRow.HalachaRow) return Pair(direct, null)
        if (direct is ReaderUiRow.ChapterHeader) return Pair(null, direct)

        // Find nearest preceding Halacha or Header
        for (i in visibleIndex downTo 0) {
            val r = flatRows.getOrNull(i)
            if (r is ReaderUiRow.HalachaRow) return Pair(r, null)
            if (r is ReaderUiRow.ChapterHeader) return Pair(null, r)
        }
        for (i in visibleIndex until flatRows.size) {
            val r = flatRows.getOrNull(i)
            if (r is ReaderUiRow.HalachaRow) return Pair(r, null)
            if (r is ReaderUiRow.ChapterHeader) return Pair(null, r)
        }
        return Pair(null, null)
    }

    // Scroll tracking: updates position in ViewModel
    LaunchedEffect(listState, flatRows) {
        snapshotFlow {
            Triple(listState.isScrollInProgress, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }.collectLatest { (_, index, offset) ->
            // Save where the scroll settles. Pause and exit save at once, below.
            delay(200)
            val (activeHalacha, activeHeader) = getActiveHalachaInfo(index)
            val fraction = (offset.toFloat() / 300f).coerceIn(0f, 1f)
            if (activeHalacha != null) {
                onScrollChanged(activeHalacha.chapter.id, activeHalacha.indexInChapter, fraction)
            } else if (activeHeader != null) {
                onScrollChanged(activeHeader.chapter.id, 0, fraction)
            }
        }
    }

    // Lifecycle & Exit Safety: Instantly persist reading position on app pause, stop, or dispose
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, flatRows) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val (activeHalacha, activeHeader) = getActiveHalachaInfo(listState.firstVisibleItemIndex)
                val off = (listState.firstVisibleItemScrollOffset.toFloat() / 300f).coerceIn(0f, 1f)
                if (activeHalacha != null) {
                    onSaveImmediate(activeHalacha.chapter.id, activeHalacha.indexInChapter, off)
                } else if (activeHeader != null) {
                    onSaveImmediate(activeHeader.chapter.id, 0, off)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val (activeHalacha, activeHeader) = getActiveHalachaInfo(listState.firstVisibleItemIndex)
            val off = (listState.firstVisibleItemScrollOffset.toFloat() / 300f).coerceIn(0f, 1f)
            if (activeHalacha != null) {
                onSaveImmediate(activeHalacha.chapter.id, activeHalacha.indexInChapter, off)
            } else if (activeHeader != null) {
                onSaveImmediate(activeHeader.chapter.id, 0, off)
            }
        }
    }

    // Indicator text formatted as "פרק כ׳ · הלכה ד׳ מתוך י״ד"
    val currentHalachaText = remember(flatRows) {
        derivedStateOf {
            val (activeHalacha, activeHeader) = getActiveHalachaInfo(listState.firstVisibleItemIndex)
            if (activeHalacha != null) {
                val currentLetter = HebrewNumberFormatter.toHebrewNumeral(activeHalacha.indexInChapter + 1)
                val totalLetter = HebrewNumberFormatter.toHebrewNumeral(activeHalacha.totalInChapter)
                val book = continuousChapters.firstOrNull { it.chapter.id == activeHalacha.chapter.id }?.section?.titleHebrew.orEmpty()
                "$book · ${activeHalacha.chapter.chapterHebrew} · הלכה $currentLetter מתוך $totalLetter"
            } else if (activeHeader != null) {
                "${activeHeader.section?.titleHebrew.orEmpty()} · ${activeHeader.chapter.chapterHebrew} · הלכה א׳"
            } else {
                "טוען..."
            }
        }
    }

    // Scroll progress from 0f to 1f
    val scrollProgress by remember(flatRows) {
        derivedStateOf {
            if (flatRows.size <= 1) 0f
            else {
                val progress = listState.firstVisibleItemIndex.toFloat() / (flatRows.size - 1).toFloat()
                progress.coerceIn(0f, 1f)
            }
        }
    }

    // Hebrew typography font family
    val activeFontFamily = FontStyleOption.fromId(preferences.fontFamily).fontFamily

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
        androidx.compose.foundation.LocalOverscrollConfiguration provides null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Main Text Scroll Column (Continuous, uninterrupted scrolling)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .endOfLessonPull(completionPullState)
                    .padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 64.dp, bottom = 220.dp)
            ) {
                items(
                    items = flatRows,
                    key = { it.key }
                ) { row ->
                    when (row) {
                        is ReaderUiRow.ChapterHeader -> {
                            if (row.chapterIndexInLesson != 1) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = if (row.chapterIndexInLesson == 1) 16.dp else 36.dp, bottom = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (row.section != null) {
                                    Text(
                                        text = row.section.titleHebrew,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                                Text(
                                    text = row.chapter.chapterHebrew,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                if (row.totalChaptersInLesson > 1) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "פרק ${row.chapterIndexInLesson} מתוך ${row.totalChaptersInLesson} בשיעור היומי",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(
                                    modifier = Modifier.width(60.dp),
                                    thickness = 2.dp,
                                    color = GoldAccent
                                )
                            }
                            }
                        }

                        is ReaderUiRow.HalachaRow -> {
                            HalachaBlock(
                                halacha = row.halacha,
                                preferences = preferences,
                                fontFamily = activeFontFamily,
                                isReadingAnchor = row.key == stopKey,
                                modifier = Modifier.padding(bottom = 20.dp)
                            )
                        }

                        is ReaderUiRow.ChapterTransition -> {
                            // Seamless transition banner between chapters
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp)
                                    .testTag("chapter_transition_${row.completedChapter.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = if (row.isCompleted) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                                            contentDescription = null,
                                            tint = if (row.isCompleted) CompletedGreen else PurplePrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "סיום ${row.completedChapter.chapterHebrew}",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (!row.isCompleted) {
                                            Spacer(modifier = Modifier.width(12.dp))
                                            FilledTonalButton(
                                                onClick = { onMarkCompleted(row.completedChapter.id) },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text("סמן כהושלם", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    HorizontalDivider(
                                        modifier = Modifier.fillMaxWidth(0.5f),
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "ממשיכים ברצף ל${row.nextChapter.chapterHebrew}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = PurplePrimary
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = PurplePrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                    }
                }
            }

            CompactReaderHeader(
                title = "רמב״ם",
                location = currentHalachaText.value,
                accentColor = Color(0xFFFF6422),
                scrollProgress = scrollProgress,
                readerTheme = preferences.readerTheme,
                autoScroll = { ReaderAutoScrollButton(manualCompletion.autoScroll, listState, preferences.readerTheme) },
                modifier = Modifier.align(Alignment.TopCenter),
                trailingAction = if(audioControls == null) null else ({
                    com.example.ui.components.ReaderAudioButton(showAudio, audioPlaying, audioLoading,
                        accent = Color(0xFFFFA477), readerTheme = preferences.readerTheme,
                        tag = "rambam_audio_toggle", showLabel = "הצגת ההקראה", hideLabel = "הסתרת ההקראה",
                        onClick = {
                            showAudio = !showAudio
                            if(showAudio) usageAnalytics.panelEvent("audio_panel_open", usageType)
                        })
                })
            )

            if (showAudio && audioControls != null) {
                ReaderAudioOverlay(onClose = { showAudio = false }) { audioControls() }
            }

            StoppedHereBadge(listState, flatRows.indexOfFirst { it.key == stopKey }, Color(0xFFFFA477), Modifier.align(Alignment.TopStart))

            ManualStudyCompletionControls(manualCompletion, listState, completionRows,
                track = preferences.selectedTrack, studyDate = dailyLesson?.studyDate.orEmpty(),
                dateLabel = dailyLesson?.hebrewDate.orEmpty(), title = "רמב״ם", onSave = onSaveCompletion)

            EndOfLessonPullIndicator(
                state = completionPullState,
                accentColor = Color(0xFFFF6422),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp)
            )

            // Floating navigation: date and previous/next day only.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            ) {
                FloatingReaderBar(
                    currentHalachaText = currentHalachaText.value,
                    hebrewDateText = dailyLesson?.hebrewDate ?: "",
                    studyDate = dailyLesson?.studyDate.orEmpty(),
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
                preferences = preferences,
                onDismiss = { showTypographySheet = false },
                onFontSizeChange = onFontSizeChange,
                onLineSpacingChange = onLineSpacingChange,
                onFontFamilyChange = onFontFamilyChange,
                onNikudToggle = onNikudToggle,
                onThemeChange = onThemeChange,
                onKeepScreenOnChange = onKeepScreenOnChange
            )
        }
    }
}

@Composable
private fun HalachaBlock(
    halacha: HalachaEntity,
    preferences: UserPreferences,
    fontFamily: FontFamily,
    isReadingAnchor: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        StudyTextBlock(
            indexLetter = halacha.letter,
            textWithNikud = halacha.textWithNikud,
            textPlain = halacha.textPlain,
            preferences = preferences,
            fontFamily = fontFamily,
            textColor = MaterialTheme.colorScheme.onBackground,
            isReadingAnchor = isReadingAnchor,
            anchorColor = Color(0xFFFF6422),
            modifier = Modifier,
            testTag = "halacha_item_${halacha.halachaNumber}",
            textIncludesIndex = true
        )
        RambamDiagrams.forHalacha(halacha.sectionId, halacha.chapterNumber, halacha.halachaNumber)
            .forEach { RambamDiagramBlock(it) }
    }
}
