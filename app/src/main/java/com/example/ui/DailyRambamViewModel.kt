package com.example.ui
import com.example.domain.chumash.ChumashVerse
import com.example.domain.chumash.ChumashAliya
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.first

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.SavedStudyCompletion
import com.example.data.local.StudyCompletionStore
import com.example.data.local.StudyHistoryStore
import com.example.data.journal.StudyJournalRepository
import com.example.domain.journal.HebrewMonth
import com.example.domain.journal.JournalUndo
import com.example.domain.journal.StudyDayStatus
import com.example.domain.journal.StudyJournalRules
import com.example.domain.journal.StudyJournalState
import com.example.domain.journal.UnfinishedStudies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.local.ChapterCompletionEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.ContentSectionEntity
import com.example.data.local.ContentReadingAnchor
import com.example.data.local.ContentReadingAnchorManager
import com.example.data.local.DatabaseInitializer
import com.example.data.local.HalachaEntity
import com.example.data.local.RambamDatabase
import com.example.data.local.ReadingPositionEntity
import com.example.data.local.ReadingStateManager
import com.example.data.local.SavedReadingAnchor
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.ReaderDisplayStudy
import com.example.data.repository.RambamRepository
import com.example.data.chumash.ChumashRepository
import com.example.data.tehillim.TehillimRepository
import com.example.data.tanya.TanyaRepository
import com.example.data.hayomyom.HayomYomRepository
import com.example.data.mitzvot.MitzvahLessonEntry
import com.example.data.mitzvot.SeferHamitzvotRepository
import com.example.domain.chumash.DailyChumashLesson
import com.example.domain.tehillim.DailyTehillimLesson
import com.example.domain.tehillim.TehillimChapter
import com.example.domain.tanya.DailyTanyaLesson
import com.example.domain.tanya.TanyaSection
import com.example.domain.mitzvot.DailyMitzvahAssignment
import com.example.domain.mitzvot.SeferHamitzvotSchedule
import com.example.domain.schedule.DailyLessonResult
import com.example.domain.schedule.DailyScheduleEngine
import com.example.ui.util.HebrewNumberFormatter
import com.example.ui.util.HebrewDateHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class DateDrawerState {
    COLLAPSED,
    EXPANDED
}

enum class HomeTab {
    STUDY,
    PRAYERS,
    PODCASTS
}

data class ReaderChapterData(
    val chapter: ChapterEntity,
    val section: ContentSectionEntity?,
    val halachot: List<HalachaEntity>,
    val isCompleted: Boolean
)

data class DailyRambamUiState(
    val savedCompletions: List<SavedStudyCompletion> = emptyList(),
    val activeCompletion: SavedStudyCompletion? = null,
    val isLoading: Boolean = true,
    val preferences: UserPreferences = UserPreferences(),
    val dailyLesson: DailyLessonResult? = null,
    val effectiveToday: LocalDate = LocalDate.now(),
    val selectedStudyDate: LocalDate = LocalDate.now(),
    val dateDrawerState: DateDrawerState = DateDrawerState.COLLAPSED,
    val selectedTab: HomeTab = HomeTab.STUDY,
    val showNewPrayersBadge: Boolean = false,
    val showEditStudySheet: Boolean = false,
    val viewingDate: LocalDate = LocalDate.now(),
    val activeChapter: ChapterEntity? = null,
    val activeSection: ContentSectionEntity? = null,
    val activeHalachot: List<HalachaEntity> = emptyList(),
    val activeChaptersList: List<ReaderChapterData> = emptyList(),
    val activeReadingPosition: ReadingPositionEntity? = null,
    val isCurrentChapterCompleted: Boolean = false,
    val latestPosition: ReadingPositionEntity? = null,
    val latestChapter: ChapterEntity? = null,
    val latestHalachaTitle: String? = null,
    val allSections: List<ContentSectionEntity> = emptyList(),
    val sectionChapters: Map<String, List<ChapterEntity>> = emptyMap(),
    val completedChapterIds: Set<String> = emptySet(),
    val showAttributionDialog: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showDatePickerDialog: Boolean = false,
    val noticeMessage: String? = null,
    val dailyChumash: DailyChumashLesson? = null,
    val isChumashReaderOpen: Boolean = false,
    val selectedChumashAliyaIndex: Int = 1,
    val isChumashLoading: Boolean = false,
    val latestChumashPosition: ReadingPositionEntity? = null,
    // שניים מקרא ואחד תרגום follows the Chumash daily aliya, with its own bookmark and completion.
    val dailyShnayimMikra: DailyChumashLesson? = null,
    val isShnayimMikraReaderOpen: Boolean = false,
    val selectedShnayimMikraAliyaIndex: Int = 1,
    val latestShnayimMikraPosition: ReadingPositionEntity? = null,
    val dailyTehillim: DailyTehillimLesson? = null,
    val isTehillimReaderOpen: Boolean = false,
    val isTehillimLoading: Boolean = false,
    val latestTehillimPosition: ReadingPositionEntity? = null,
    val dailyTanya: DailyTanyaLesson? = null,
    val isTanyaReaderOpen: Boolean = false,
    val isTanyaLoading: Boolean = false,
    val latestTanyaPosition: ReadingPositionEntity? = null,
    val dailyHayomYom: DailyTanyaLesson? = null,
    val isHayomYomReaderOpen: Boolean = false,
    val dailyMitzvahAssignment: DailyMitzvahAssignment? = null,
    val dailyMitzvahEntries: List<MitzvahLessonEntry> = emptyList(),
    val isMitzvahReaderOpen: Boolean = false,
    val savedMitzvahAnchor: ContentReadingAnchor? = null,
    val bookmarkDates: Map<String, String> = emptyMap(),
    val completedBookmarks: Set<String> = emptySet(),
    val studyProgress: Map<String, Float> = emptyMap(),
    val completedStudyDates: Map<String, String> = emptyMap(),
    /** The Rambam lesson on screen. It stays fixed for the whole visit, whatever home selects. */
    val activeLesson: DailyLessonResult? = null,
    val journal: StudyJournalState? = null,
    val unfinishedStudies: UnfinishedStudies? = null
) {
    val isReaderOpen: Boolean get() = activeChapter != null || isChumashReaderOpen || isShnayimMikraReaderOpen ||
        isTehillimReaderOpen || isTanyaReaderOpen || isHayomYomReaderOpen || isMitzvahReaderOpen
}

class DailyRambamViewModel(application: Application) : AndroidViewModel(application) {

    private val db = RambamDatabase.getInstance(application)
    private val dao = db.rambamDao()
    private val scheduleEngine = DailyScheduleEngine(application)
    private val repository = RambamRepository(dao, scheduleEngine)
    private val prefsRepository = UserPreferencesRepository(application)
    private val chumashRepository = ChumashRepository(application)
    private val tehillimRepository = TehillimRepository(application)
    private val tanyaRepository = TanyaRepository(application)
    private val hayomYomRepository = HayomYomRepository(application)
    private val mitzvotRepository = SeferHamitzvotRepository(application)
    private val dbInitializer = DatabaseInitializer(application, dao)
    private val readingStateManager = ReadingStateManager(application)
    private val contentReadingAnchorManager = ContentReadingAnchorManager(application)
    private val history = StudyHistoryStore.get(application)
    private val journalRepository = StudyJournalRepository(history, dao, chumashRepository) { date, track -> getLessonForDate(date, track) }

    private val _uiState = MutableStateFlow(DailyRambamUiState())
    val uiState: StateFlow<DailyRambamUiState> = _uiState.asStateFlow()

    private var autoSaveJob: Job? = null
    private var completionsJob: Job? = null
    private var tehillimRefreshJob: Job? = null
    private var tanyaRefreshJob: Job? = null
    private var chumashRefreshJob: Job? = null
    private var chapterCompletionJob: Job? = null
    private var journalJob: Job? = null

    private val studyCompletionStore = StudyCompletionStore(application)

    fun saveStudyCompletion(entry: SavedStudyCompletion) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { studyCompletionStore.save(entry) }
            if (saved) {
                val entries = withContext(Dispatchers.IO) { studyCompletionStore.all() }
                _uiState.update {
                    val message = if (it.preferences.showStudyCompletions) "השיעור נשמר להשלמה"
                        else "השיעור נשמר. להצגה בבית, הפעילו ״הצגת שיעורים להשלמה״ בהעדפות"
                    it.copy(savedCompletions = entries, noticeMessage = message)
                }
            } else _uiState.update { it.copy(noticeMessage = "השמירה לא הצליחה. אפשר לנסות שוב") }
        }
    }

    fun openStudyCompletion(entry: SavedStudyCompletion) {
        _uiState.update { it.copy(activeCompletion = entry) }
    }

    fun closeStudyCompletion() { _uiState.update { it.copy(activeCompletion = null) } }

    fun removeStudyCompletion(id: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { studyCompletionStore.remove(id) }
            if (removed) {
                val entries = withContext(Dispatchers.IO) { studyCompletionStore.all() }
                _uiState.update { it.copy(savedCompletions = entries,
                    activeCompletion = it.activeCompletion?.takeUnless { active -> active.id == id }) }
            } else _uiState.update { it.copy(noticeMessage = "לא הצלחנו לעדכן את ההשלמה") }
        }
    }

    init {
        _uiState.update { it.copy(savedCompletions = studyCompletionStore.all()) }
        updateBookmarks()
        val effective = calculateEffectiveToday(_uiState.value.preferences)
        _uiState.update { it.copy(effectiveToday = effective, selectedStudyDate = effective, studyProgress = emptyMap()) }

        // Synchronous immediate restore of last reading anchor from disk
        val savedAnchor = readingStateManager.getSavedAnchor()
        if (savedAnchor != null && savedAnchor.studyDate == effective.toString()) {
            val halachaLetter = HebrewNumberFormatter.toHebrewNumeral(savedAnchor.halachaIndex + 1)
            val dummyPos = ReadingPositionEntity(
                track = savedAnchor.track,
                chapterId = savedAnchor.chapterId,
                sectionId = savedAnchor.sectionId,
                chapterNumber = savedAnchor.chapterNumber,
                halachaId = savedAnchor.halachaId,
                halachaIndex = savedAnchor.halachaIndex,
                textOffset = 0,
                scrollOffsetFraction = savedAnchor.scrollOffsetFraction,
                quoteFingerprint = "",
                updatedAt = savedAnchor.updatedAt
            )
            _uiState.update {
                it.copy(
                    latestPosition = dummyPos,
                    latestHalachaTitle = "הלכה $halachaLetter"
                )
            }
        }

        viewModelScope.launch {
            dbInitializer.initializeIfNeeded()
            prefsRepository.ensureStudyListV2Migrated()
            observePreferences()
            observeHistory()
            observeSectionsAndChapters()
            refreshDailyChumash(effective)
            refreshDailyTehillim(effective)
            refreshDailyTanya(effective)
            refreshDailyMitzvah(effective)
        }
    }

    private fun selectedStudyDateKey(): String =
        _uiState.value.selectedStudyDate.toString()

    private fun <T : ReadingPositionEntity?> onlyForSelectedStudyDay(position: T, track: String): T? {
        return if (readingStateManager.isStudyDateCurrent(track, selectedStudyDateKey())) {
            position
        } else {
            null
        }
    }

    private fun savedAnchorPosition(track: String, date: String = selectedStudyDateKey()): ReadingPositionEntity? {
        val anchor = readingStateManager.getSavedAnchor(track, date) ?: return null
        return ReadingPositionEntity(
            track = anchor.track,
            chapterId = anchor.chapterId,
            sectionId = anchor.sectionId,
            chapterNumber = anchor.chapterNumber,
            halachaId = anchor.halachaId,
            halachaIndex = anchor.halachaIndex,
            textOffset = 0,
            scrollOffsetFraction = anchor.scrollOffsetFraction,
            quoteFingerprint = "",
            updatedAt = anchor.updatedAt
        )
    }

    private fun updateBookmarks() {
        updateStudyProgress()
        val selected = selectedStudyDateKey()
        val tracks = StudyHistoryStore.TRACKS
        // The selected day's own position comes first; otherwise offer the newest one of the track.
        val dates = tracks.mapNotNull { track ->
            val date = if (history.record(track, selected)?.position != null) selected
                else history.latestPosition(track)?.studyDate
            date?.let { track to it }
        }.toMap()
        _uiState.update { it.copy(bookmarkDates = dates,
            completedStudyDates = tracks.filter { track -> readingStateManager.isCompleted(track, selected) }.associateWith { selected },
            completedBookmarks = dates.filter { (track, date) -> readingStateManager.isCompleted(track, date) }.keys,
            unfinishedStudies = journalRepository.unfinished(it.effectiveToday, visibleTracks(it.preferences)),
            dailyTanya = it.dailyTanya?.let { l -> l.copy(isCompleted = readingStateManager.isCompleted("tanya", l.date)) },
            dailyHayomYom = it.dailyHayomYom?.let { l -> l.copy(isCompleted = readingStateManager.isCompleted("hayom_yom", l.date)) },
            dailyChumash = it.dailyChumash?.let { l -> journalRepository.withCompletion(l, "chumash") },
            dailyShnayimMikra = it.dailyShnayimMikra?.let { l -> journalRepository.withCompletion(l, "shnayim_mikra") }) }
    }

    private fun visibleTracks(preferences: UserPreferences) = StudyJournalRules.tracksOf(preferences.visibleStudies)

    private fun observeHistory() {
        viewModelScope.launch {
            journalRepository.importPreviousCompletions(_uiState.value.effectiveToday, prefsRepository.userPreferencesFlow.first().completedAliyot)
            updateBookmarks()
        }
        viewModelScope.launch {
            history.changes.collectLatest {
                delay(50)
                if (!_uiState.value.isReaderOpen) updateBookmarks()
                refreshJournal()
            }
        }
    }

    // Study journal

    fun openJournal(date: LocalDate = _uiState.value.selectedStudyDate) {
        val home = _uiState.value.selectedStudyDate
        _uiState.update { it.copy(journal = StudyJournalState(HebrewMonth.of(date), date, homeDate = home)) }
        refreshJournal()
    }

    fun closeJournal() {
        val journal = _uiState.value.journal ?: return
        journalJob?.cancel()
        _uiState.update { it.copy(journal = null) }
        if (_uiState.value.selectedStudyDate != journal.homeDate) setSelectedStudyDate(journal.homeDate)
        else updateBookmarks()
        checkAndUpdateCurrentDate()
    }

    fun selectJournalDate(date: LocalDate) {
        _uiState.update { state -> state.copy(journal = state.journal?.let {
            it.copy(selectedDate = date, month = if (date in it.month) it.month else HebrewMonth.of(date),
                studies = if (date == it.selectedDate) it.studies else emptyList(),
                undo = it.undo?.takeIf { undo -> undo.date == date })
        }) }
        refreshJournal()
    }

    fun stepJournalMonth(forward: Boolean) {
        _uiState.update { state -> state.copy(journal = state.journal?.let {
            it.copy(month = if (forward) it.month.next() else it.month.previous()) }) }
        refreshJournal()
    }

    private fun refreshJournal() {
        val journal = _uiState.value.journal ?: return
        journalJob?.cancel()
        journalJob = viewModelScope.launch {
            val today = _uiState.value.effectiveToday
            val visible = visibleTracks(_uiState.value.preferences)
            val summaries = withContext(Dispatchers.IO) { journalRepository.summaries(journal.month, today, visible) }
            _uiState.update { state -> state.copy(journal = state.journal?.takeIf { it.month == journal.month }
                ?.copy(summaries = summaries) ?: state.journal) }
            val studies = journalRepository.studies(journal.selectedDate, today, visible)
            _uiState.update { state -> state.copy(journal = state.journal?.takeIf { it.selectedDate == journal.selectedDate }
                ?.copy(studies = studies) ?: state.journal) }
        }
    }

    private fun changeJournal(tracks: List<String>, completed: Boolean, message: String) {
        val date = _uiState.value.journal?.selectedDate ?: return
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val days = journalRepository.setCompleted(tracks, date, completed)
            _uiState.update { state -> state.copy(journal = state.journal?.copy(undo = JournalUndo(date, message, days))) }
            updateBookmarks()
        }
    }

    fun toggleJournalStudy(track: String) {
        val study = _uiState.value.journal?.studies?.firstOrNull { it.track == track } ?: return
        val done = study.status != StudyDayStatus.COMPLETED
        changeJournal(listOf(track), done, if (done) "${study.title} סומן כנלמד" else "הסימון של ${study.title} בוטל")
    }

    fun completeJournalDay() {
        val open = _uiState.value.journal?.studies.orEmpty().filter { it.status != StudyDayStatus.COMPLETED }
        changeJournal(open.map { it.track }, true, "כל השיעורים סומנו כנלמדו")
    }

    fun undoJournalChange() {
        val undo = _uiState.value.journal?.undo ?: return
        viewModelScope.launch {
            journalRepository.restore(undo)
            _uiState.update { state -> state.copy(journal = state.journal?.copy(undo = null)) }
            updateBookmarks()
        }
    }

    /** Opens the regular reader for that day. The home date and the preferred track stay as they were. */
    fun openJournalStudy(track: String) {
        val date = _uiState.value.journal?.takeUnless { it.opening }?.selectedDate ?: return
        _uiState.update { it.copy(journal = it.journal?.copy(opening = true, undo = null)) }
        viewModelScope.launch {
            try {
                openStudy(track, date)
            } finally {
                _uiState.update { it.copy(journal = it.journal?.copy(opening = false)) }
            }
        }
    }

    private suspend fun openStudy(track: String, date: LocalDate) {
        setSelectedStudyDate(date)
        val key = date.toString()
        val ready = when (track) {
            "one", "three" -> getLessonForDate(date, track)?.takeIf { it.chapters.isNotEmpty() }
                ?.let { openLesson(it); true } ?: false
            "chumash" -> { chumashRefreshJob?.join(); (_uiState.value.dailyChumash?.date == key).also { if (it) openChumashReader() } }
            "shnayim_mikra" -> { chumashRefreshJob?.join(); (_uiState.value.dailyShnayimMikra?.date == key).also { if (it) openShnayimMikraReader() } }
            "tanya" -> { tanyaRefreshJob?.join(); (_uiState.value.dailyTanya?.date == key).also { if (it) openTanyaReader() } }
            "tehillim" -> { tehillimRefreshJob?.join(); (_uiState.value.dailyTehillim?.date == key).also { if (it) openTehillimReader(true) } }
            "mitzvot" -> (_uiState.value.dailyMitzvahAssignment != null).also { if (it) openMitzvahReader(true) }
            else -> (_uiState.value.dailyHayomYom != null).also { if (it) openHayomYomReader(true) }
        }
        if (!ready) _uiState.update { it.copy(noticeMessage = "השיעור לא נטען. המיקום שלך שמור ואפשר לנסות שוב") }
    }

    fun refreshStudyProgress() = updateBookmarks()

    private fun updateStudyProgress() {
        val state = _uiState.value
        val date = state.selectedStudyDate.toString()
        viewModelScope.launch {
            val progress = mutableMapOf<String, Float>()
            for (track in listOf("one", "three")) {
                val lesson = getLessonForDate(state.selectedStudyDate, track)
                val chapters = lesson?.chapters.orEmpty()
                val counts = chapters.map { chapter -> state.sectionChapters[chapter.sectionId]
                    ?.firstOrNull { it.chapterNumber == chapter.chapterNumber }?.halachotCount ?: 1 }
                val done = repository.getCompletionsForDate(track, date).first().map { it.chapterId }.toSet()
                val anchor = readingStateManager.getSavedAnchor(track, date)
                val index = chapters.indexOfFirst { "${it.sectionId}_${it.chapterNumber}" == anchor?.chapterId }
                progress[track] = com.example.domain.content.DailyReadingProgress.ratio(counts,
                    chapters.indices.filter { "${chapters[it].sectionId}_${chapters[it].chapterNumber}" in done }.toSet(),
                    index, if (anchor != null) anchor.halachaIndex + anchor.scrollOffsetFraction.coerceIn(0f, .99f) else 0f)
            }
            for (track in listOf("chumash", "shnayim_mikra", "tehillim", "tanya", "hayom_yom")) {
                val anchor = readingStateManager.getSavedAnchor(track, date)
                val fraction = if (anchor == null) 0f else when (track) {
                    "chumash", "shnayim_mikra" -> {
                        val lesson = if (track == "chumash") state.dailyChumash else state.dailyShnayimMikra
                        val verses = if (track == "shnayim_mikra" && state.preferences.shnayimMikraScope == "week")
                            lesson?.allAliyot.orEmpty().flatMap { it.verses } else lesson?.todayAliya?.verses.orEmpty()
                        val index = verses.indexOfFirst { it.positionId == anchor.halachaId }
                            .takeIf { it >= 0 } ?: anchor.halachaIndex
                        index.coerceAtLeast(0).toFloat() / verses.size.coerceAtLeast(1)
                    }
                    "tehillim" -> {
                        val chapters = state.dailyTehillim?.chapters.orEmpty()
                        val index = chapters.indexOfFirst { it.chapterNumber == anchor.chapterNumber }
                        (chapters.take(index.coerceAtLeast(0)).sumOf { it.verses.size } + anchor.halachaIndex).toFloat() /
                            chapters.sumOf { it.verses.size }.coerceAtLeast(1)
                    }
                    else -> anchor.halachaIndex.toFloat() / (if (track == "tanya") state.dailyTanya?.sections?.size else state.dailyHayomYom?.sections?.size).let { (it ?: 1).coerceAtLeast(1) }
                }
                progress[track] = fraction.coerceIn(0f, .99f)
            }
            val count = state.dailyMitzvahEntries.sumOf { it.paragraphs.size + 1 }.coerceAtLeast(1)
            progress["mitzvot"] = (state.savedMitzvahAnchor?.takeIf { it.assignmentDate == date }?.blockIndex ?: 0).toFloat() / count
            if (_uiState.value.selectedStudyDate == state.selectedStudyDate) _uiState.update { it.copy(studyProgress = progress) }
        }
    }

    fun completeStudy(track: String, date: String = selectedStudyDateKey()) {
        readingStateManager.setCompleted(track, date)
        updateBookmarks()
    }

    fun resumeStudy(track: String) {
        val date = _uiState.value.bookmarkDates[track]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        viewModelScope.launch {
            if (track == "one" || track == "three") {
                prefsRepository.updateTrack(track)
                _uiState.update { it.copy(preferences = it.preferences.copy(selectedTrack = track)) }
            }
            openStudy(track, date)
        }
    }

    private fun observeCompletionsForDate(track: String, studyDate: String) {
        completionsJob?.cancel()
        completionsJob = viewModelScope.launch {
            repository.getCompletionsForDate(track, studyDate).collectLatest { completions ->
                val ids = completions.map { it.chapterId }.toSet()
                _uiState.update { it.copy(completedChapterIds = ids) }
            }
        }
    }

    private fun calculateEffectiveToday(prefs: UserPreferences): LocalDate {
        val now = Instant.now()
        val zoneId = ZoneId.of("Asia/Jerusalem")
        val todayCivil = LocalDate.now(zoneId)
        return if (prefs.dayBoundary == "sunset") {
            val sunsetInstant = scheduleEngine.getSunsetInstant(todayCivil, prefs.selectedCity, zoneId)
            if (sunsetInstant != null && now.isAfter(sunsetInstant)) {
                todayCivil.plusDays(1)
            } else {
                todayCivil
            }
        } else {
            todayCivil
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            prefsRepository.showNewPrayersBadge.collect { show ->
                _uiState.update { it.copy(showNewPrayersBadge = show) }
            }
        }
        viewModelScope.launch {
            var previous: UserPreferences? = null
            prefsRepository.userPreferencesFlow.collectLatest { prefs ->
                history.syncEnrollment(visibleTracks(prefs), calculateEffectiveToday(prefs).toString())
                val reloadLessons = previous?.copy(
                    tehillimShowNikud = prefs.tehillimShowNikud,
                    showStudyCompletions = prefs.showStudyCompletions
                ) != prefs
                previous = prefs
                _uiState.update { it.copy(preferences = prefs) }
                // Vowel and home visibility changes do not require reloading the lessons.
                if (reloadLessons) {
                    refreshDailyLesson()
                    observeLatestPosition()
                }
            }
        }
    }

    private fun observeSectionsAndChapters() {
        viewModelScope.launch {
            repository.allSections.collectLatest { sections ->
                val chaptersMap = mutableMapOf<String, List<ChapterEntity>>()
                sections.forEach { section ->
                    viewModelScope.launch {
                        repository.getChaptersForSection(section.sectionId).collectLatest { chaps ->
                            _uiState.update { state ->
                                val updatedMap = state.sectionChapters.toMutableMap()
                                updatedMap[section.sectionId] = chaps
                                state.copy(allSections = sections, sectionChapters = updatedMap)
                            }
                        }
                    }
                }
                _uiState.update { it.copy(allSections = sections, isLoading = false) }
            }
        }
    }

    private fun observeLatestPosition() {
        viewModelScope.launch {
            repository.getAbsoluteLatestReadingPosition().collectLatest { position ->
                val validPosition = position?.let { onlyForSelectedStudyDay(it, it.track) }
                if (validPosition == null) {
                    _uiState.update {
                        it.copy(
                            latestPosition = null,
                            latestChapter = null,
                            latestHalachaTitle = null
                        )
                    }
                    return@collectLatest
                }
                
                val position = validPosition
                when (position.track) {
                    "chumash", "shnayim_mikra" -> {
                        val aliyaNum = position.chapterNumber
                        val aliyaName = when (aliyaNum) {
                            1 -> "ראשון"
                            2 -> "שני"
                            3 -> "שלישי"
                            4 -> "רביעי"
                            5 -> "חמישי"
                            6 -> "שישי"
                            7 -> "שביעי"
                            else -> "עליה $aliyaNum"
                        }
                        val title = "${if (position.track == "chumash") "חומש" else "שניים מקרא"} · פרשת ${position.chapterId} · $aliyaName · פסוק ${HebrewNumberFormatter.toHebrewNumeral(position.halachaIndex + 1)}׳"
                        _uiState.update {
                            it.copy(
                                latestPosition = position,
                                latestChapter = null,
                                latestHalachaTitle = title
                            )
                        }
                    }
                    "tehillim" -> {
                        val chNum = position.chapterNumber
                        val chHebrew = HebrewNumberFormatter.toHebrewNumeral(chNum)
                        val title = "תהילים · פרק $chHebrew · פסוק ${HebrewNumberFormatter.toHebrewNumeral(position.halachaIndex + 1)}׳"
                        _uiState.update {
                            it.copy(
                                latestPosition = position,
                                latestChapter = null,
                                latestHalachaTitle = title
                            )
                        }
                    }
                    else -> {
                        val chapter = repository.getChapterById(position.chapterId)
                        val title = if (chapter != null) {
                            val hebrewNums = listOf(
                                "", "א׳", "ב׳", "ג׳", "ד׳", "ה׳", "ו׳", "ז׳", "ח׳", "ט׳", "י׳",
                                "י״א", "י״ב", "י״ג", "י״ד", "ט״ו", "ט״ז", "י״ז", "י״ח", "י״ט", "כ׳",
                                "כ״א", "כ״ב", "כ״ג", "כ״ד", "כ״ה", "כ״ו", "כ״ז", "כ״ח", "כ״ט", "ל׳"
                            )
                            val idx = position.halachaIndex + 1
                            val hNum = if (idx in 1 until hebrewNums.size) hebrewNums[idx] else "$idx"
                            "הלכה $hNum"
                        } else null
                        _uiState.update {
                            it.copy(
                                latestPosition = position,
                                latestChapter = chapter,
                                latestHalachaTitle = title
                            )
                        }
                    }
                }
            }
        }
    }

    fun checkAndUpdateCurrentDate(forceUpdate: Boolean = false) {
        // The day can change while a lesson is open. The lesson keeps its day until it is closed.
        if (_uiState.value.isReaderOpen || _uiState.value.journal != null) return
        val prefs = _uiState.value.preferences
        val newEffectiveToday = calculateEffectiveToday(prefs)
        val oldEffectiveToday = _uiState.value.effectiveToday
        val isTrackingToday = _uiState.value.selectedStudyDate == oldEffectiveToday

        if (forceUpdate || newEffectiveToday != oldEffectiveToday || (isTrackingToday && _uiState.value.selectedStudyDate != newEffectiveToday)) {
            val targetDate = if (isTrackingToday || forceUpdate) newEffectiveToday else _uiState.value.selectedStudyDate
            val israelZone = ZoneId.of("Asia/Jerusalem")
            val testInstant = targetDate.atTime(12, 0).atZone(israelZone).toInstant()
            val lesson = repository.getDailyLesson(
                instant = testInstant,
                zoneId = israelZone,
                track = prefs.selectedTrack,
                dayBoundary = prefs.dayBoundary,
                cityName = prefs.selectedCity
            )
            _uiState.update {
                it.copy(
                    effectiveToday = newEffectiveToday,
                    selectedStudyDate = targetDate,
                    studyProgress = emptyMap(),
                    viewingDate = targetDate,
                    dailyLesson = lesson
                )
            }
            if (newEffectiveToday != oldEffectiveToday) {
                _uiState.update {
                    it.copy(
                        latestPosition = null,
                        latestChapter = null,
                        latestHalachaTitle = null,
                        latestTehillimPosition = null,
                        latestTanyaPosition = null
                    )
                }
            }
            observeCompletionsForDate(prefs.selectedTrack, lesson.studyDate)
            refreshDailyChumash(targetDate)
            refreshDailyTehillim(targetDate)
            refreshDailyTanya(targetDate)
            refreshDailyMitzvah(targetDate)
        }
    }

    fun refreshDailyLesson() {
        val prefs = _uiState.value.preferences
        val effective = if (_uiState.value.isReaderOpen || _uiState.value.journal != null) _uiState.value.effectiveToday
            else calculateEffectiveToday(prefs)
        val oldEffective = _uiState.value.effectiveToday
        val isTrackingToday = _uiState.value.selectedStudyDate == oldEffective
        val selected = if (isTrackingToday) effective else _uiState.value.selectedStudyDate
        val israelZone = ZoneId.of("Asia/Jerusalem")
        val testInstant = selected.atTime(12, 0).atZone(israelZone).toInstant()
        val lesson = repository.getDailyLesson(
            instant = testInstant,
            zoneId = israelZone,
            track = prefs.selectedTrack,
            dayBoundary = prefs.dayBoundary,
            cityName = prefs.selectedCity
        )
        _uiState.update {
            it.copy(
                effectiveToday = effective,
                selectedStudyDate = selected,
                studyProgress = emptyMap(),
                viewingDate = selected,
                dailyLesson = lesson
            )
        }
        // An open lesson keeps its own chapter marks, also when it is not the preferred track.
        if (_uiState.value.activeLesson == null) observeCompletionsForDate(prefs.selectedTrack, lesson.studyDate)
        refreshDailyChumash(selected)
        refreshDailyTehillim(selected)
        refreshDailyTanya(selected)
        refreshDailyMitzvah(selected)
    }

    fun setSelectedStudyDate(date: LocalDate) {
        val prefs = _uiState.value.preferences
        val israelZone = ZoneId.of("Asia/Jerusalem")
        val testInstant = date.atTime(12, 0).atZone(israelZone).toInstant()
        val lesson = repository.getDailyLesson(
            instant = testInstant,
            zoneId = israelZone,
            track = _uiState.value.activeLesson?.track ?: prefs.selectedTrack,
            dayBoundary = prefs.dayBoundary,
            cityName = prefs.selectedCity
        )
        _uiState.update {
            it.copy(
                selectedStudyDate = date,
                studyProgress = emptyMap(),
                viewingDate = date,
                dailyLesson = lesson,
                showDatePickerDialog = false
            )
        }
        updateBookmarks()
        observeCompletionsForDate(lesson.track, lesson.studyDate)
        refreshDailyChumash(date)
        refreshDailyTehillim(date)
        refreshDailyTanya(date)
        refreshDailyMitzvah(date)
        if (_uiState.value.activeChapter != null) {
            viewModelScope.launch { openLesson(lesson) }
        }
    }

    fun refreshDailyTehillim(date: LocalDate = _uiState.value.selectedStudyDate): Job {
        tehillimRefreshJob?.cancel()
        return viewModelScope.launch {
            _uiState.update { it.copy(isTehillimLoading = true, dailyTehillim = null) }
            // Resolve the requested day directly; Rambam may not have loaded yet.
            val lesson = tehillimRepository.getDailyTehillimLesson(date, scheduleEngine)
            _uiState.update {
                if (it.selectedStudyDate != date) it else it.copy(
                    dailyTehillim = lesson,
                    isTehillimLoading = false
                )
            }
        }.also { tehillimRefreshJob = it }
    }

    fun refreshDailyMitzvah(date: LocalDate = _uiState.value.selectedStudyDate) {
        refreshHayomYom(date)
        val assignment = SeferHamitzvotSchedule.assignmentFor(date)
        val entries = assignment?.let(mitzvotRepository::getLessonEntries).orEmpty()
        val anchor = contentReadingAnchorManager.get("sefer_hamitzvot", date.toString())
        _uiState.update {
            it.copy(
                dailyMitzvahAssignment = assignment,
                dailyMitzvahEntries = entries,
                savedMitzvahAnchor = anchor
            )
        }
    }

    private fun refreshHayomYom(date: LocalDate) {
        val lesson = hayomYomRepository.lessonFor(date)?.asReaderLesson(
            readingStateManager.isCompleted("hayom_yom", date.toString()))
        _uiState.update { it.copy(dailyHayomYom = lesson) }
    }

    fun openHayomYomReader(open: Boolean) {
        if (open && _uiState.value.dailyHayomYom == null) {
            _uiState.update { it.copy(noticeMessage = "היום יום אינו זמין לתאריך הזה") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isHayomYomReaderOpen = open) }
            if (!open) afterReaderClosed()
        }
    }

    fun saveHayomYomPosition(section: TanyaSection, lesson: DailyTanyaLesson) {
        readingStateManager.saveAnchor(isReaderActive = true, track = "hayom_yom",
            chapterId = lesson.fullRef, sectionId = "hayom_yom", chapterNumber = 0,
            halachaId = "section_${section.sectionIndex}", halachaIndex = section.sectionIndex - 1,
            scrollOffsetFraction = 0f, studyDate = lesson.date, immediateCommit = true, label = sectionLabel(section, lesson))
        updateBookmarks()
    }

    fun completeHayomYom() {
        completeStudy("hayom_yom", _uiState.value.dailyHayomYom?.date ?: return)
    }

    fun openMitzvahReader(open: Boolean) {
        if (open && _uiState.value.dailyMitzvahAssignment == null) {
            _uiState.update { it.copy(noticeMessage = "לוח ספר המצוות אינו זמין לתאריך הזה") }
            return
        }
        viewModelScope.launch {
        val date = _uiState.value.selectedStudyDate.toString()
        _uiState.update {
            it.copy(
                isMitzvahReaderOpen = open,
                savedMitzvahAnchor = if (open) {
                    contentReadingAnchorManager.get("sefer_hamitzvot", date)
                } else {
                    it.savedMitzvahAnchor
                }
            )
        }
        if (!open) afterReaderClosed()
        }
    }

    private fun sectionLabel(section: TanyaSection, lesson: DailyTanyaLesson): String =
        if (lesson.sections.size < 2) "" else "קטע ${HebrewNumberFormatter.toHebrewNumeral(section.sectionIndex, true)}"

    fun saveMitzvahPosition(blockIndex: Int, blockId: String, sectionId: String, studyDate: String, label: String = "") {
        val anchor = ContentReadingAnchor(
            contentId = "sefer_hamitzvot",
            assignmentDate = studyDate,
            sectionId = sectionId,
            blockId = blockId,
            blockIndex = blockIndex
        )
        contentReadingAnchorManager.save(anchor)
        history.savePosition(SavedReadingAnchor(false, "mitzvot", "sefer_hamitzvot", sectionId, 0, blockId,
            blockIndex, 0f, studyDate, anchor.updatedAt), label)
        if (_uiState.value.selectedStudyDate.toString() == studyDate) _uiState.update { it.copy(savedMitzvahAnchor = anchor) }
        updateBookmarks()
    }

    fun openTehillimReader(open: Boolean) {
        if (open) {
            if (_uiState.value.dailyTehillim == null || _uiState.value.isTehillimLoading) return
            viewModelScope.launch {
                val pos = savedAnchorPosition("tehillim")
                _uiState.update {
                    it.copy(
                        isTehillimReaderOpen = true,
                        latestTehillimPosition = pos
                    )
                }
            }
        } else {
            _uiState.update {
                it.copy(isTehillimReaderOpen = false)
            }
            afterReaderClosed()
        }
    }

    fun saveTehillimPosition(verse: com.example.domain.tehillim.TehillimVerse, chapter: TehillimChapter, studyDate: String) {
        val track = "tehillim"
        
        // Save using anchor
        readingStateManager.saveAnchor(
            isReaderActive = true,
            track = track,
            chapterId = "chapter_${chapter.chapterNumber}",
            sectionId = "tehillim",
            chapterNumber = chapter.chapterNumber,
            halachaId = "verse_${verse.verseNumber}",
            halachaIndex = verse.verseNumber - 1,
            scrollOffsetFraction = 0f,
            studyDate = studyDate,
            immediateCommit = true,
            label = "${chapter.chapterHebrew}, פסוק ${verse.verseHebrew}"
        )
        
        updateBookmarks()
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch(NonCancellable) {
            val position = ReadingPositionEntity(
                track = track,
                chapterId = "chapter_${chapter.chapterNumber}",
                sectionId = "tehillim",
                chapterNumber = chapter.chapterNumber,
                halachaId = "verse_${verse.verseNumber}",
                halachaIndex = verse.verseNumber - 1,
                textOffset = 0,
                scrollOffsetFraction = 0f,
                quoteFingerprint = ""
            )
            repository.saveReadingPosition(position)
            if (selectedStudyDateKey() == studyDate) _uiState.update { it.copy(latestTehillimPosition = position) }
        }
    }

    fun refreshDailyTanya(date: LocalDate = _uiState.value.selectedStudyDate): Job {
        tanyaRefreshJob?.cancel()
        return viewModelScope.launch {
            _uiState.update { it.copy(isTanyaLoading = true) }
            // The repository can fall back to another day's text. Never show it under this date.
            val lesson = tanyaRepository.getDailyTanyaLesson(date, readingStateManager.isCompleted("tanya", date.toString()))
                ?.takeIf { it.date == date.toString() }
            _uiState.update {
                if (it.selectedStudyDate != date) it else it.copy(
                    dailyTanya = lesson,
                    isTanyaLoading = false,
                    latestTanyaPosition = savedAnchorPosition("tanya", date.toString())
                )
            }
        }.also { tanyaRefreshJob = it }
    }

    fun openTanyaReader(open: Boolean = true) {
        if (open) {
            if (_uiState.value.dailyTanya == null || _uiState.value.isTanyaLoading) return
            viewModelScope.launch {
                val pos = savedAnchorPosition("tanya")
                _uiState.update {
                    it.copy(
                        isTanyaReaderOpen = true,
                        latestTanyaPosition = pos
                    )
                }
            }
        } else {
            _uiState.update {
                it.copy(isTanyaReaderOpen = false)
            }
            afterReaderClosed()
        }
    }

    fun saveTanyaPosition(section: TanyaSection, lesson: DailyTanyaLesson) {
        val track = "tanya"
        readingStateManager.saveAnchor(
            isReaderActive = true,
            track = track,
            chapterId = lesson.fullRef,
            sectionId = lesson.bookTitle,
            chapterNumber = 0,
            halachaId = "section_${section.sectionIndex}",
            halachaIndex = section.sectionIndex - 1,
            scrollOffsetFraction = 0f,
            studyDate = lesson.date,
            immediateCommit = true,
            label = sectionLabel(section, lesson)
        )
        updateBookmarks()
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch(NonCancellable) {
            val position = ReadingPositionEntity(
                track = track,
                chapterId = lesson.fullRef,
                sectionId = lesson.bookTitle,
                chapterNumber = 0,
                halachaId = "section_${section.sectionIndex}",
                halachaIndex = section.sectionIndex - 1,
                textOffset = 0,
                scrollOffsetFraction = 0f,
                quoteFingerprint = ""
            )
            repository.saveReadingPosition(position)
            if (selectedStudyDateKey() == lesson.date) _uiState.update {
                it.copy(
                    latestPosition = position,
                    latestTanyaPosition = position
                )
            }
        }
    }

    fun toggleTanyaCompletion() {
        val currentLesson = _uiState.value.dailyTanya ?: return
        val newStatus = !currentLesson.isCompleted
        readingStateManager.setCompleted("tanya", currentLesson.date, newStatus)
        updateBookmarks()
        _uiState.update {
            it.copy(dailyTanya = currentLesson.copy(isCompleted = newStatus))
        }
    }

    fun refreshDailyChumash(date: LocalDate = _uiState.value.selectedStudyDate): Job {
        chumashRefreshJob?.cancel()
        return viewModelScope.launch {
            _uiState.update { it.copy(isChumashLoading = true) }
            val source = chumashRepository.getDailyChumashLesson(date)
            val lesson = source?.let { journalRepository.withCompletion(it, "chumash") }
            val smLesson = source?.let { journalRepository.withCompletion(it, "shnayim_mikra") }
            val pos = latestTorahPosition("chumash")
            val smPos = latestTorahPosition("shnayim_mikra")
            val activeParasha = lesson?.parashaName ?: ""
            val isSameParasha = pos != null && pos.chapterId == activeParasha
            val targetAliya = lesson?.currentAliyaIndex ?: 1
            _uiState.update {
                if (it.selectedStudyDate != date) it else it.copy(
                    dailyChumash = lesson,
                    dailyShnayimMikra = smLesson,
                    isChumashLoading = false,
                    selectedChumashAliyaIndex = targetAliya,
                    selectedShnayimMikraAliyaIndex = if (it.preferences.shnayimMikraScope == "week") 0 else targetAliya,
                    latestChumashPosition = if (isSameParasha) pos else null,
                    latestShnayimMikraPosition = smPos?.takeIf { p -> p.chapterId == activeParasha }
                )
            }
        }.also { chumashRefreshJob = it }
    }

    fun openChumashReader(aliyaIndex: Int? = null) {
        if (_uiState.value.dailyChumash == null || _uiState.value.isChumashLoading) return
        viewModelScope.launch {
            val lesson = _uiState.value.dailyChumash
            val pos = savedAnchorPosition("chumash")
            val activeParasha = lesson?.parashaName ?: ""
            val isSameParasha = pos != null && pos.chapterId == activeParasha
            val target = aliyaIndex
                ?: pos?.takeIf { isSameParasha }?.chapterNumber
                ?: lesson?.currentAliyaIndex
                ?: 1
            _uiState.update {
                it.copy(
                    isChumashReaderOpen = true,
                    selectedChumashAliyaIndex = target,
                    latestChumashPosition = if (isSameParasha) pos else null
                )
            }
        }
    }

    private fun latestTorahPosition(track: String) =
        savedAnchorPosition(track)

    fun openShnayimMikraReader(aliyaIndex: Int? = null) {
        if (_uiState.value.dailyShnayimMikra == null || _uiState.value.isChumashLoading) return
        viewModelScope.launch {
            val lesson = _uiState.value.dailyShnayimMikra
            val pos = latestTorahPosition("shnayim_mikra")?.takeIf { it.chapterId == lesson?.parashaName }
            _uiState.update {
                it.copy(
                    isShnayimMikraReaderOpen = true,
                    // 0 shows all seven aliyot.
                    selectedShnayimMikraAliyaIndex = if (it.preferences.shnayimMikraScope == "week") 0
                        else aliyaIndex ?: pos?.chapterNumber ?: lesson?.currentAliyaIndex ?: 1,
                    latestShnayimMikraPosition = pos
                )
            }
        }
    }

    fun closeShnayimMikraReader() {
        _uiState.update { it.copy(isShnayimMikraReaderOpen = false) }
        afterReaderClosed()
    }

    fun selectShnayimMikraAliya(index: Int) {
        _uiState.update { it.copy(selectedShnayimMikraAliyaIndex = index) }
    }

    fun saveShnayimMikraPosition(verse: ChumashVerse, aliya: ChumashAliya, lesson: DailyChumashLesson) {
        saveTorahPosition("shnayim_mikra", lesson, verse, aliya)
    }

    fun toggleShnayimMikraAliyaCompleted(lesson: DailyChumashLesson, aliyaIndex: Int) = toggleAliya("shnayim_mikra", lesson, aliyaIndex)

    private fun toggleAliya(track: String, lesson: DailyChumashLesson, aliyaIndex: Int) {
        val date = journalRepository.aliyaDate(lesson, aliyaIndex).toString()
        readingStateManager.setCompleted(track, date, !readingStateManager.isCompleted(track, date))
        updateBookmarks()
    }

    /** Switches between today's aliya and the whole parasha, keeping the reader at its current verse. */
    fun setShnayimMikraScope(scope: String) {
        val lesson = _uiState.value.dailyShnayimMikra
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(shnayimMikraScope = scope),
                selectedShnayimMikraAliyaIndex = if (scope == "week") 0 else lesson?.currentAliyaIndex ?: 1,
                latestShnayimMikraPosition = savedAnchorPosition("shnayim_mikra")
                    ?.takeIf { p -> p.chapterId == lesson?.parashaName } ?: it.latestShnayimMikraPosition
            )
        }
        viewModelScope.launch { prefsRepository.updateShnayimMikraScope(scope) }
    }

    fun setTorahTextMode(mode: String, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch { prefsRepository.updateTorahTextMode(mode, study) }
    }

    fun saveChumashPosition(verse: ChumashVerse, aliya: ChumashAliya, lesson: DailyChumashLesson) {
        saveTorahPosition("chumash", lesson, verse, aliya)
    }

    private fun saveTorahPosition(track: String, lesson: DailyChumashLesson, verse: ChumashVerse, aliya: ChumashAliya) {
        val verseIndex = aliya.verses.indexOfFirst { it.positionId == verse.positionId }
        if (verseIndex < 0) return
        
        // Save using anchor
        readingStateManager.saveAnchor(
            isReaderActive = true,
            track = track,
            chapterId = lesson.parashaName,
            sectionId = "aliya_${aliya.aliyaIndex}",
            chapterNumber = aliya.aliyaIndex,
            halachaId = verse.positionId,
            halachaIndex = verseIndex,
            scrollOffsetFraction = 0f,
            studyDate = lesson.date,
            immediateCommit = true,
            label = "פסוק ${verse.verseHebrew}"
        )
        
        updateBookmarks()
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch(NonCancellable) {
            val position = ReadingPositionEntity(
                track = track,
                chapterId = lesson.parashaName,
                sectionId = "aliya_${aliya.aliyaIndex}",
                chapterNumber = aliya.aliyaIndex,
                halachaId = verse.positionId,
                halachaIndex = verseIndex,
                textOffset = 0,
                scrollOffsetFraction = 0f,
                quoteFingerprint = ""
            )
            repository.saveReadingPosition(position)
        }
    }

    fun resumeChumashReading() {
        viewModelScope.launch {
            val pos = savedAnchorPosition("chumash")
            if (pos != null && _uiState.value.dailyChumash?.parashaName == pos.chapterId) {
                openChumashReader(pos.chapterNumber)
            } else {
                openChumashReader()
            }
        }
    }

    fun closeChumashReader() {
        _uiState.update { it.copy(isChumashReaderOpen = false) }
        afterReaderClosed()
    }

    fun selectChumashAliya(index: Int) {
        _uiState.update { it.copy(selectedChumashAliyaIndex = index) }
    }



    fun toggleChumashAliyaCompleted(lesson: DailyChumashLesson, aliyaIndex: Int) = toggleAliya("chumash", lesson, aliyaIndex)

    fun stepSelectedDate(deltaDays: Long) {
        setSelectedStudyDate(_uiState.value.selectedStudyDate.plusDays(deltaDays))
    }

    fun returnToToday() {
        setSelectedStudyDate(_uiState.value.effectiveToday)
    }

    fun toggleDateDrawer() {
        _uiState.update {
            it.copy(
                dateDrawerState = if (it.dateDrawerState == DateDrawerState.EXPANDED)
                    DateDrawerState.COLLAPSED else DateDrawerState.EXPANDED
            )
        }
    }

    fun getHebrewDateForDate(date: LocalDate): String {
        return scheduleEngine.getHebrewDate(date)
    }

    fun setDateDrawerState(state: DateDrawerState) {
        _uiState.update { it.copy(dateDrawerState = state) }
    }

    fun selectHomeTab(tab: HomeTab) {
        if (tab == HomeTab.PODCASTS) return
        if (_uiState.value.selectedTab == tab) return
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == HomeTab.PRAYERS) viewModelScope.launch { prefsRepository.recordPrayersTabVisit() }
    }

    fun setShowEditStudySheet(show: Boolean) {
        _uiState.update { it.copy(showEditStudySheet = show) }
    }

    fun setShowStudyCompletions(show: Boolean) {
        viewModelScope.launch { prefsRepository.updateShowStudyCompletions(show) }
    }

    fun toggleStudyVisibility(studyKey: String) {
        viewModelScope.launch {
            val current = _uiState.value.preferences.visibleStudies.toMutableSet()
            if (current.contains(studyKey)) {
                if (current.size > 1) {
                    current.remove(studyKey)
                }
            } else {
                current.add(studyKey)
            }
            prefsRepository.updateVisibleStudies(current)
        }
    }

    fun setViewingDate(date: LocalDate) {
        setSelectedStudyDate(date)
    }

    fun getLessonForDate(date: LocalDate, track: String = _uiState.value.preferences.selectedTrack): DailyLessonResult? {
        val prefs = _uiState.value.preferences
        val israelZone = ZoneId.of("Asia/Jerusalem")
        val testInstant = date.atTime(12, 0).atZone(israelZone).toInstant()
        return repository.getDailyLesson(
            instant = testInstant,
            zoneId = israelZone,
            track = track,
            dayBoundary = prefs.dayBoundary,
            cityName = prefs.selectedCity
        )
    }

    private val recordingRepository by lazy { com.example.data.speech.RambamRecordingRepository(getApplication()) }

    fun prepareRecordedListening(onReady: (com.example.domain.speech.DailySpeechLesson) -> Unit, onError: (String) -> Unit) {
        val assignment = _uiState.value.activeLesson ?: _uiState.value.dailyLesson ?: run { onError("השיעור היומי עדיין בטעינה"); return }
        viewModelScope.launch {
            try { onReady(recordingRepository.resolve(assignment)) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onError(e.message ?: "לא ניתן לטעון את ההקלטה. בדקו את החיבור ונסו שוב.") }
        }
    }

    fun prepareDailyListening(onReady: (com.example.domain.speech.DailySpeechLesson) -> Unit, onError: (String) -> Unit) {
        val assignment = _uiState.value.activeLesson ?: _uiState.value.dailyLesson
        if (assignment == null || assignment.chapters.isEmpty()) { onError("השיעור היומי עדיין בטעינה. נסו שוב בעוד רגע."); return }
        viewModelScope.launch {
            try {
                val chapters = assignment.chapters.map { scheduled ->
                    val id = "${scheduled.sectionId}_${scheduled.chapterNumber}"
                    val rows = repository.getHalachotForChapterList(id).sortedBy { it.halachaNumber }
                    val chapter = repository.getChapterById(id)
                    check(chapter != null && rows.isNotEmpty() && rows.size == chapter.halachotCount) { "חסר טקסט לאחד מפרקי השיעור. ההקראה לא תדלג עליו." }
                    Triple(id, "${scheduled.sectionNameHebrew}, פרק ${scheduled.chapterNumber}",
                        rows.map { it.textWithNikud.ifBlank { it.textPlain } })
                }
                onReady(com.example.domain.speech.DailySpeechText.lesson(assignment.studyDate, assignment.track, assignment.hebrewDate, chapters))
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { onError(e.message ?: "לא ניתן להכין את השיעור להאזנה.") }
        }
    }

    fun openDailyLesson() {
        val lesson = _uiState.value.dailyLesson ?: return
        viewModelScope.launch { openLesson(lesson) }
    }

    /** Continues at that day's own position, or at its first chapter that is not completed yet. */
    private suspend fun openLesson(lesson: DailyLessonResult) {
        val ids = lesson.chapters.map { "${it.sectionId}_${it.chapterNumber}" }
        if (ids.isEmpty()) return
        // Claim the screen first: a preference write while the text loads must not switch the track.
        _uiState.update { it.copy(activeLesson = lesson) }
        observeCompletionsForDate(lesson.track, lesson.studyDate)
        val completed = repository.getCompletionsForDate(lesson.track, lesson.studyDate).first().map { it.chapterId }.toSet()
        _uiState.update { it.copy(completedChapterIds = completed) }
        val saved = savedAnchorPosition(lesson.track, lesson.studyDate)?.takeIf { it.chapterId in ids }
        openChapter(saved?.chapterId ?: ids.firstOrNull { it !in completed } ?: ids.first(),
            saved?.halachaIndex ?: -1, saved?.textOffset ?: 0, lesson)
    }

    fun selectDateAndOpenLesson(date: LocalDate) {
        setViewingDate(date)
        openDailyLesson()
    }

    fun resumeLastReading() {
        val pos = _uiState.value.latestPosition
        if (pos != null) {
            when (pos.track) {
                "chumash" -> {
                    openChumashReader(pos.chapterNumber)
                }
                "shnayim_mikra" -> {
                    openShnayimMikraReader(pos.chapterNumber)
                }
                "tehillim" -> {
                    openTehillimReader(true)
                }
                "tanya" -> {
                    openTanyaReader(true)
                }
                else -> {
                    openChapter(pos.chapterId, pos.halachaIndex, pos.textOffset)
                }
            }
        } else {
            openDailyLesson()
        }
    }

    fun openChapter(
        chapterId: String,
        targetHalachaIndex: Int = -1,
        targetTextOffset: Int = 0,
        lesson: DailyLessonResult? = _uiState.value.activeLesson ?: _uiState.value.dailyLesson
    ) {
        viewModelScope.launch {
            val chapter = repository.getChapterById(chapterId)
            if (chapter == null) {
                _uiState.update { it.copy(noticeMessage = "התוכן למסלול זה אינו זמין כעת",
                    activeLesson = it.activeLesson.takeIf { _ -> it.activeChapter != null }) }
                return@launch
            }
            val halachot = repository.getHalachotForChapterList(chapterId)
            val section = _uiState.value.allSections.find { it.sectionId == chapter.sectionId }

            // Continuous multi-chapter lesson support
            val dailyLesson = lesson
            val isPartOfLesson = dailyLesson?.chapters?.any { "${it.sectionId}_${it.chapterNumber}" == chapterId } == true

            val chaptersList = mutableListOf<ReaderChapterData>()
            if (isPartOfLesson && dailyLesson != null && dailyLesson.chapters.size > 1) {
                for (sch in dailyLesson.chapters) {
                    val chId = "${sch.sectionId}_${sch.chapterNumber}"
                    val chEntity = repository.getChapterById(chId)
                    if (chEntity != null) {
                        val chHalachot = repository.getHalachotForChapterList(chId)
                        val sec = _uiState.value.allSections.find { it.sectionId == chEntity.sectionId }
                        val isDone = _uiState.value.completedChapterIds.contains(chId)
                        chaptersList.add(
                            ReaderChapterData(
                                chapter = chEntity,
                                section = sec,
                                halachot = chHalachot,
                                isCompleted = isDone
                            )
                        )
                    }
                }
            } else {
                chaptersList.add(
                    ReaderChapterData(
                        chapter = chapter,
                        section = section,
                        halachot = halachot,
                        isCompleted = _uiState.value.completedChapterIds.contains(chapterId)
                    )
                )
            }

            val track = lesson?.track ?: _uiState.value.preferences.selectedTrack
            val studyDate = lesson?.studyDate ?: selectedStudyDateKey()
            val anchor = readingStateManager.getSavedAnchor(track, studyDate)
            val effectiveSavedPos = if (anchor != null && anchor.chapterId == chapterId) {
                ReadingPositionEntity(
                    track = track,
                    chapterId = chapterId,
                    sectionId = chapter.sectionId,
                    chapterNumber = chapter.chapterNumber,
                    halachaId = anchor.halachaId,
                    halachaIndex = anchor.halachaIndex,
                    textOffset = 0,
                    scrollOffsetFraction = anchor.scrollOffsetFraction,
                    quoteFingerprint = halachot.getOrNull(anchor.halachaIndex)?.quoteFingerprint ?: "",
                    contentVersion = "2026.09",
                    updatedAt = anchor.updatedAt
                )
            } else null

            val posToUse = if (targetHalachaIndex >= 0 && targetHalachaIndex in halachot.indices) {
                effectiveSavedPos?.copy(halachaIndex = targetHalachaIndex, textOffset = targetTextOffset) ?: ReadingPositionEntity(
                    track = track,
                    chapterId = chapterId,
                    sectionId = chapter.sectionId,
                    chapterNumber = chapter.chapterNumber,
                    halachaId = halachot.getOrNull(targetHalachaIndex)?.id ?: "${chapterId}_${targetHalachaIndex + 1}",
                    halachaIndex = targetHalachaIndex,
                    textOffset = targetTextOffset,
                    scrollOffsetFraction = 0f,
                    quoteFingerprint = halachot.getOrNull(targetHalachaIndex)?.quoteFingerprint ?: "",
                    contentVersion = "2026.09",
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                effectiveSavedPos
            }

            val targetHalachaIdx = posToUse?.halachaIndex ?: 0

            // Check completion
            chapterCompletionJob?.cancel()
            chapterCompletionJob = viewModelScope.launch {
                repository.getCompletion(track, chapterId, studyDate).collectLatest { completion ->
                    _uiState.update { it.copy(isCurrentChapterCompleted = completion != null) }
                }
            }

            prefsRepository.setLastOpenedChapterId(chapterId)

            val halachaLetter = HebrewNumberFormatter.toHebrewNumeral(targetHalachaIdx + 1)
            _uiState.update {
                it.copy(
                    activeLesson = lesson,
                    activeChapter = chapter,
                    activeSection = section,
                    activeHalachot = halachot,
                    activeChaptersList = chaptersList,
                    activeReadingPosition = posToUse,
                    latestPosition = posToUse ?: it.latestPosition,
                    latestChapter = chapter,
                    latestHalachaTitle = "${chapter.chapterHebrew} · הלכה $halachaLetter"
                )
            }
        }
    }

    fun closeReader() {
        autoSaveJob?.cancel()
        chapterCompletionJob?.cancel()
        readingStateManager.setReaderActive(false)
        val wasOpen = _uiState.value.activeChapter != null
        _uiState.update {
            it.copy(
                activeLesson = null,
                activeChapter = null,
                activeSection = null,
                activeHalachot = emptyList(),
                activeChaptersList = emptyList(),
                activeReadingPosition = null
            )
        }
        if (wasOpen) _uiState.value.dailyLesson?.let { observeCompletionsForDate(it.track, it.studyDate) }
        afterReaderClosed()
    }

    private fun afterReaderClosed() {
        updateBookmarks()
        refreshJournal()
        checkAndUpdateCurrentDate()
    }

    /**
     * Debounced atomic save of reading position anchor:
     * {workId, sectionId, chapter, halachaId, textOffset, scrollOffsetFraction}
     */
    fun onScrollPositionChanged(
        chapterId: String,
        halachaIndex: Int,
        scrollOffsetFraction: Float,
        lesson: DailyLessonResult? = _uiState.value.activeLesson
    ) {
        // A late write from a lesson that is no longer on screen belongs to that lesson only.
        if (_uiState.value.activeLesson?.let { it.track to it.studyDate } != lesson?.let { it.track to it.studyDate }) return
        val studyDate = lesson?.studyDate ?: selectedStudyDateKey()
        val chapter = _uiState.value.activeChaptersList.find { it.chapter.id == chapterId }?.chapter
            ?: _uiState.value.activeChapter ?: return
        val halachot = _uiState.value.activeChaptersList.find { it.chapter.id == chapterId }?.halachot
            ?: _uiState.value.activeHalachot
        if (halachot.isEmpty()) return
        val safeIndex = halachaIndex.coerceIn(0, halachot.lastIndex)
        val halacha = halachot[safeIndex]
        val track = lesson?.track ?: _uiState.value.preferences.selectedTrack

        // Synchronous disk write of anchor to ensure survival of sudden kill
        readingStateManager.saveAnchor(
            isReaderActive = true,
            track = track,
            chapterId = chapter.id,
            sectionId = chapter.sectionId,
            chapterNumber = chapter.chapterNumber,
            halachaId = halacha.id,
            halachaIndex = safeIndex,
            scrollOffsetFraction = scrollOffsetFraction,
            studyDate = studyDate,
            immediateCommit = true,
            label = "${chapter.chapterHebrew}, הלכה ${HebrewNumberFormatter.toHebrewNumeral(safeIndex + 1, true)}"
        )

        updateBookmarks()
        val halachaLetter = HebrewNumberFormatter.toHebrewNumeral(safeIndex + 1)
        _uiState.update {
            it.copy(
                latestHalachaTitle = "${chapter.chapterHebrew} · הלכה $halachaLetter",
                latestChapter = chapter,
                activeChapter = chapter
            )
        }

        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch(NonCancellable) {
            val position = ReadingPositionEntity(
                track = track,
                chapterId = chapter.id,
                sectionId = chapter.sectionId,
                chapterNumber = chapter.chapterNumber,
                halachaId = halacha.id,
                halachaIndex = safeIndex,
                textOffset = 0,
                scrollOffsetFraction = scrollOffsetFraction,
                quoteFingerprint = halacha.quoteFingerprint,
                contentVersion = "2026.09",
                updatedAt = System.currentTimeMillis()
            )
            repository.saveReadingPosition(position)
            _uiState.update {
                it.copy(
                    activeReadingPosition = position,
                    latestPosition = position
                )
            }
        }
    }

    fun onScrollPositionChanged(
        halachaIndex: Int,
        scrollOffsetFraction: Float
    ) {
        val currentChId = _uiState.value.activeChapter?.id ?: return
        onScrollPositionChanged(currentChId, halachaIndex, scrollOffsetFraction)
    }

    /**
     * Immediate (non-debounced) save of reading position anchor,
     * invoked on lifecycle pause/stop/dispose to ensure zero position loss.
     */
    fun saveReadingPositionImmediate(
        chapterId: String,
        halachaIndex: Int,
        scrollOffsetFraction: Float,
        lesson: DailyLessonResult? = _uiState.value.activeLesson
    ) {
        // A late write from a lesson that is no longer on screen belongs to that lesson only.
        if (_uiState.value.activeLesson?.let { it.track to it.studyDate } != lesson?.let { it.track to it.studyDate }) return
        val studyDate = lesson?.studyDate ?: selectedStudyDateKey()
        val chapter = _uiState.value.activeChaptersList.find { it.chapter.id == chapterId }?.chapter
            ?: _uiState.value.activeChapter ?: return
        val halachot = _uiState.value.activeChaptersList.find { it.chapter.id == chapterId }?.halachot
            ?: _uiState.value.activeHalachot
        if (halachot.isEmpty()) return
        val safeIndex = halachaIndex.coerceIn(0, halachot.lastIndex)
        val halacha = halachot[safeIndex]
        val track = lesson?.track ?: _uiState.value.preferences.selectedTrack

        // Synchronous disk write with commit() - guaranteed before process termination
        readingStateManager.saveAnchor(
            isReaderActive = true,
            track = track,
            chapterId = chapter.id,
            sectionId = chapter.sectionId,
            chapterNumber = chapter.chapterNumber,
            halachaId = halacha.id,
            halachaIndex = safeIndex,
            scrollOffsetFraction = scrollOffsetFraction,
            studyDate = studyDate,
            immediateCommit = true,
            label = "${chapter.chapterHebrew}, הלכה ${HebrewNumberFormatter.toHebrewNumeral(safeIndex + 1, true)}"
        )

        updateBookmarks()
        val halachaLetter = HebrewNumberFormatter.toHebrewNumeral(safeIndex + 1)
        _uiState.update {
            it.copy(
                latestHalachaTitle = "${chapter.chapterHebrew} · הלכה $halachaLetter",
                latestChapter = chapter,
                activeChapter = chapter
            )
        }

        autoSaveJob?.cancel()
        viewModelScope.launch(NonCancellable) {
            val position = ReadingPositionEntity(
                track = track,
                chapterId = chapter.id,
                sectionId = chapter.sectionId,
                chapterNumber = chapter.chapterNumber,
                halachaId = halacha.id,
                halachaIndex = safeIndex,
                textOffset = 0,
                scrollOffsetFraction = scrollOffsetFraction,
                quoteFingerprint = halacha.quoteFingerprint,
                contentVersion = "2026.09",
                updatedAt = System.currentTimeMillis()
            )
            repository.saveReadingPosition(position)
            _uiState.update {
                it.copy(
                    activeReadingPosition = position,
                    latestPosition = position
                )
            }
        }
    }

    fun saveReadingPositionImmediate(
        halachaIndex: Int,
        scrollOffsetFraction: Float
    ) {
        val currentChId = _uiState.value.activeChapter?.id ?: return
        saveReadingPositionImmediate(currentChId, halachaIndex, scrollOffsetFraction)
    }

    fun markChapterCompleted(chapterId: String) {
        viewModelScope.launch {
            val lesson = _uiState.value.activeLesson ?: _uiState.value.dailyLesson ?: return@launch
            val track = lesson.track
            val studyDate = lesson.studyDate
            val previous = repository.getCompletionsForDate(track, studyDate).first()
            if (previous.any { it.chapterId == chapterId }) {
                repository.removeChapterCompletion(track, chapterId, studyDate)
            } else {
                repository.setChapterCompleted(track, chapterId, studyDate)
                history.markStarted(track, studyDate)
            }
            val completed = repository.getCompletionsForDate(track, studyDate).first().map { it.chapterId }.toSet()
            val lessonChapters = lesson.chapters
            readingStateManager.setCompleted(track, studyDate, lessonChapters.isNotEmpty() &&
                lessonChapters.all { "${it.sectionId}_${it.chapterNumber}" in completed })
            updateBookmarks()
        }
    }

    fun goToNextChapter() {
        val active = _uiState.value.activeChapter ?: return
        viewModelScope.launch {
            val next = repository.getNextChapter(active.id)
            if (next != null) {
                openChapter(next.id)
            } else {
                _uiState.update { it.copy(noticeMessage = "הגעת לסוף משנה תורה!") }
            }
        }
    }

    fun goToPreviousChapter() {
        val active = _uiState.value.activeChapter ?: return
        viewModelScope.launch {
            val prev = repository.getPreviousChapter(active.id)
            if (prev != null) {
                openChapter(prev.id)
            }
        }
    }

    fun selectTrack(track: String) {
        viewModelScope.launch {
            prefsRepository.updateTrack(track)
        }
    }

    fun openRambamTrack(track: String) {
        require(track == "one" || track == "three")
        viewModelScope.launch {
            prefsRepository.updateTrack(track)
            _uiState.update { it.copy(preferences = it.preferences.copy(selectedTrack = track)) }
            refreshDailyLesson()
            openDailyLesson()
        }
    }

    fun setDayBoundary(boundary: String) {
        viewModelScope.launch {
            prefsRepository.updateDayBoundary(boundary)
        }
    }

    fun setCity(city: String) {
        viewModelScope.launch {
            prefsRepository.updateCity(city)
        }
    }

    fun setFontSize(sizeSp: Float, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch {
            prefsRepository.updateFontSize(sizeSp, study)
        }
    }

    fun setLetterSpacing(value: Float, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch { prefsRepository.updateLetterSpacing(value, study) }
    }

    fun setLineSpacing(multiplier: Float, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch {
            prefsRepository.updateLineSpacing(multiplier, study)
        }
    }

    fun setTanyaBookView(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.updateTanyaBookView(enabled) }
    }

    fun setTanyaBookNikud(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.updateTanyaBookNikud(enabled) }
    }

    fun setFontFamily(family: String, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch {
            prefsRepository.updateFontFamily(family, study)
        }
    }

    fun toggleShowNikud(show: Boolean, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch {
            prefsRepository.updateShowNikud(show, study)
        }
    }

    fun setTehillimShowNikud(show: Boolean, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch {
            prefsRepository.updateTehillimShowNikud(show, study)
        }
    }

    fun setReaderTheme(theme: String, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch {
            prefsRepository.updateReaderTheme(theme, study)
        }
    }

    fun setKeepScreenOn(keep: Boolean, study: ReaderDisplayStudy? = null) {
        viewModelScope.launch {
            prefsRepository.updateKeepScreenOn(keep, study)
        }
    }

    fun setShowAttribution(show: Boolean) {
        _uiState.update { it.copy(showAttributionDialog = show) }
    }

    fun setSharedReaderDisplay(shared: Boolean) {
        viewModelScope.launch { prefsRepository.updateSharedReaderDisplay(shared) }
    }

    fun setShowSettings(show: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = show) }
    }

    fun setShowDatePicker(show: Boolean) {
        _uiState.update { it.copy(showDatePickerDialog = show) }
    }

    fun clearNotice() {
        _uiState.update { it.copy(noticeMessage = null) }
    }
}
