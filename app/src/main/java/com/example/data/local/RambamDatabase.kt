package com.example.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

@Database(
    entities = [
        ContentSectionEntity::class,
        ChapterEntity::class,
        HalachaEntity::class,
        ReadingPositionEntity::class,
        ChapterCompletionEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class RambamDatabase : RoomDatabase() {
    abstract fun rambamDao(): RambamDao

    companion object {
        private const val TEXT_ASSET = "database/rambam.db"

        @Volatile
        private var INSTANCE: RambamDatabase? = null

        fun getInstance(context: Context): RambamDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    RambamDatabase::class.java,
                    "rambam_study_v2.db"
                )
                .createFromAsset(TEXT_ASSET)
                .addMigrations(addOrderOfPrayer(context.applicationContext))
                .build()
                INSTANCE = instance
                instance
            }
        }

        private fun addOrderOfPrayer(context: Context) = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val assetCopy = File.createTempFile("rambam-text", ".db", context.cacheDir)
                try {
                    context.assets.open(TEXT_ASSET).use { input ->
                        assetCopy.outputStream().use { output -> input.copyTo(output) }
                    }
                    SQLiteDatabase.openDatabase(assetCopy.path, null, SQLiteDatabase.OPEN_READONLY).use { source ->
                        db.execSQL("UPDATE content_sections SET orderIndex = orderIndex + 1 WHERE orderIndex > 11")
                        for (table in listOf("content_sections", "chapters", "halachot")) {
                            source.query(
                                table, null, "sectionId = ?", arrayOf("order_of_prayer"), null, null, null
                            ).use { rows ->
                                check(rows.count > 0) { "Missing order of prayer in bundled $table" }
                                val columns = rows.columnNames.joinToString(", ")
                                val parameters = rows.columnNames.joinToString(", ") { "?" }
                                while (rows.moveToNext()) {
                                    val values = Array<Any?>(rows.columnCount) { rows.getString(it) }
                                    db.execSQL("INSERT INTO $table ($columns) VALUES ($parameters)", values)
                                }
                            }
                        }
                    }
                } finally {
                    assetCopy.delete()
                }
            }
        }
    }
}
