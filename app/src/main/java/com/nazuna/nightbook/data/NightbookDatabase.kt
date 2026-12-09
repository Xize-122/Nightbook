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
        SummaryWindowEntity::class,
        ScreenshotEntity::class,
        DualProfileEntryEntity::class,
        NightBgmEntity::class,
    ],
    version = 10,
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

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notif_logs ADD COLUMN sourceKey TEXT")
                db.execSQL("ALTER TABLE notif_logs ADD COLUMN excludedUntil INTEGER")
                db.execSQL("ALTER TABLE notif_logs ADD COLUMN assessment TEXT")
                db.execSQL("ALTER TABLE notif_logs ADD COLUMN retryAt INTEGER")
                db.execSQL("CREATE UNIQUE INDEX index_notif_logs_sourceKey ON notif_logs(sourceKey)")
                db.execSQL("ALTER TABLE transactions ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE transactions ADD COLUMN purpose TEXT NOT NULL DEFAULT 'PERSONAL'")
                db.execSQL("ALTER TABLE transactions ADD COLUMN personalCents INTEGER")
                db.execSQL("ALTER TABLE transactions ADD COLUMN settlesId INTEGER")
                db.execSQL("ALTER TABLE transactions ADD COLUMN sourceKey TEXT")
                db.execSQL("CREATE UNIQUE INDEX index_transactions_sourceKey ON transactions(sourceKey)")
                db.execSQL("CREATE INDEX index_transactions_settlesId ON transactions(settlesId)")
                db.execSQL("ALTER TABLE todos ADD COLUMN completedAt INTEGER")
                db.execSQL("ALTER TABLE todos ADD COLUMN parentId INTEGER")
                db.execSQL("ALTER TABLE todos ADD COLUMN transactionId INTEGER")
                db.execSQL("CREATE INDEX index_todos_parentId ON todos(parentId)")
                db.execSQL("CREATE INDEX index_todos_transactionId ON todos(transactionId)")
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN coverageStart INTEGER")
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN coverageEnd INTEGER")
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN sources TEXT")
                db.execSQL("ALTER TABLE phased_reviews ADD COLUMN sources TEXT")
                db.execSQL(
                    "CREATE TABLE summary_windows (id TEXT NOT NULL PRIMARY KEY, reportDate TEXT NOT NULL, " +
                        "kind TEXT NOT NULL, startMillis INTEGER NOT NULL, endMillis INTEGER NOT NULL, " +
                        "state TEXT NOT NULL, reviewId INTEGER)",
                )
                db.execSQL("CREATE INDEX index_summary_windows_endMillis ON summary_windows(endMillis)")
                db.execSQL(
                    "CREATE TABLE screenshot_inbox (uri TEXT NOT NULL PRIMARY KEY, capturedAt INTEGER NOT NULL, " +
                        "state TEXT NOT NULL DEFAULT 'PENDING')",
                )
            }
        }

        @Volatile
        private var instance: NightbookDatabase? = null

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE todos ADD COLUMN similarityNote TEXT")
                db.execSQL("ALTER TABLE phased_reviews ADD COLUMN tableName TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN title TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN userNote TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE phased_reviews ADD COLUMN title TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE phased_reviews ADD COLUMN userNote TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE phased_reviews ADD COLUMN reviewMode TEXT NOT NULL DEFAULT 'PHASED'")
                db.execSQL(
                    "UPDATE phased_reviews SET reviewMode = 'WORKBOOK' " +
                        "WHERE tableName IS NOT NULL AND TRIM(tableName) != ''",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS dual_profile_entries (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        profileSide TEXT NOT NULL,
                        category TEXT NOT NULL,
                        content TEXT NOT NULL,
                        enabled INTEGER NOT NULL DEFAULT 1,
                        weight INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_dual_profile_entries_profileSide_enabled " +
                        "ON dual_profile_entries(profileSide, enabled)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_dual_profile_entries_updatedAt ON dual_profile_entries(updatedAt)",
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN itemTitle TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE summary_windows ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN confirmedAt INTEGER")
                db.execSQL("ALTER TABLE phased_reviews ADD COLUMN confirmedAt INTEGER")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE todos ADD COLUMN deferCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN nightNumber INTEGER")
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN nextPreview TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE daily_reviews ADD COLUMN bloodFlavor TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS night_bgm_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date TEXT NOT NULL,
                        trackTitle TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        appName TEXT NOT NULL,
                        packageName TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_night_bgm_logs_date ON night_bgm_logs(date)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_night_bgm_logs_timestamp ON night_bgm_logs(timestamp)")
            }
        }

        fun get(context: Context): NightbookDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NightbookDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                        MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                        MIGRATION_9_10,
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
