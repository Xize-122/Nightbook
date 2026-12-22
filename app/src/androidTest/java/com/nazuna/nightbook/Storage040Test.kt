package com.nazuna.nightbook

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nazuna.nightbook.data.*
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.NotificationAssessment
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class Storage040Test {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = "2026-11-24"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NightbookDatabase::class.java)

    @Test fun allPreviousSchemasMigrateAndPreserveRows() {
        for (version in 1..9) {
            val name = "migration-$version"
            context.deleteDatabase(name)
            helper.createDatabase(name, version).use { db ->
                db.execSQL("INSERT INTO transactions(id,amount,type,merchant,category,channel,status,timestamp) " +
                    "VALUES (9,120,'EXPENSE','虚构小店','其他','测试','CONFIRMED',100)")
                db.execSQL("INSERT INTO todos(id,title,domain,status,date) VALUES (3,'旧任务','LIFE','DONE','$date')")
                db.execSQL("INSERT INTO notif_logs(id,packageName,appName,content,timestamp) VALUES (1,'test.example','测试','已脱敏',99)")
            }
            helper.runMigrationsAndValidate(
                name, 10, true,
                NightbookDatabase.MIGRATION_1_2,
                NightbookDatabase.MIGRATION_2_3,
                NightbookDatabase.MIGRATION_3_4,
                NightbookDatabase.MIGRATION_4_5,
                NightbookDatabase.MIGRATION_5_6,
                NightbookDatabase.MIGRATION_6_7,
                NightbookDatabase.MIGRATION_7_8,
                NightbookDatabase.MIGRATION_8_9,
                NightbookDatabase.MIGRATION_9_10,
            ).use { db ->
                db.query("SELECT amount,note,purpose,personalCents,itemTitle FROM transactions WHERE id=9").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(120.0, it.getDouble(0), 0.0)
                    assertEquals("", it.getString(1))
                    assertEquals("PERSONAL", it.getString(2))
                    assertTrue(it.isNull(3))
                    assertEquals("", it.getString(4))
                }
                db.query("SELECT status, completedAt, parentId, similarityNote, deferCount FROM todos WHERE id=3").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("DONE", it.getString(0))
                    assertTrue(it.isNull(1))
                    assertTrue(it.isNull(2))
                    assertTrue(it.isNull(3))
                    assertEquals(0, it.getInt(4))
                }
                db.query("SELECT content,excludedUntil FROM notif_logs WHERE id=1").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("已脱敏", it.getString(0))
                    assertTrue(it.isNull(1))
                }
                db.query("SELECT COUNT(*) FROM dual_profile_entries").use { assertTrue(it.moveToFirst()) }
                db.query("SELECT COUNT(*) FROM night_bgm_logs").use { assertTrue(it.moveToFirst()) }
            }
        }
    }

    @Test fun worksheetReviewsPersistSeparatelyAndDraftsKeepDateAndSimilarity() = runBlocking {
        withDatabase { db ->
            val dao = db.dao()
            val original = task("发送项目周报给客户").copy(status = "DONE")
            val originalId = dao.insertTodo(original)
            val duplicate = original.copy(status = "PENDING", title = "发送项目周报给客户！")
            val similar = duplicate.copy(title = "重新发送项目周报给客户", date = "")
            dao.saveManualStage(stage().copy(tableName = "第一份.xlsx"), listOf(duplicate, similar))
            dao.saveManualStage(stage().copy(tableName = "第二份.xlsx", endMillis = 300), emptyList())
            assertEquals(listOf("第二份.xlsx", "第一份.xlsx"), dao.observePhaseHistory().first().map { it.tableName })
            assertEquals("DONE", dao.todo(originalId)?.status)
            val pending = dao.observePendingTodos().first().single()
            assertEquals("", pending.date)
            assertTrue(pending.similarityNote.orEmpty().contains(original.title))
            assertEquals(1, dao.confirmReviewTodo(pending.id, date))
            assertEquals(date, dao.todo(pending.id)?.date)
            assertEquals("ACTIVE", dao.todo(pending.id)?.status)
            val undated = dao.insertTodo(duplicate.copy(date = ""))
            assertEquals(-1, dao.confirmReviewTodo(undated, date))
            assertEquals("PENDING", dao.todo(undated)?.status)
            assertEquals(1, dao.confirmReviewTodo(undated, "2026-11-30"))
            assertTrue(dao.todo(undated)?.similarityNote.orEmpty().contains(original.title))
        }
    }

    @Test fun largeWorkbookStillIncludesLaterSheetsWithBothStringFormats() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun entry(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
            entry("xl/workbook.xml", """
                <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets><sheet name="排班" sheetId="1" r:id="rId1"/><sheet name="缺页" sheetId="3" r:id="rId3"/><sheet name="交接" sheetId="2" r:id="rId2"/></sheets>
                </workbook>
            """.trimIndent())
            entry("xl/_rels/workbook.xml.rels", """
                <Relationships>
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="/xl/worksheets/sheet3.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet5.xml"/>
                </Relationships>
            """.trimIndent())
            entry("xl/sharedStrings.xml", "<sst><si><r><t>客户</t></r><r><t>交接</t></r></si></sst>")
            val rows = (1..210).joinToString("") { row ->
                "<row><c r=\"A$row\" t=\"inlineStr\"><is><t>排班${"甲".repeat(450)}</t></is></c></row>"
            }
            entry("xl/worksheets/sheet3.xml", "<worksheet><sheetData>$rows</sheetData></worksheet>")
            entry("xl/worksheets/sheet5.xml", """
                <worksheet><sheetData><row><c r="B1" t="s"><v>0</v></c></row></sheetData></worksheet>
            """.trimIndent())
        }
        val parsed = TableFileParser.parseXlsx(output.toByteArray().inputStream(), "合成.xlsx", context.cacheDir)
        assertEquals(listOf("排班", "缺页", "交接"), parsed.sheetNames)
        assertTrue(parsed.markdown.contains("客户交接"))
        assertTrue(parsed.truncated)
        assertTrue(parsed.warnings.any { it.contains("缺页") })
        assertTrue(parsed.markdown.length < 20_000)
    }

    @Test fun smallWorkbookWithZip64DataDescriptorCanBeRead() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write("""
                <worksheet><sheetData><row><c r="A1" t="inlineStr"><is><t>ZIP64 回归</t></is></c></row></sheetData></worksheet>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }
        // Widen the two size fields in the streaming descriptor while keeping its small payload.
        val standard = output.toByteArray()
        val source = ByteBuffer.wrap(standard).order(ByteOrder.LITTLE_ENDIAN)
        val endOfDirectory = standard.size - 22
        val directoryStart = source.getInt(endOfDirectory + 16)
        val descriptor = directoryStart - 16
        assertEquals(0x08074b50, source.getInt(descriptor))
        val archive = ByteBuffer.allocate(standard.size + 8).order(ByteOrder.LITTLE_ENDIAN)
        archive.put(standard, 0, descriptor + 8)
        archive.putLong(source.getInt(descriptor + 8).toLong())
        archive.putLong(source.getInt(descriptor + 12).toLong())
        archive.put(standard, directoryStart, standard.size - directoryStart)
        archive.putShort(4, 45)
        archive.putShort(directoryStart + 8 + 6, 45)
        archive.putInt(endOfDirectory + 8 + 16, directoryStart + 8)

        val parsed = TableFileParser.parseXlsx(archive.array().inputStream(), "zip64.xlsx", context.cacheDir)
        assertEquals(listOf("Sheet1"), parsed.sheetNames)
        assertTrue(parsed.markdown.contains("ZIP64 回归"))
    }

    @Test fun billAndActionRollbackAndDeduplicateAfterRetry() = runBlocking {
        withDatabase { db ->
            val dao = db.dao()
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_action BEFORE INSERT ON todos BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END",
            )
            val row = bill("draft-1")
            val action = task("提醒付款")
            assertTrue(runCatching { dao.saveBillWithTodo(row, action) }.isFailure)
            assertTrue(dao.allTransactions().isEmpty())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_action")
            val id = dao.saveBillWithTodo(row, action)
            assertEquals(id, dao.saveBillWithTodo(row, action))
            assertEquals(1, dao.allTransactions().size)
            assertEquals(1, dao.todosForTransaction(id).size)
        }
    }

    @Test fun stagedResultCannotAdvanceWhenStorageFailsAndRetriesAreIdempotent() = runBlocking {
        withDatabase { db ->
            val dao = db.dao()
            val window = SummaryWindowEntity("FIXED/$date/06:00", date, "FIXED", 100L, 200L, "SAVED")
            val phase = stage()
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_window BEFORE INSERT ON summary_windows BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END",
            )
            assertTrue(runCatching { dao.finishStage(window, phase) }.isFailure)
            assertNull(dao.summaryWindow(window.id))
            assertEquals(0L, dao.countPhasedReviewsInRange(0, 1000))
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_window")
            dao.finishStage(window, phase)
            dao.finishStage(window, phase)
            assertEquals("SAVED", dao.summaryWindow(window.id)?.state)
            assertEquals(1L, dao.countPhasedReviewsInRange(0, 1000))
        }
    }

    @Test fun halfOpenWindowsRetainOldExclusionsForRecovery() = runBlocking {
        withDatabase { db ->
            val dao = db.dao()
            val now = 20 * 86_400_000L
            val excluded = dao.insertNotifLog(notification(1).copy(excludedUntil = now + 48 * 3_600_000L))
            val another = dao.insertNotifLog(notification(2).copy(excludedUntil = now + 200))
            val start = dao.insertNotifLog(notification(now))
            dao.insertNotifLog(notification(now + 1))
            dao.cleanupOldNotifLogs(now + 100)
            assertEquals(setOf(excluded, another), dao.excludedNotifLogs(now + 100).map { it.id }.toSet())
            assertEquals(listOf(start), dao.notifLogsInRange(now, now + 1).map { it.id })
            assertEquals(1, dao.restoreNotifLog(excluded, now + 100))
            assertNull(dao.notifLog(excluded)?.excludedUntil)
            dao.cleanupOldNotifLogs(now + 201)
            assertNull(dao.notifLog(another))
        }
    }

    @Test fun distinctMerchantsSameAmountAndScreenshotMergeAreSafe() = runBlocking {
        withDatabase { db ->
            val dao = db.dao()
            val first = bill("payment-1").copy(merchant = "虚构商户 A", status = "PENDING")
            val second = bill("payment-2").copy(merchant = "虚构商户 B", status = "PENDING")
            assertTrue(dao.captureNotification(notification(50).copy(sourceKey = first.sourceKey), first))
            assertTrue(dao.captureNotification(notification(50).copy(sourceKey = second.sourceKey), second))
            assertFalse(dao.captureNotification(notification(50).copy(sourceKey = first.sourceKey), first))
            val uri = "content://test.example/images/1"
            assertTrue(dao.enqueueScreenshot(ScreenshotEntity(uri, 51)) > 0)
            assertEquals(-1L, dao.enqueueScreenshot(ScreenshotEntity(uri, 51)))
            val id = requireNotNull(dao.transactionBySource("payment-1")).id
            val screenshot = first.copy(status = "CONFIRMED", sourceKey = "screenshot:$uri", note = "已核对")
            assertEquals(id, dao.saveBillWithTodo(screenshot, task("确认收款"), id, uri))
            assertEquals(id, dao.saveBillWithTodo(screenshot, task("确认收款"), id, uri))
            assertEquals(2, dao.allTransactions().size)
            assertEquals("已核对", dao.transaction(id)?.note)
        }
    }

    @Test fun screeningBacklogWithSyntheticModelPreservesImportantEvidence() = runBlocking {
        withDatabase { db ->
            val dao = db.dao()
            val now = 1_000_000L
            repeat(100) { index -> dao.insertNotifLog(notification(100L + index).copy(content = "casual banter $index")) }
            val local = dao.insertNotifLog(notification(50).copy(content = "闲聊".repeat(500) + "明天请提交合同"))
            val acknowledgement = dao.insertNotifLog(notification(51).copy(content = "群友：好的"))
            val first = dao.insertNotifLog(notification(999).copy(content = "bring the blue folder on Friday"))
            val second = dao.insertNotifLog(notification(998).copy(content = "small talk ".repeat(100) + "bring the blue folder on Monday"))
            val expected = mapOf(first to "Friday", second to "Monday")
            val result = AiMessageFilter.evaluatePending(db, "synthetic-model", 8, 0, 1_000, now) { batch ->
                batch.associate { part ->
                    val action = expected[part.id / 1_000_000]?.takeIf { it in part.body }
                    part.id to if (action == null) {
                        NotificationAssessment("CASUAL", true, 0.99, "fixture", emptyList(), emptyList())
                    } else NotificationAssessment("ACTION", false, 0.98, "fixture", listOf(action), listOf("bring folder"))
                }
            }
            val important = listOf(local, acknowledgement, first, second)
            val falseExclusions = important.count { dao.notifLog(it)?.excludedUntil != null }
            val missingFacts = expected.count { (id, day) -> dao.notifLog(id)?.assessment?.contains(day) != true }
            assertEquals(0, falseExclusions)
            assertEquals(0, missingFacts)
            assertEquals(100, result.deleted)
            assertEquals(0, result.skipped)
            assertTrue(result.modelCalls in 4..6)
            android.util.Log.i("NightbookRegression", "fixture=104 important=4 false_exclusions=$falseExclusions " +
                "expected_remote_facts=2 missed_facts=$missingFacts model_calls=${result.modelCalls}")
        }
    }

    @Test fun backupRoundTripLinksAndLegacyRestoreKeepOtherTables() = runBlocking {
        withDatabase { source ->
            withDatabase { restored ->
                val prefs = AppPrefs(context)
                prefs.summaryPlan = SummaryPlan(daily = false, intervalHours = 2)
                prefs.saveModelConnection("https://example.test/v1", "synthetic-key-not-for-export")
                val dao = source.dao()
                val id = dao.saveBillWithTodo(bill("test-1"), task("收回垫款"))
                val parent = dao.todosForTransaction(id).single()
                dao.saveTaskSteps(parent.id, listOf(task("发送回执"), task("发送回执")))
                dao.setTodoStatus(dao.children(parent.id).single().id, "DONE", 200)
                val split = bill("test-split").copy(amount = 120.0, purpose = "SPLIT", personalCents = 4000L)
                val splitId = dao.saveBillWithTodo(split, null)
                dao.saveBillWithTodo(bill("test-settle").copy(type = "INCOME", amount = 35.0, settlesId = splitId), null)
                dao.insertChatMessage(ChatMessageEntity(date = date, role = "assistant", content = "虚构聊天",
                    reasoningContent = "", attachmentLabel = "", timestamp = 500))
                dao.upsertMonthlyStats(MonthlyStatsEntity("2026-11", 130.0, 1, 0, 0.25f, 500))
                dao.finishStage(SummaryWindowEntity("FIXED/1", date, "FIXED", 100, 200, "SAVED"), stage())
                val exported = PortableBackup.export(source, prefs)
                assertFalse(exported.contains("synthetic-key-not-for-export"))
                PortableBackup.restore(restored, prefs, exported)
                val copy = restored.dao()
                assertEquals(3, copy.allTransactions().size)
                assertEquals(200L, requireNotNull(copy.children(parent.id).single().completedAt))
                assertEquals(35.0, copy.settlements(splitId).single().amount, 0.0)
                assertEquals("虚构聊天", copy.chatMessagesForDate(date).single().content)
                assertEquals(130.0, copy.monthlyStats("2026-11")!!.totalExpense, 0.0)
                assertNotNull(copy.summaryWindow("FIXED/1")?.reviewId)
                assertFalse(prefs.summaryPlan.daily)
                val previousBackup = JSONObject(exported)
                val tables = previousBackup.getJSONObject("tables")
                for ((table, field) in listOf("todos" to "similarityNote", "phased_reviews" to "tableName")) {
                    val rows = tables.getJSONArray(table)
                    for (index in 0 until rows.length()) rows.getJSONObject(index).remove(field)
                }
                PortableBackup.restore(restored, prefs, previousBackup.toString())
                assertEquals(3, copy.allTransactions().size)
                val invalid = JSONObject(exported)
                invalid.getJSONObject("tables").getJSONArray("todos").getJSONObject(0).put("transactionId", 888)
                assertTrue(runCatching { PortableBackup.restore(restored, prefs, invalid.toString()) }.isFailure)
                assertEquals(id, copy.todo(parent.id)?.transactionId)
                val legacy = NightbookBackup.encode(NightbookSnapshot(emptyList(), listOf(bill("").copy(id = id)), emptyList(), emptyList()))
                PortableBackup.restore(restored, prefs, legacy)
                assertNull(copy.transaction(id))
                assertEquals(1, copy.allTransactions().size)
                assertEquals(1, copy.chatMessagesForDate(date).size)
                assertNotNull(copy.monthlyStats("2026-11"))
                assertNotNull(copy.summaryWindow("FIXED/1"))
            }
        }
    }

    private suspend fun withDatabase(block: suspend (NightbookDatabase) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, NightbookDatabase::class.java).build()
        try {
            block(db)
        } finally {
            db.close()
        }
    }
    private fun task(title: String) = TodoEntity(title = title, domain = "LIFE", date = date, status = "ACTIVE")
    private fun bill(key: String) = TransactionEntity(amount = 10.0, type = "EXPENSE", merchant = "虚构商户",
        category = "其他", channel = "测试", status = "CONFIRMED", timestamp = 50, sourceKey = key)
    private fun notification(time: Long) = NotifLogEntity(packageName = "test.example", appName = "测试", content = "合成通知", timestamp = time)
    private fun stage() = PhasedReviewEntity(startMillis = 100, endMillis = 200, summary = "样本",
        reasoningContent = "", immediateTasks = "[]", laterTasks = "[]", infoOnly = "[]", modelId = "fake", createdAt = 201)
}
