package com.nazuna.nightbook.review

import android.content.Context
import android.util.Log
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.service.NazunaNotifier
import com.nazuna.nightbook.service.NazunaStatus
import com.nazuna.nightbook.service.NightWatchService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex

sealed interface ReviewRunResult {
    data object Success : ReviewRunResult
    data object Busy : ReviewRunResult
    data class Failure(val reason: String) : ReviewRunResult
}

object ReviewScheduler {

    private const val TAG = "ReviewScheduler"
    private val runMutex = Mutex()

    suspend fun runManual(
        context: Context,
        table: TableFileParser.ParsedTable? = null,
    ): ReviewRunResult = execute(context, "manual", table)

    /** Manual review advances the displayed success timestamp only after saving. */
    private suspend fun execute(
        context: Context,
        source: String,
        table: TableFileParser.ParsedTable? = null,
    ): ReviewRunResult {
        if (!runMutex.tryLock()) {
            return ReviewRunResult.Busy
        }
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        try {
            if (table == null) {
                runCatching { NightWatchService.start(app) }
                    .onFailure { Log.w(TAG, "Unable to ensure watch service for review", it) }
            }
            runCatching { NazunaNotifier.refresh(app, NazunaStatus.Reviewing) }
                .onFailure { Log.w(TAG, "Unable to show reviewing notification", it) }

            val outcome = try {
                LlmReviewClient.run(app, attachedTableMd = table?.markdown, tableName = table?.sourceName)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Unexpected review run error ($source)", error)
                ReviewOutcome.Failure("复盘执行失败，请稍后补跑。")
            }

            return when (outcome) {
                is ReviewOutcome.Success -> {
                    if (table == null) prefs.markReviewSucceeded(outcome.windowEndMillis)
                    runCatching {
                        NazunaNotifier.refresh(
                            app,
                            if (table == null) NazunaStatus.ReviewComplete(outcome.totalExpense)
                            else NazunaStatus.AutoSummary("工作表复盘已保存，可在「复盘」页查看。"),
                        )
                    }.onFailure {
                        Log.w(TAG, "Unable to show review-complete notification", it)
                    }
                    ReviewRunResult.Success
                }

                is ReviewOutcome.Failure -> {
                    val reason = outcome.reason.trim().ifBlank { "复盘失败，请稍后补跑。" }
                    if (table == null) prefs.markReviewFailed(reason)
                    restoreStandbyNotification(app, prefs)
                    ReviewRunResult.Failure(reason)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Review scheduler failed ($source)", error)
            val reason = "复盘执行失败，请稍后补跑。"
            if (table == null) prefs.markReviewFailed(reason)
            restoreStandbyNotification(app, prefs)
            return ReviewRunResult.Failure(reason)
        } finally {
            runMutex.unlock()
        }
    }

    private fun restoreStandbyNotification(app: Context, prefs: AppPrefs) {
        runCatching {
            NazunaNotifier.refresh(
                app,
                NazunaStatus.Standby(prefs.todayCounters().watched),
            )
        }.onFailure {
            Log.w(TAG, "Unable to restore standby notification after review failure", it)
        }
    }
}
