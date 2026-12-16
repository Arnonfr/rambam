package com.example.domain.journal

import com.example.data.local.StudyDayRecord
import com.example.data.local.StudyEnrollment
import com.example.data.local.StudyHistoryStore
import java.time.LocalDate

enum class StudyDayStatus { NO_RECORD, NOT_STARTED, PARTIAL, COMPLETED }

data class JournalDaySummary(
    val date: LocalDate,
    /** Tracks still owed, in home-screen order. Never filled for a day without documentation. */
    val remaining: List<String>,
    val completed: List<String>,
    val allDone: Boolean,
    val documented: Boolean
)

data class JournalStudy(
    val track: String,
    val title: String,
    val subtitle: String,
    val status: StudyDayStatus,
    val resumeText: String? = null
)

/** Previous state of the days that one journal action changed. */
data class JournalUndo(val date: LocalDate, val message: String, val days: List<DaySnapshot>) {
    data class DaySnapshot(val track: String, val record: StudyDayRecord?, val chapterIds: Set<String>)
}

data class StudyJournalState(
    val month: HebrewMonth,
    val selectedDate: LocalDate,
    /** Where the home screen was when the journal was opened. */
    val homeDate: LocalDate,
    val summaries: Map<LocalDate, JournalDaySummary> = emptyMap(),
    val studies: List<JournalStudy> = emptyList(),
    val opening: Boolean = false,
    val undo: JournalUndo? = null
)

/** Lessons that were begun on earlier days and are still waiting. */
data class UnfinishedStudies(val count: Int, val latestDate: LocalDate, val onlyYesterday: Boolean) {
    val text: String get() = when {
        onlyYesterday && count == 1 -> "נותר שיעור אחד להשלמה מאתמול"
        onlyYesterday -> "נותרו $count שיעורים להשלמה מאתמול"
        count == 1 -> "שיעור אחד להמשך"
        else -> "$count שיעורים להמשך"
    }
}

object StudyJournalRules {
    fun tracksOf(visibleStudies: Set<String>): Set<String> =
        visibleStudies.map { it.removePrefix("rambam_") }.filter { it in StudyHistoryStore.TRACKS }.toSet()

    fun enrolledOn(date: LocalDate, today: LocalDate, enrollments: List<StudyEnrollment>): Set<String> =
        if (date > today) emptySet() else enrollments.filter { date.toString() in it }.map { it.track }.toSet()

    /** Days before the history began show the current list, so they can be marked by hand. */
    fun tracksFor(date: LocalDate, today: LocalDate, records: List<StudyDayRecord>,
        enrollments: List<StudyEnrollment>, visible: Set<String>): List<String> {
        val owed = enrolledOn(date, today, enrollments).ifEmpty { visible }
        val known = records.filter { it.isCompleted || it.isPartial }.map { it.track }
        return StudyHistoryStore.TRACKS.filter { it in owed || it in known }
    }

    fun summary(date: LocalDate, today: LocalDate, records: List<StudyDayRecord>,
        enrollments: List<StudyEnrollment>, visible: Set<String>): JournalDaySummary {
        val enrolled = enrolledOn(date, today, enrollments)
        val completed = records.filter { it.isCompleted }.map { it.track }.toSet()
        val partial = records.filter { it.isPartial }.map { it.track }.toSet()
        val owed = when {
            date > today -> emptySet()
            enrolled.isNotEmpty() -> enrolled + partial
            else -> partial
        } - completed
        val expected = enrolled.ifEmpty { visible }
        return JournalDaySummary(date,
            remaining = StudyHistoryStore.TRACKS.filter { it in owed },
            completed = StudyHistoryStore.TRACKS.filter { it in completed },
            allDone = expected.isNotEmpty() && completed.containsAll(expected) && owed.isEmpty(),
            documented = enrolled.isNotEmpty() || completed.isNotEmpty() || partial.isNotEmpty())
    }

    fun status(date: LocalDate, today: LocalDate, record: StudyDayRecord?, enrolled: Boolean): StudyDayStatus = when {
        record?.isCompleted == true -> StudyDayStatus.COMPLETED
        record?.isPartial == true -> StudyDayStatus.PARTIAL
        enrolled || date >= today || record?.completed == false -> StudyDayStatus.NOT_STARTED
        else -> StudyDayStatus.NO_RECORD
    }

    fun resumeText(label: String): String = if (label.isBlank()) "המשך מהמקום שעצרת" else "המשך מ$label"

    fun unfinished(records: List<StudyDayRecord>, today: LocalDate, visible: Set<String>): UnfinishedStudies? {
        val waiting = records.filter { it.isPartial && it.track in visible && it.studyDate < today.toString() }
        if (waiting.isEmpty()) return null
        val latest = LocalDate.parse(waiting.maxOf { it.studyDate })
        val yesterday = today.minusDays(1).toString()
        return UnfinishedStudies(waiting.size, latest, waiting.all { it.studyDate == yesterday })
    }
}
