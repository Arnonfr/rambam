package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/** Everything known about one assignment: a track on the calendar day it belongs to. */
data class StudyDayRecord(
    val track: String,
    val studyDate: String,
    /** null means that nothing was ever recorded; false is an explicit undo. */
    val completed: Boolean? = null,
    /** The learner actually moved through the text. Opening a lesson is not enough. */
    val started: Boolean = false,
    val position: SavedReadingAnchor? = null,
    val label: String = "",
    val updatedAt: Long = 0L
) {
    val isCompleted: Boolean get() = completed == true
    val isPartial: Boolean get() = started && completed != true
}

data class StudyEnrollment(val track: String, val from: String, val until: String?) {
    operator fun contains(date: String): Boolean = date >= from && (until == null || date < until)
}

/**
 * Local study history keyed by (track, study date). It has its own file so that replacing the
 * bundled text database can never delete what the learner did. Writes are synchronous: a position
 * must survive a process that is killed right after the reader is paused.
 */
class StudyHistoryStore private constructor(private val context: Context) :
    SQLiteOpenHelper(context, "study_history.db", null, 1) {

    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes.asStateFlow()
    private fun changed() = _changes.update { it + 1 }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE study_days (track TEXT NOT NULL, study_date TEXT NOT NULL,
            completed INTEGER, started INTEGER NOT NULL DEFAULT 0,
            chapter_id TEXT, section_id TEXT, chapter_number INTEGER, unit_id TEXT, unit_index INTEGER,
            unit_fraction REAL, label TEXT NOT NULL DEFAULT '', position_at INTEGER,
            updated_at INTEGER NOT NULL, PRIMARY KEY (track, study_date))""")
        db.execSQL("CREATE INDEX study_days_by_date ON study_days (study_date)")
        db.execSQL("""CREATE TABLE anchors (content_id TEXT NOT NULL, study_date TEXT NOT NULL,
            json TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY (content_id, study_date))""")
        db.execSQL("""CREATE TABLE enrollments (track TEXT NOT NULL, from_date TEXT NOT NULL,
            until_date TEXT, PRIMARY KEY (track, from_date))""")
        db.execSQL("CREATE TABLE meta (name TEXT PRIMARY KEY, value TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private inline fun <T> transaction(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            return block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    // Study days

    fun record(track: String, date: String): StudyDayRecord? = readableDatabase.rawQuery(
        "SELECT * FROM study_days WHERE track = ? AND study_date = ?", arrayOf(track, date)
    ).use { if (it.moveToFirst()) it.toRecord() else null }

    fun records(from: String, to: String): List<StudyDayRecord> = readableDatabase.rawQuery(
        "SELECT * FROM study_days WHERE study_date BETWEEN ? AND ?", arrayOf(from, to)
    ).use { c -> buildList { while (c.moveToNext()) add(c.toRecord()) } }

    /** Newest position of a track, whichever day it belongs to. */
    fun latestPosition(track: String): StudyDayRecord? = readableDatabase.rawQuery(
        "SELECT * FROM study_days WHERE track = ? AND position_at IS NOT NULL ORDER BY position_at DESC LIMIT 1",
        arrayOf(track)
    ).use { if (it.moveToFirst()) it.toRecord() else null }

    fun savePosition(anchor: SavedReadingAnchor, label: String) {
        transaction { it.mergeDay(anchor.track, anchor.studyDate, anchor.positionValues(label)) }
        changed()
    }

    fun markStarted(track: String, date: String) {
        if (record(track, date)?.started == true) return
        transaction { it.mergeDay(track, date, ContentValues().apply { put("started", 1) }) }
        changed()
    }

    fun setCompleted(track: String, date: String, completed: Boolean) {
        transaction { it.mergeDay(track, date, ContentValues().apply { put("completed", if (completed) 1 else 0) }) }
        changed()
    }

    /** Puts one day back exactly as it was, including the absence of any record. */
    fun restoreDay(track: String, date: String, previous: StudyDayRecord?) {
        transaction { db ->
            if (previous == null) {
                db.delete("study_days", "track = ? AND study_date = ?", arrayOf(track, date))
            } else {
                db.mergeDay(track, date, ContentValues().apply {
                    if (previous.completed == null) putNull("completed") else put("completed", if (previous.completed) 1 else 0)
                    put("started", if (previous.started) 1 else 0)
                })
            }
        }
        changed()
    }

    /** Import never overrides what is already known, so a later undo cannot be revived. */
    fun importCompleted(days: Collection<Pair<String, String>>) {
        if (days.isEmpty()) return
        transaction { db -> days.forEach { (track, date) -> db.importCompleted(track, date) } }
        changed()
    }

    fun importStarted(days: Collection<Pair<String, String>>) {
        if (days.isEmpty()) return
        transaction { db -> days.forEach { (track, date) ->
            db.mergeDay(track, date, ContentValues().apply { put("started", 1) }) } }
        changed()
    }

    private fun SQLiteDatabase.importCompleted(track: String, date: String) {
        insertDay(track, date)
        execSQL("UPDATE study_days SET completed = 1 WHERE track = ? AND study_date = ? AND completed IS NULL",
            arrayOf(track, date))
    }

    private fun SQLiteDatabase.insertDay(track: String, date: String) = execSQL(
        "INSERT OR IGNORE INTO study_days (track, study_date, updated_at) VALUES (?, ?, ?)",
        arrayOf<Any>(track, date, System.currentTimeMillis()))

    private fun SQLiteDatabase.mergeDay(track: String, date: String, values: ContentValues) {
        insertDay(track, date)
        values.put("updated_at", System.currentTimeMillis())
        update("study_days", values, "track = ? AND study_date = ?", arrayOf(track, date))
    }

    private fun SavedReadingAnchor.positionValues(label: String) = ContentValues().also {
        it.put("chapter_id", chapterId); it.put("section_id", sectionId); it.put("chapter_number", chapterNumber)
        it.put("unit_id", halachaId); it.put("unit_index", halachaIndex); it.put("unit_fraction", scrollOffsetFraction)
        it.put("label", label); it.put("position_at", updatedAt)
    }

    private fun Cursor.toRecord(): StudyDayRecord {
        fun col(name: String) = getColumnIndexOrThrow(name)
        val track = getString(col("track"))
        val date = getString(col("study_date"))
        val position = if (isNull(col("position_at"))) null else SavedReadingAnchor(
            isReaderActive = false, track = track, chapterId = getString(col("chapter_id")),
            sectionId = getString(col("section_id")), chapterNumber = getInt(col("chapter_number")),
            halachaId = getString(col("unit_id")), halachaIndex = getInt(col("unit_index")),
            scrollOffsetFraction = getFloat(col("unit_fraction")), studyDate = date, updatedAt = getLong(col("position_at")))
        return StudyDayRecord(track, date, if (isNull(col("completed"))) null else getInt(col("completed")) == 1,
            getInt(col("started")) == 1, position, getString(col("label")), getLong(col("updated_at")))
    }

    // Exact viewport anchors

    fun saveAnchor(contentId: String, date: String, json: String, updatedAt: Long) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO anchors (content_id, study_date, json, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf<Any>(contentId, date, json, updatedAt))
    }

    fun anchor(contentId: String, date: String): String? = readableDatabase.rawQuery(
        "SELECT json FROM anchors WHERE content_id = ? AND study_date = ?", arrayOf(contentId, date)
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    fun latestAnchor(contentId: String): String? = readableDatabase.rawQuery(
        "SELECT json FROM anchors WHERE content_id = ? ORDER BY updated_at DESC LIMIT 1", arrayOf(contentId)
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    fun clearAnchors(contentId: String? = null) {
        writableDatabase.delete("anchors", contentId?.let { "content_id = ?" }, contentId?.let { arrayOf(it) })
    }

    // When each track was part of the learner's list

    fun enrollments(): List<StudyEnrollment> = readableDatabase.rawQuery(
        "SELECT track, from_date, until_date FROM enrollments", null
    ).use { c -> buildList { while (c.moveToNext()) add(StudyEnrollment(c.getString(0), c.getString(1), c.getString(2))) } }

    /** Opens a period for a newly chosen track and closes it when the track leaves the list. */
    fun syncEnrollment(tracks: Set<String>, today: String) {
        val open = enrollments().filter { it.until == null }
        val added = tracks - open.map { it.track }.toSet()
        val removed = open.filter { it.track !in tracks }
        if (added.isEmpty() && removed.isEmpty()) return
        transaction { db ->
            added.forEach { db.execSQL("INSERT OR REPLACE INTO enrollments (track, from_date, until_date) VALUES (?, ?, NULL)",
                arrayOf(it, today)) }
            removed.forEach {
                // Removed on the day it was added: it was never owed.
                if (it.from >= today) db.delete("enrollments", "track = ? AND from_date = ?", arrayOf(it.track, it.from))
                else db.execSQL("UPDATE enrollments SET until_date = ? WHERE track = ? AND from_date = ?",
                    arrayOf(today, it.track, it.from))
            }
        }
        changed()
    }

    // Import bookkeeping

    fun isDone(step: String): Boolean = readableDatabase.rawQuery("SELECT 1 FROM meta WHERE name = ?", arrayOf(step))
        .use { it.moveToFirst() }

    fun markDone(step: String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO meta (name, value) VALUES (?, 'done')", arrayOf(step))
    }

    fun clearStudyDays() {
        transaction { it.delete("study_days", null, null); it.delete("enrollments", null, null) }
        changed()
    }

    /**
     * The previous version kept one completion date and one position per track. Both carry their
     * own date, so they can be attributed safely. The old files are left untouched.
     */
    private fun importPreviousPreferences() {
        if (isDone(PREFERENCES_IMPORT)) return
        val reading = context.getSharedPreferences("rambam_reading_anchor", Context.MODE_PRIVATE)
        val content = context.getSharedPreferences("content_reading_anchors_v2", Context.MODE_PRIVATE)
        transaction { db ->
            TRACKS.forEach { track ->
                reading.getString("completed_$track", null)?.takeIf { DATE.matches(it) }?.let { db.importCompleted(track, it) }
                val date = reading.getString("study_date_$track", null)?.takeIf { DATE.matches(it) }
                val chapter = reading.getString("chapter_id_$track", null)
                if (date != null && chapter != null) {
                    val index = reading.getInt("halacha_index_$track", 0)
                    val fraction = reading.getFloat("offset_fraction_$track", 0f)
                    val anchor = SavedReadingAnchor(false, track, chapter, reading.getString("section_id_$track", "").orEmpty(),
                        reading.getInt("chapter_number_$track", 1), reading.getString("halacha_id_$track", "").orEmpty(),
                        index, fraction, date, reading.getLong("updated_at_$track", 0L))
                    db.importPosition(anchor, index > 0 || fraction > 0f)
                }
            }
            content.all.values.forEach { raw ->
                runCatching {
                    val json = JSONObject(raw as String)
                    val id = json.getString("contentId")
                    val date = json.getString("assignmentDate")
                    db.execSQL("INSERT OR IGNORE INTO anchors (content_id, study_date, json, updated_at) VALUES (?, ?, ?, ?)",
                        arrayOf<Any>(id, date, raw, json.optLong("updatedAt", 0L)))
                    if (id == "sefer_hamitzvot" && DATE.matches(date)) db.importPosition(SavedReadingAnchor(false, "mitzvot",
                        id, json.getString("sectionId"), 0, json.getString("blockId"), json.getInt("blockIndex"), 0f, date,
                        json.optLong("updatedAt", 0L)), json.getInt("blockIndex") > 1)
                }
            }
            db.execSQL("INSERT OR REPLACE INTO meta (name, value) VALUES (?, 'done')", arrayOf(PREFERENCES_IMPORT))
        }
    }

    private fun SQLiteDatabase.importPosition(anchor: SavedReadingAnchor, started: Boolean) {
        val known = rawQuery("SELECT position_at FROM study_days WHERE track = ? AND study_date = ? AND position_at IS NOT NULL",
            arrayOf(anchor.track, anchor.studyDate)).use { it.moveToFirst() }
        if (known) return
        mergeDay(anchor.track, anchor.studyDate, anchor.positionValues("").apply { if (started) put("started", 1) })
    }

    companion object {
        const val PREFERENCES_IMPORT = "import_preferences_v1"
        /** Every track that owes a lesson each day, in the order of the home screen. */
        val TRACKS = listOf("one", "three", "mitzvot", "chumash", "shnayim_mikra", "tanya", "hayom_yom", "tehillim")
        private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

        @Volatile private var instance: StudyHistoryStore? = null

        fun get(context: Context): StudyHistoryStore {
            val app = context.applicationContext
            instance?.takeIf { it.context === app }?.let { return it }
            return synchronized(this) {
                instance?.takeIf { it.context === app } ?: StudyHistoryStore(app).also {
                    it.importPreviousPreferences()
                    instance = it
                }
            }
        }
    }
}
