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
    val available: Boolean = false,
)

/**
 * Reads usage events inside the requested half-open window. Nearby historical events establish the
 * state at the left boundary without adding usage outside the window.
 */
object PhoneStatsCollector {
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
    private const val UNLOCK_COALESCE_MILLIS = 3_000L
    private const val TOP_APP_LIMIT = 5

    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")

    suspend fun collect(
        context: Context,
        start: Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        end: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): PhoneStats = withContext(Dispatchers.IO) {
        collectBlocking(context.applicationContext, start, end, zone)
    }

    private fun collectBlocking(context: Context, start: Long, now: Long, zone: ZoneId): PhoneStats {
        return try {
            if (!hasUsageAccess(context)) return PhoneStats()
            val manager = context.getSystemService(UsageStatsManager::class.java)
                ?: return PhoneStats()

            val events = manager.queryEvents(start - DAY_MILLIS, now) ?: return PhoneStats()
            val timeline = readTimeline(context, events, start, now, zone)
            PhoneStats(
                screenMinutes = timeline.todayScreenMinutes,
                topApps = timeline.topApps,
                firstWakeTime = timeline.firstWakeTime,
                unlockCount = timeline.unlockCount,
                lateNightMinutes = timeline.lateNightMinutes,
                todayScreenMinutes = timeline.todayScreenMinutes,
                available = timeline.available,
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

    private fun readTimeline(
        context: Context, events: UsageEvents, start: Long, end: Long, zone: ZoneId,
    ): EventSnapshot {
        val event = UsageEvents.Event()
        val appMillis = mutableMapOf<String, Long>()
        var foreground: String? = null
        var foregroundAt = start
        var unlockCount = 0
        var lastUnlockSignal = Long.MIN_VALUE
        var firstWakeAt: Long? = null
        var screenOnAt: Long? = null
        var lateNightMillis = 0L
        var screenMillis = 0L
        var activitySeen = false

        fun closeApp(at: Long) {
            val name = foreground ?: return
            if (at > foregroundAt) appMillis[name] = (appMillis[name] ?: 0L) + at - foregroundAt
            foreground = null
        }

        fun closeScreen(at: Long) {
            val opened = screenOnAt ?: return
            if (at > opened) {
                lateNightMillis += overlapWithLateNight(opened, at, zone)
                screenMillis += at - opened
            }
            screenOnAt = null
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val timestamp = event.timeStamp
            if (timestamp >= end) break
            val clipped = maxOf(start, timestamp)
            if (timestamp >= start) activitySeen = true
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    if (screenOnAt == null) screenOnAt = clipped
                    if (timestamp >= start && firstWakeAt == null) firstWakeAt = timestamp
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    closeApp(clipped)
                    closeScreen(clipped)
                }
                UsageEvents.Event.KEYGUARD_HIDDEN -> {
                    if (timestamp >= start && (lastUnlockSignal == Long.MIN_VALUE ||
                            timestamp - lastUnlockSignal > UNLOCK_COALESCE_MILLIS)
                    ) {
                        unlockCount++
                        lastUnlockSignal = timestamp
                    }
                }
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    closeApp(clipped)
                    foreground = event.packageName
                    foregroundAt = clipped
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> if (event.packageName == foreground) closeApp(clipped)
            }
        }
        closeApp(end)
        closeScreen(end)

        val firstWakeTime = firstWakeAt?.let {
            Instant.ofEpochMilli(it).atZone(zone).format(clockFormatter)
        } ?: "--:--"

        return EventSnapshot(
            firstWakeTime = firstWakeTime,
            unlockCount = unlockCount,
            lateNightMinutes = minutes(lateNightMillis).coerceAtLeast(0),
            todayScreenMinutes = minutes(screenMillis),
            topApps = appMillis.entries.sortedByDescending { it.value }.take(TOP_APP_LIMIT)
                .map { (name, duration) -> AppUsage(name, appLabel(context, name), minutes(duration)) },
            available = activitySeen || screenMillis > 0 || appMillis.isNotEmpty(),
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

    private data class EventSnapshot(
        val firstWakeTime: String = "--:--",
        val unlockCount: Int = 0,
        val lateNightMinutes: Int = 0,
        val todayScreenMinutes: Int = 0,
        val topApps: List<AppUsage> = emptyList(),
        val available: Boolean = false,
    )
}
