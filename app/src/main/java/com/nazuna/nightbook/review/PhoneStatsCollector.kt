package com.nazuna.nightbook.review

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AppUsage(
    val packageName: String,
    val appName: String,
    val minutes: Int,
)

data class PhoneStats(
    val screenMinutes: Int = 0,
    val topApps: List<AppUsage> = emptyList(),
    val firstWakeTime: String = "--:--",
    val unlockCount: Int = 0,
    val lateNightMinutes: Int = 0,
    val todayScreenMinutes: Int = 0,
)

/**
 * One-shot, zero-polling usage snapshot for the rolling past 24 hours.
 * Call [collect] only when a review is due; it never schedules itself.
 */
object PhoneStatsCollector {
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
    private const val UNLOCK_COALESCE_MILLIS = 3_000L
    private const val TOP_APP_LIMIT = 5

    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")

    suspend fun collect(context: Context): PhoneStats = withContext(Dispatchers.IO) {
        collectBlocking(context.applicationContext)
    }

    private fun collectBlocking(context: Context): PhoneStats {
        val now = System.currentTimeMillis()
        val start = now - DAY_MILLIS
        return try {
            if (!hasUsageAccess(context)) return PhoneStats()
            val manager = context.getSystemService(UsageStatsManager::class.java)
                ?: return PhoneStats()
            val zone = ZoneId.systemDefault()

            val appSnapshot = runCatching {
                readAppUsage(context, manager, start, now)
            }.getOrDefault(AppSnapshot())

            val eventSnapshot = runCatching {
                readTimeline(manager, start, now, zone)
            }.getOrDefault(EventSnapshot())

            PhoneStats(
                screenMinutes = appSnapshot.totalMinutes,
                topApps = appSnapshot.topApps,
                firstWakeTime = eventSnapshot.firstWakeTime,
                unlockCount = eventSnapshot.unlockCount,
                lateNightMinutes = eventSnapshot.lateNightMinutes,
                todayScreenMinutes = eventSnapshot.todayScreenMinutes,
            )
        } catch (_: Exception) {
            PhoneStats()
        }
    }

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        return try {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    private fun readAppUsage(
        context: Context,
        manager: UsageStatsManager,
        start: Long,
        end: Long,
    ): AppSnapshot {
        val totals = HashMap<String, Long>()
        val rows = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
            ?: emptyList()
        for (row in rows) {
            val packageName = row.packageName
            if (packageName.isNullOrBlank()) continue
            val millis = row.totalTimeInForeground.coerceIn(0L, DAY_MILLIS)
            if (millis <= 0L) continue
            totals[packageName] = (totals[packageName] ?: 0L).plus(millis).coerceAtMost(DAY_MILLIS)
        }

        val totalMinutes = minutes(totals.values.sum()).coerceAtMost(24 * 60)
        val topApps = totals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .take(TOP_APP_LIMIT)
            .map { (packageName, millis) ->
                AppUsage(
                    packageName = packageName,
                    appName = appLabel(context, packageName),
                    minutes = minutes(millis).coerceAtLeast(1),
                )
            }
        return AppSnapshot(totalMinutes, topApps)
    }

    private fun readTimeline(
        manager: UsageStatsManager,
        start: Long,
        end: Long,
        zone: ZoneId,
    ): EventSnapshot {
        val events = manager.queryEvents(start, end) ?: return EventSnapshot()
        val event = UsageEvents.Event()

        var unlockCount = 0
        var lastUnlockSignal = Long.MIN_VALUE
        var firstWakeAt: Long? = null
        var screenOnAt: Long? = null
        var lateNightMillis = 0L
        var todayScreenMillis = 0L

        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        val todayEnd = end

        fun closeScreen(at: Long) {
            val opened = screenOnAt ?: return
            if (at > opened) {
                lateNightMillis += overlapWithLateNight(opened, at, zone)
                val todayStart = maxOf(opened, midnight)
                val visibleEnd = minOf(at, todayEnd)
                if (visibleEnd > todayStart) todayScreenMillis += visibleEnd - todayStart
            }
            screenOnAt = null
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val timestamp = event.timeStamp
            if (timestamp !in start..end) continue

            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    if (screenOnAt == null) screenOnAt = timestamp
                    if (timestamp >= midnight) {
                        firstWakeAt = minOf(firstWakeAt ?: timestamp, timestamp)
                    }
                    if (lastUnlockSignal == Long.MIN_VALUE ||
                        timestamp - lastUnlockSignal > UNLOCK_COALESCE_MILLIS
                    ) {
                        unlockCount++
                        lastUnlockSignal = timestamp
                    }
                }

                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    closeScreen(timestamp)
                }

                UsageEvents.Event.KEYGUARD_HIDDEN -> {
                    if (timestamp >= midnight) {
                        firstWakeAt = minOf(firstWakeAt ?: timestamp, timestamp)
                    }
                    if (lastUnlockSignal == Long.MIN_VALUE ||
                        timestamp - lastUnlockSignal > UNLOCK_COALESCE_MILLIS
                    ) {
                        unlockCount++
                        lastUnlockSignal = timestamp
                    }
                }
            }
        }
        closeScreen(end)

        val firstWakeTime = firstWakeAt?.let {
            Instant.ofEpochMilli(it).atZone(zone).format(clockFormatter)
        } ?: "--:--"

        return EventSnapshot(
            firstWakeTime = firstWakeTime,
            unlockCount = unlockCount,
            lateNightMinutes = minutes(lateNightMillis).coerceAtLeast(0),
            todayScreenMinutes = minutes(todayScreenMillis).coerceAtLeast(0),
        )
    }

    private fun overlapWithLateNight(from: Long, to: Long, zone: ZoneId): Long {
        if (to <= from) return 0L
        var total = 0L
        var date = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        val lastDate = Instant.ofEpochMilli(to - 1L).atZone(zone).toLocalDate()
        while (!date.isAfter(lastDate)) {
            val nightStart = date.atTime(0, 0).atZone(zone).toInstant().toEpochMilli()
            val nightEnd = date.atTime(5, 0).atZone(zone).toInstant().toEpochMilli()
            val overlapStart = maxOf(from, nightStart)
            val overlapEnd = minOf(to, nightEnd)
            if (overlapEnd > overlapStart) total += overlapEnd - overlapStart
            date = date.plusDays(1)
        }
        return total
    }

    private fun minutes(millis: Long): Int =
        ((millis + 59_999L) / 60_000L).toInt().coerceAtLeast(0)

    private fun appLabel(context: Context, packageName: String): String = try {
        val manager = context.packageManager
        val info = manager.getApplicationInfo(packageName, 0)
        manager.getApplicationLabel(info).toString().ifBlank { packageName }
    } catch (_: Exception) {
        packageName
    }

    private data class AppSnapshot(
        val totalMinutes: Int = 0,
        val topApps: List<AppUsage> = emptyList(),
    )

    private data class EventSnapshot(
        val firstWakeTime: String = "--:--",
        val unlockCount: Int = 0,
        val lateNightMinutes: Int = 0,
        val todayScreenMinutes: Int = 0,
    )
}
