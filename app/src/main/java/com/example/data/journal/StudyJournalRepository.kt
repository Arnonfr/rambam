package com.example.data.journal

import com.example.data.chumash.ChumashRepository
import com.example.data.local.ChapterCompletionEntity
import com.example.data.local.RambamDao
import com.example.data.local.StudyDayRecord
import com.example.data.local.StudyHistoryStore
import com.example.domain.chumash.DailyChumashLesson
import com.example.domain.journal.*
import com.example.domain.mitzvot.MitzvahAssignmentType
import com.example.domain.mitzvot.SeferHamitzvotSchedule
import com.example.domain.schedule.DailyLessonResult
import com.example.ui.util.HebrewNumberFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The one place that reads and changes the state of a study day, for home, journal and readers. */
class StudyJournalRepository(
    private val history: StudyHistoryStore,
    private val dao: RambamDao,
    private val chumash: ChumashRepository,
    private val rambamLesson: (LocalDate, String) -> DailyLessonResult?
) {
    fun summaries(month: HebrewMonth, today: LocalDate, visible: Set<String>): Map<LocalDate, JournalDaySummary> {
        val records = history.records(month.firstDay.toString(), month.lastDay.toString()).groupBy { it.studyDate }
        val enrollments = history.enrollments()
        return month.days.associateWith {
            StudyJournalRules.summary(it, today, records[it.toString()].orEmpty(), enrollments, visible)
        }
    }

    fun unfinished(today: LocalDate, visible: Set<String>): UnfinishedStudies? =
        StudyJournalRules.unfinished(history.records(today.minusDays(LOOK_BACK_DAYS).toString(), today.toString()), today, visible)

    suspend fun studies(date: LocalDate, today: LocalDate, visible: Set<String>): List<JournalStudy> = withContext(Dispatchers.IO) {
        val records = history.records(date.toString(), date.toString()).associateBy { it.track }
        val enrollments = history.enrollments()
        val enrolled = StudyJournalRules.enrolledOn(date, today, enrollments)
        val torah by lazy { SubtitleHolder() }
        StudyJournalRules.tracksFor(date, today, records.values.toList(), enrollments, visible).map { track ->
            val record = records[track]
            val status = StudyJournalRules.status(date, today, record, track in enrolled)
            val subtitle = when (track) {
                "one", "three" -> rambamSubtitle(track, date, status)
                "mitzvot" -> mitzvotSubtitle(date)
                "chumash", "shnayim_mikra" -> torah.get(date)
                "tehillim" -> "יום ${HebrewNumberFormatter.toHebrewNumeral(HebrewMonth.dayOfMonth(date), true)} בחודש"
                else -> "${HebrewNumberFormatter.toHebrewNumeral(HebrewMonth.dayOfMonth(date), true)} ב${HebrewMonth.monthName(date)}"
            }
            JournalStudy(track, title(track), subtitle, status,
                if (status == StudyDayStatus.PARTIAL) StudyJournalRules.resumeText(record?.label.orEmpty()) else null)
        }
    }

    private inner class SubtitleHolder {
        private var value: String? = null
        suspend fun get(date: LocalDate): String = value ?: (chumash.getDailyChumashLesson(date)
            ?.let { "פרשת ${it.parashaName} · ${it.todayAliya?.aliyaName.orEmpty()}" } ?: "").also { value = it }
    }

    private suspend fun rambamSubtitle(track: String, date: LocalDate, status: StudyDayStatus): String {
        val chapters = rambamLesson(date, track)?.chapters.orEmpty()
        val names = chapters.joinToString(" · ") { "${it.sectionNameHebrew} ${it.chapterHebrew}" }
        if (chapters.size < 2 || status == StudyDayStatus.COMPLETED) return names
        val done = dao.getCompletionsForDateList(track, date.toString()).size
        return if (done == 0) names else "נלמדו $done מתוך ${chapters.size} פרקים · $names"
    }

    private fun mitzvotSubtitle(date: LocalDate): String {
        val first = SeferHamitzvotSchedule.assignmentFor(date)?.items?.firstOrNull() ?: return ""
        return when (first.type) {
            MitzvahAssignmentType.POSITIVE -> "מצוות עשה ${HebrewNumberFormatter.toHebrewNumeral(first.number ?: 0, true)}"
            MitzvahAssignmentType.NEGATIVE -> "מצוות לא תעשה ${HebrewNumberFormatter.toHebrewNumeral(first.number ?: 0, true)}"
            MitzvahAssignmentType.SPECIAL -> first.title.orEmpty()
        }
    }

    private fun chapterIds(track: String, date: LocalDate): List<String> =
        if (track != "one" && track != "three") emptyList()
        else rambamLesson(date, track)?.chapters.orEmpty().map { "${it.sectionId}_${it.chapterNumber}" }

    private suspend fun snapshot(track: String, date: LocalDate) = JournalUndo.DaySnapshot(track,
        history.record(track, date.toString()),
        if (track == "one" || track == "three") dao.getCompletionsForDateList(track, date.toString()).map { it.chapterId }.toSet()
        else emptySet())

    /** Marks or clears the given tracks of one day only, and returns what is needed to undo it. */
    suspend fun setCompleted(tracks: Collection<String>, date: LocalDate, completed: Boolean): List<JournalUndo.DaySnapshot> =
        withContext(Dispatchers.IO) {
            val key = date.toString()
            tracks.map { track ->
                val before = snapshot(track, date)
                val chapters = chapterIds(track, date)
                if (chapters.isNotEmpty()) replaceChapters(track, key, if (completed) chapters.toSet() else emptySet())
                history.setCompleted(track, key, completed)
                before
            }
        }

    suspend fun restore(undo: JournalUndo) = withContext(Dispatchers.IO) {
        val key = undo.date.toString()
        undo.days.forEach { day ->
            if (day.track == "one" || day.track == "three") replaceChapters(day.track, key, day.chapterIds)
            history.restoreDay(day.track, key, day.record)
        }
    }

    private suspend fun replaceChapters(track: String, date: String, ids: Set<String>) =
        dao.replaceCompletionsForDate(track, date, ids.map { ChapterCompletionEntity(track, it, date) })

    /** Each aliya belongs to its own weekday, also when the whole parasha is read at once. */
    fun aliyaDate(lesson: DailyChumashLesson, aliyaIndex: Int): LocalDate =
        LocalDate.parse(lesson.date).plusDays((aliyaIndex - lesson.currentAliyaIndex).toLong())

    fun withCompletion(lesson: DailyChumashLesson, track: String): DailyChumashLesson {
        val done = history.records(aliyaDate(lesson, 1).toString(), aliyaDate(lesson, 7).toString())
            .filter { it.track == track && it.isCompleted }.map { it.studyDate }.toSet()
        val aliyot = lesson.allAliyot.map { it.copy(isCompleted = aliyaDate(lesson, it.aliyaIndex).toString() in done) }
        return lesson.copy(allAliyot = aliyot, completedCount = aliyot.count { it.isCompleted },
            todayAliya = aliyot.firstOrNull { it.aliyaIndex == lesson.currentAliyaIndex })
    }

    /**
     * Completed Rambam chapters already carried their date, and marked aliyot can be matched to
     * the day of that aliya in the current annual cycle. Safe to repeat after an interruption.
     */
    suspend fun importPreviousCompletions(today: LocalDate, completedAliyot: Set<String>) = withContext(Dispatchers.IO) {
        if (!history.isDone(CHAPTERS_IMPORT)) {
            val completed = mutableListOf<Pair<String, String>>()
            val started = mutableListOf<Pair<String, String>>()
            dao.getAllCompletions().groupBy { it.track to it.studyDate }.forEach { (day, rows) ->
                val date = runCatching { LocalDate.parse(day.second) }.getOrNull() ?: return@forEach
                val lesson = chapterIds(day.first, date)
                val done = rows.map { it.chapterId }.toSet()
                when {
                    lesson.isNotEmpty() && done.containsAll(lesson) -> completed.add(day)
                    lesson.any { it in done } -> started.add(day)
                }
            }
            history.importCompleted(completed)
            history.importStarted(started)
            history.markDone(CHAPTERS_IMPORT)
        }
        if (!history.isDone(ALIYOT_IMPORT)) {
            if (completedAliyot.isNotEmpty()) {
                val found = mutableListOf<Pair<String, String>>()
                var date = maxOf(FIRST_RELEASE, today.minusDays(300))
                while (date <= today.plusDays(6)) {
                    chumash.getDailyChumashLesson(date)?.let { lesson ->
                        val key = "${lesson.parashaName}-${lesson.currentAliyaIndex}"
                        if (key in completedAliyot) found.add("chumash" to date.toString())
                        if ("sm:$key" in completedAliyot) found.add("shnayim_mikra" to date.toString())
                    }
                    date = date.plusDays(1)
                }
                history.importCompleted(found)
            }
            history.markDone(ALIYOT_IMPORT)
        }
    }

    companion object {
        const val CHAPTERS_IMPORT = "import_chapters_v1"
        const val ALIYOT_IMPORT = "import_aliyot_v1"
        private const val LOOK_BACK_DAYS = 30L
        private val FIRST_RELEASE = LocalDate.of(2026, 9, 1)

        fun title(track: String): String = when (track) {
            "one" -> "רמב״ם"
            "three" -> "רמב״ם, ג׳ פרקים"
            "mitzvot" -> "ספר המצוות"
            "chumash" -> "חומש"
            "shnayim_mikra" -> "שניים מקרא"
            "tanya" -> "תניא"
            "hayom_yom" -> "היום יום"
            else -> "תהילים"
        }
    }
}
