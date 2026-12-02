package com.nazuna.nightbook

import android.app.AlarmManager
import android.os.Build
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.BIWEEKLY_REVIEW_SEPARATOR
import com.nazuna.nightbook.data.DailyReviewEntity
import com.nazuna.nightbook.data.SummaryWindowEntity
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.ApiUsageSource
import com.nazuna.nightbook.review.ApiUsageTracker
import com.nazuna.nightbook.review.ScheduleTraceLog
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.review.SummaryScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

@RunWith(AndroidJUnit4::class)
class Storage046Test {
    private suspend fun NightbookDatabase.useDatabase(block: suspend (NightbookDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NightbookDatabase::class.java)

    @Test fun upgradesVersionSevenThroughRoomWithBothNewFields() = runBlocking {
        val name = "migration-7-to-8"
        context.deleteDatabase(name)
        migrations.createDatabase(name, 7).use { db ->
            db.execSQL("INSERT INTO transactions(id,amount,type,merchant,category,channel,status,timestamp,note) " +
                "VALUES (7,18,'EXPENSE','咖啡店','餐饮','现金','CONFIRMED',123,'旧备注')")
            db.execSQL("INSERT INTO summary_windows(id,reportDate,kind,startMillis,endMillis,state) " +
                "VALUES ('old','2026-11-01','FIXED',100,200,'RETRY')")
            db.execSQL("INSERT INTO todos(id,title,domain,status,date) VALUES (8,'旧任务','LIFE','ACTIVE','2026-11-01')")
            db.execSQL("INSERT INTO notif_logs(id,packageName,appName,content,timestamp) VALUES (9,'test','测试','保留',321)")
        }
        migrations.runMigrationsAndValidate(name, 8, true, NightbookDatabase.MIGRATION_7_8).close()
        Room.databaseBuilder(context, NightbookDatabase::class.java, name)
            .addMigrations(NightbookDatabase.MIGRATION_7_8).build().useDatabase { db ->
                val dao = db.dao()
                val tx = requireNotNull(dao.transaction(7))
                assertEquals(18.0, tx.amount, 0.0)
                assertEquals("", tx.itemTitle)
                assertEquals("旧备注", tx.displayTitle())
                assertEquals("旧任务", dao.todo(8)?.title)
                assertEquals("保留", dao.notifLog(9)?.content)
                assertEquals(0, dao.summaryWindow("old")?.retryCount)
                dao.updateTransaction(tx.copy(itemTitle = "拿铁"))
                assertEquals("拿铁", dao.transaction(7)?.displayTitle())
            }
    }

    @Test fun merchantSuggestionsUseConfirmedRowsAndOrderByFrequency() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, NightbookDatabase::class.java).build().useDatabase { db ->
            val dao = db.dao()
            fun bill(title: String, at: Long, merchant: String = "Cafe", status: String = "CONFIRMED") =
                TransactionEntity(amount = 10.0, type = "EXPENSE", merchant = merchant,
                    category = "餐饮", channel = "现金", status = status, timestamp = at, itemTitle = title)
            dao.insertTransaction(bill("冰美式", 1))
            dao.insertTransaction(bill("拿铁", 2))
            dao.insertTransaction(bill("冰美式", 3, "另一店"))
            dao.insertTransaction(bill("", 4))
            dao.insertTransaction(bill("待确认", 5, status = "PENDING"))
            dao.insertTransaction(bill("水电费", 6, "供电公司"))
            assertEquals("拿铁", dao.latestItemTitleForMerchant(" cafe "))
            assertNull(dao.latestItemTitleForMerchant("不存在"))
            assertEquals(listOf("冰美式", "水电费", "拿铁"), dao.recentFrequentItemTitles())
            assertEquals(listOf("冰美式"), dao.recentFrequentItemTitles(1))
        }
    }

    @Test fun schedulerSkipsNoiseAndStopsAfterTwoFailedAttempts() = runBlocking {
        val prefs = AppPrefs(context)
        val db = NightbookDatabase.get(context)
        val dao = db.dao()
        val tracker = ApiUsageTracker(context)
        val previousPlan = prefs.summaryPlan
        val previousCursor = prefs.summaryCursor
        val previousLast = prefs.lastAutoSummaryMillis
        val previousConnection = prefs.modelConnection()
        val zone = ZoneId.systemDefault()
        val end = ZonedDateTime.now(zone).minusMinutes(2).truncatedTo(ChronoUnit.MINUTES)
        val start = end.minusMinutes(1)
        val plan = SummaryPlan(daily = false, days = setOf(start.dayOfWeek),
            from = start.toLocalTime(), until = end.toLocalTime(), fixed = setOf(start.toLocalTime()), intervalHours = 1)
        val window = plan.windows(start.toLocalDate(), start.toLocalDate(), zone).single()
        val legacyId = window.id.replaceFirst("FIXED/", "INTERVAL/")
        val timestamp = window.start.toEpochMilli() + 1000
        fun attempts() = tracker.today()[ApiUsageSource.AUTO_REVIEW]?.calls ?: 0
        val sqlite = db.openHelper.writableDatabase
        try {
            sqlite.execSQL("DELETE FROM summary_windows WHERE id IN (?, ?)", arrayOf(window.id, legacyId))
            prefs.summaryPlan = plan
            prefs.summaryCursor = window.start.toEpochMilli()
            prefs.saveModelConnection("https://127.0.0.1:1/v1", "synthetic-local-only")
            val before = attempts()
            val noise = dao.insertNotifLog(NotifLogEntity(packageName = "fixture.046", appName = "测试",
                content = "充电中", timestamp = timestamp))
            dao.insertNotifLog(NotifLogEntity(packageName = "fixture.046", appName = "测试",
                title = "周末促销", content = "满200减50，立即领取优惠券", timestamp = timestamp))
            SummaryScheduler.runDue(context)
            assertEquals("EMPTY", dao.summaryWindow(window.id)?.state)
            assertNull(dao.summaryWindow(window.id)?.reviewId)
            assertEquals(before, attempts())
            assertNotNull(dao.notifLog(noise))

            sqlite.execSQL("DELETE FROM summary_windows WHERE id = ?", arrayOf(window.id))
            prefs.summaryCursor = window.start.toEpochMilli()
            dao.insertNotifLog(NotifLogEntity(packageName = "fixture.046", appName = "测试",
                title = "项目会议改期", content = "收到", timestamp = timestamp))
            SummaryScheduler.runDue(context)
            assertEquals("RETRY", dao.summaryWindow(window.id)?.state)
            assertEquals(1, dao.summaryWindow(window.id)?.retryCount)
            assertEquals(before + 1, attempts())
            SummaryScheduler.runDue(context)
            assertEquals(before + 1, attempts())

            prefs.setSummaryWindowRetryAt(window.id, 0)
            SummaryScheduler.runDue(context)
            assertEquals("FAILED_STOPPED", dao.summaryWindow(window.id)?.state)
            assertEquals(2, dao.summaryWindow(window.id)?.retryCount)
            assertEquals(before + 2, attempts())
            SummaryScheduler.runDue(context)
            assertEquals(before + 2, attempts())

            // A legacy 0.4.6 interval checkpoint with the same coverage already succeeded.
            sqlite.execSQL("DELETE FROM summary_windows WHERE id = ?", arrayOf(window.id))
            dao.saveSummaryWindow(SummaryWindowEntity(
                legacyId, window.reportDate.toString(), "INTERVAL",
                window.start.toEpochMilli(), window.end.toEpochMilli(), "SAVED",
            ))
            prefs.summaryCursor = window.start.toEpochMilli()
            SummaryScheduler.runDue(context)
            assertEquals(before + 2, attempts())
            assertNull(dao.summaryWindow(window.id))
            assertEquals("SAVED", dao.summaryWindow(legacyId)?.state)
        } finally {
            sqlite.execSQL("DELETE FROM summary_windows WHERE id IN (?, ?)", arrayOf(window.id, legacyId))
            sqlite.execSQL("DELETE FROM notif_logs WHERE packageName = ?", arrayOf("fixture.046"))
            prefs.setSummaryWindowRetryAt(window.id, 0)
            prefs.saveModelConnection(previousConnection.baseUrl, previousConnection.key)
            prefs.summaryPlan = previousPlan
            prefs.summaryCursor = previousCursor
            prefs.lastAutoSummaryMillis = previousLast
            SummaryScheduler.scheduleNext(context).join()
        }
    }

    @Test fun registeredAlarmWakesForegroundServiceAndRearms() = runBlocking {
        val alarms = context.getSystemService(AlarmManager::class.java)
        assumeTrue(Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms?.canScheduleExactAlarms() == true)
        val prefs = AppPrefs(context)
        val beforePlan = prefs.summaryPlan
        val beforeCursor = prefs.summaryCursor
        val beforeLast = prefs.lastAutoSummaryMillis
        val db = NightbookDatabase.get(context)
        val zone = ZoneId.systemDefault()
        val end = ZonedDateTime.now(zone).plusSeconds(9).truncatedTo(ChronoUnit.SECONDS)
        val start = end.minusSeconds(1)
        val plan = SummaryPlan(daily = false, from = start.toLocalTime(),
            until = end.toLocalTime(), fixed = setOf(start.toLocalTime()))
        val window = plan.windows(start.toLocalDate(), start.toLocalDate(), zone).single()
        val target = window.end.toEpochMilli()
        try {
            prefs.summaryPlan = plan
            SummaryScheduler.scheduleNext(context).join()
            val traced = withTimeout(35_000L) {
                var record = ScheduleTraceLog(context).recent().firstOrNull { it.scheduledAt == target }
                while (record == null || record.nextAlarmAt <= target || "EMPTY" !in record.outcome) {
                    delay(200)
                    record = ScheduleTraceLog(context).recent().firstOrNull { it.scheduledAt == target }
                }
                record
            }
            assertTrue(traced.receivedAt in (target - 30_000L)..(target + 30_000L))
            assertFalse(traced.outcome.contains("JOB_FALLBACK"))
            assertEquals("EMPTY", db.dao().summaryWindow(window.id)?.state)
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM summary_windows WHERE id = ?", arrayOf(window.id))
            prefs.summaryPlan = beforePlan
            prefs.summaryCursor = beforeCursor
            prefs.lastAutoSummaryMillis = beforeLast
            SummaryScheduler.scheduleNext(context).join()
        }
    }

    @Test fun widerDailyReviewPreservesBiweeklySectionInBothWriteOrders() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, NightbookDatabase::class.java).build().useDatabase { db ->
            val dao = db.dao()
            fun review(date: String, end: Long, body: String, type: String) = DailyReviewEntity(
                date = date, screenMinutes = end.toInt(), unlockCount = 0, firstWakeTime = "",
                lateNightMinutes = 0, totalExpense = 0.0, summary = body, createdAt = end,
                reviewType = type, coverageStart = 0, coverageEnd = end,
            )
            for ((index, dailyFirst) in listOf(false, true).withIndex()) {
                val date = "2026-12-0" + (index + 1)
                val daily = review(date, 200, "全天新正文", "DAILY")
                val biweekly = review(date, 100, "旧正文" + BIWEEKLY_REVIEW_SEPARATOR + "双周趋势", "BIWEEKLY")
                val (first, second) = if (dailyFirst) daily to biweekly else biweekly to daily
                dao.saveNightlyReview(first, emptyList())
                dao.saveNightlyReview(second, emptyList())
                val stored = requireNotNull(dao.dailyReview(date))
                assertEquals("BIWEEKLY", stored.reviewType)
                assertEquals("全天新正文" + BIWEEKLY_REVIEW_SEPARATOR + "双周趋势", stored.summary)
                assertEquals(200L, stored.coverageEnd)
                assertEquals(200, stored.screenMinutes)
            }
        }
    }

}
