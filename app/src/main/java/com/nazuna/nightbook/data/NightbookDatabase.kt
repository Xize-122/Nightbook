package com.nazuna.nightbook.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        NotifLogEntity::class,
        TransactionEntity::class,
        TodoEntity::class,
        DailyReviewEntity::class,
        ChatMessageEntity::class,
        MonthlyStatsEntity::class,
        PhasedReviewEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class NightbookDatabase : RoomDatabase() {
    abstract fun dao(): NightbookDao

    companion object {
        private const val DATABASE_NAME = "nightbook.db"

        /** Adds v0.3 fields/tables without touching any existing row. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE daily_reviews ADD COLUMN reasoningContent TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    "ALTER TABLE daily_reviews ADD COLUMN reviewType TEXT NOT NULL DEFAULT 'DAILY'",
                )
                db.execSQL(
                    "ALTER TABLE todos ADD COLUMN priority TEXT NOT NULL DEFAULT 'MEDIUM'",
                )
                db.execSQL(
                    "ALTER TABLE todos ADD COLUMN firstStepHint TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS chat_messages (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "date TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, " +
                        "reasoningContent TEXT NOT NULL, attachmentLabel TEXT NOT NULL, " +
                        "timestamp INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS monthly_stats (" +
                        "month TEXT NOT NULL, totalExpense REAL NOT NULL, " +
                        "avgScreenMinutes INTEGER NOT NULL, lateNightDays INTEGER NOT NULL, " +
                        "todoCompletionRate REAL NOT NULL, updatedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(month))",
                )
            }
        }

        /** Adds persisted phased reviews; all v2 rows stay untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS phased_reviews (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "startMillis INTEGER NOT NULL, endMillis INTEGER NOT NULL, " +
                        "summary TEXT NOT NULL, reasoningContent TEXT NOT NULL, " +
                        "immediateTasks TEXT NOT NULL, laterTasks TEXT NOT NULL, " +
                        "infoOnly TEXT NOT NULL, modelId TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_phased_reviews_createdAt " +
                        "ON phased_reviews (createdAt)",
                )
            }
        }

        /**
         * Adds AI screening state and the redacted title used by the filter. Existing logs are
         * marked as screened so an upgrade never retroactively deletes historical messages.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notif_logs ADD COLUMN title TEXT NOT NULL DEFAULT ''",
                )
                db.execSQL(
                    "ALTER TABLE notif_logs ADD COLUMN aiScreened INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL("UPDATE notif_logs SET aiScreened = 1")
            }
        }

        @Volatile
        private var instance: NightbookDatabase? = null

        fun get(context: Context): NightbookDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NightbookDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
    }
}
