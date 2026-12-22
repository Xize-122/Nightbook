package com.nazuna.nightbook.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightBgmEntity
import com.nazuna.nightbook.data.NotificationParser
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.NightBgmParser
import com.nazuna.nightbook.review.SleepRoomHelper
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TransactionDeduplicator
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.paymentReferenceKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId

class NightNotificationListener : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val appNameCache = HashMap<String, String>()

    private lateinit var prefs: AppPrefs
    private lateinit var dao: NightbookDao

    override fun onCreate() {
        super.onCreate()
        prefs = AppPrefs(applicationContext)
        prefs.listenerServiceCreatedAt = System.currentTimeMillis()
        dao = NightbookDatabase.get(applicationContext).dao()
        serviceScope.launch {
            runCatching { dao.cleanupOldNotifLogs() }
                .onFailure { Log.w(TAG, "Notification log cleanup failed", it) }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        activeInstance = this
        prefs.listenerConnectedAt = System.currentTimeMillis()
        runCatching {
            val counters = prefs.todayCounters()
            NazunaNotifier.refresh(applicationContext, NazunaStatus.Standby(counters.watched))
        }.onFailure { Log.w(TAG, "Listener connected but refresh failed", it) }
    }

    override fun onListenerDisconnected() {
        connected = false
        if (activeInstance === this) activeInstance = null
        runCatching { prefs.listenerDisconnectedAt = System.currentTimeMillis() }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null && tryCaptureMusicBgm(sbn)) return
        if (sbn != null) trySnoozeForSleepRoom(sbn)
        val incoming = extract(sbn) ?: return
        serviceScope.launch {
            processMutex.withLock {
                process(incoming)
            }
        }
    }

    /**
     * Snoozes incoming work notifications while Sleep Room is active regardless of whether the
     * app is in [AppPrefs.notificationWhitelist], matching [snoozeStandingWorkNotifications].
     */
    private fun trySnoozeForSleepRoom(sbn: StatusBarNotification) {
        if (!prefs.sleepRoomActive) return
        val pkg = sbn.packageName.orEmpty()
        if (pkg.isBlank() || pkg == this.packageName) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
        val extras = notification.extras ?: return
        val title = extractTitle(extras)
        val body = extractBody(extras)
        if (!SleepRoomHelper.shouldSnoozeDuringSleep(pkg, title, body)) return
        val duration = SleepRoomHelper.snoozeDurationUntilWake(
            System.currentTimeMillis(),
            prefs.sleepWakeHour,
            prefs.sleepWakeMinute,
        )
        runCatching {
            snoozeNotification(sbn.key, duration)
            prefs.sleepSnoozedCount += 1
        }.onFailure { Log.w(TAG, "Unable to snooze notification in Sleep Room", it) }
    }

    override fun onDestroy() {
        connected = false
        if (activeInstance === this) activeInstance = null
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Intercepts NetEase Cloud Music / Spotify media notifications locally before whitelist
     * and ongoing-flag filters. Music metadata stays strictly in `night_bgm_logs` (0 AI tokens).
     */
    private fun tryCaptureMusicBgm(sbn: StatusBarNotification): Boolean {
        val pkg = sbn.packageName.orEmpty()
        if (!NightBgmParser.isMusicPackage(pkg)) return false
        val extras = sbn.notification?.extras ?: return true
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val rawSub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val parsed = NightBgmParser.parse(pkg, rawTitle, rawText, rawSub) ?: return true
        val now = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val dedupKey = "${parsed.packageName}|${parsed.trackTitle}|${parsed.artist}"
        synchronized(bgmLock) {
            if (dedupKey == lastBgmKey && now - lastBgmAt < BGM_DEDUP_MS) return true
            lastBgmKey = dedupKey
            lastBgmAt = now
        }
        serviceScope.launch {
            runCatching {
                val latest = dao.latestNightBgm()
                if (latest != null && latest.trackTitle == parsed.trackTitle &&
                    latest.artist == parsed.artist && now - latest.timestamp < BGM_DEDUP_MS
                ) {
                    return@runCatching
                }
                val date = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                dao.insertNightBgm(
                    NightBgmEntity(
                        date = date,
                        trackTitle = parsed.trackTitle,
                        artist = parsed.artist,
                        appName = parsed.appName,
                        packageName = parsed.packageName,
                        timestamp = now,
                    ),
                )
            }.onFailure { Log.w(TAG, "Unable to store local BGM track", it) }
        }
        return true
    }

    private fun extract(sbn: StatusBarNotification?): Incoming? {
        if (sbn == null) return null
        val packageName = sbn.packageName
        if (packageName.isBlank() || packageName == this.packageName) return null
        if (!prefs.notificationWhitelist.contains(packageName)) return null

        return try {
            val notification = sbn.notification ?: return null
            val flags = notification.flags
            val isMessage = notification.category == Notification.CATEGORY_MESSAGE
            // Some group-chat apps keep a message notification alive; do not drop it merely
            // because it is ongoing. Foreground-service plumbing is still excluded.
            if (flags and Notification.FLAG_ONGOING_EVENT != 0 && !isMessage) return null
            if (flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return null

            val extras = notification.extras
            val title = extractTitle(extras)
            val body = extractBody(extras)
            if (body.isBlank()) return null

            Incoming(
                packageName = packageName,
                title = title,
                body = body,
                key = sbn.key,
                postedAt = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            )
        } catch (error: Exception) {
            Log.w(TAG, "Skipped malformed notification payload", error)
            null
        }
    }

    private suspend fun process(incoming: Incoming) {
        try {
            val appName = appNameFor(incoming.packageName)
            val analysis = NotificationParser.analyze(
                content = incoming.body,
                title = incoming.title,
                packageName = incoming.packageName,
                appName = appName,
            )

            if (analysis.isVerificationOnly) {
                val counters = prefs.recordBlockedVerification()
                NazunaNotifier.refresh(
                    applicationContext,
                    NazunaStatus.VerificationBlocked(counters.blockedVerification),
                )
                return
            }

            val payment = analysis.payment
            val source = "notification:" + MessageDigest.getInstance("SHA-256")
                .digest("${incoming.key}\u0000${incoming.postedAt}\u0000${incoming.title}\u0000${incoming.body}".toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val redactedTitle = NotificationParser.redactSensitive(incoming.title, incoming.body).text
            val paymentId = Regex("(?:交易单号|交易号)[：: ]*([A-Za-z0-9_-]{12,64})")
                .find(incoming.body)?.groupValues?.get(1)
            val paymentSource = payment?.let { paymentReferenceKey(it.channel, paymentId) } ?: source
            val alreadySeenNotification = dao.notificationBySource(source) != null
            if (alreadySeenNotification) return
            val billAccepted = payment != null &&
                dao.transactionBySource(paymentSource) == null &&
                TransactionDeduplicator.shouldAccept(
                    amount = payment.amount,
                    channel = payment.channel,
                    nowMillis = SystemClock.elapsedRealtime(),
                )
            val transaction = if (billAccepted) {
                TransactionEntity(
                    amount = payment!!.amount,
                    type = payment.type,
                    merchant = payment.merchant,
                    category = payment.category,
                    channel = payment.channel,
                    status = "PENDING",
                    timestamp = incoming.postedAt,
                    sourceKey = paymentSource,
                )
            } else {
                null
            }
            val captured = dao.captureNotification(
                NotifLogEntity(packageName = incoming.packageName, appName = appName, title = redactedTitle,
                    content = analysis.redactedContent, timestamp = incoming.postedAt, sourceKey = source),
                transaction,
            )
            if (!captured) return
            val counters = prefs.recordWatchedNotification()
            if (transaction == null) {
                NazunaNotifier.refresh(applicationContext, NazunaStatus.Standby(counters.watched))
                return
            }
            NazunaNotifier.refresh(
                applicationContext,
                NazunaStatus.BillCaptured(transaction.amount, transaction.merchant),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Unable to persist notification event", error)
        }
    }

    private fun appNameFor(packageName: String): String =
        appNameCache.getOrPut(packageName) {
            NotificationParser.appDisplayName(packageName) ?: run {
                try {
                    val info = packageManager.getApplicationInfo(packageName, 0)
                    packageManager.getApplicationLabel(info).toString().ifBlank { packageName }
                } catch (_: Exception) {
                    packageName
                }
            }
        }

    private fun extractTitle(extras: Bundle): String {
        val candidates = listOf(
            extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE),
            extras.getCharSequence(Notification.EXTRA_TITLE),
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG),
            extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT),
        )
        return candidates.firstOrNull { !it.isNullOrBlank() }?.toString()?.trim().orEmpty()
    }

    private fun extractBody(extras: Bundle): String {
        val direct = listOf(
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            extras.getCharSequence(Notification.EXTRA_TEXT),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT),
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.joinToString("\n") { it.toString() },
        ).firstOrNull { !it.isNullOrBlank() }?.toString()?.trim().orEmpty()
        val messaging = extractMessagingStyle(extras)
        if (messaging.isNotBlank()) return messaging
        return direct
    }

    /**
     * MessagingStyle stores conversation lines in EXTRA_MESSAGES; many group-chat apps leave
     * EXTRA_TEXT empty or only put a group summary there.
     */
    @Suppress("DEPRECATION")
    private fun extractMessagingStyle(extras: Bundle): String {
        val raw = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return ""
        return raw.asSequence()
            .filterIsInstance<Bundle>()
            .mapNotNull { message ->
                val text = message.getCharSequence("text")?.toString()?.trim().orEmpty()
                if (text.isBlank()) return@mapNotNull null
                val sender = message.getCharSequence("sender")?.toString()?.trim().orEmpty()
                if (sender.isBlank()) text else "$sender：$text"
            }
            .toList()
            .takeLast(4)
            .joinToString("\n")
            .trim()
    }

    private data class Incoming(
        val key: String,
        val packageName: String,
        val title: String,
        val body: String,
        val postedAt: Long,
    )

    companion object {
        private const val TAG = "NightNotification"

        @Volatile
        private var connected = false

        @Volatile
        private var activeInstance: NightNotificationListener? = null

        private val bgmLock = Any()
        private var lastBgmKey: String = ""
        private var lastBgmAt: Long = 0L
        private const val BGM_DEDUP_MS = 15 * 60 * 1000L

        fun isConnected(): Boolean = connected

        /** Gently snoozes already-standing work notifications when entering Sleep Room. */
        fun snoozeStandingWorkNotifications(context: Context): Int {
            val listener = activeInstance ?: return 0
            val prefs = AppPrefs(context.applicationContext)
            val duration = SleepRoomHelper.snoozeDurationUntilWake(
                System.currentTimeMillis(),
                prefs.sleepWakeHour,
                prefs.sleepWakeMinute,
            )
            return runCatching {
                val active = listener.activeNotifications ?: return@runCatching 0
                var count = 0
                for (sbn in active) {
                    val pkg = sbn.packageName.orEmpty()
                    if (pkg.isBlank() || pkg == context.packageName) continue
                    val extras = sbn.notification?.extras
                    val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                    val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                    if (SleepRoomHelper.shouldSnoozeDuringSleep(pkg, title, text)) {
                        runCatching {
                            listener.snoozeNotification(sbn.key, duration)
                            count++
                        }
                    }
                }
                if (count > 0) prefs.sleepSnoozedCount += count
                count
            }.getOrDefault(0)
        }

        /** Re-arms the system listener after an APK update or a dropped binder. */
        fun ensureConnected(context: Context) {
            if (connected) return
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(context.applicationContext, NightNotificationListener::class.java),
                )
            }.onFailure { Log.w(TAG, "Unable to request notification listener rebind", it) }
        }

        /**
         * A stronger repair for OEMs that keep the secure setting enabled but never bind this
         * component after an APK update: cycle the service component, then request a rebind.
         */
        fun forceRebind(context: Context) {
            val app = context.applicationContext
            val component = ComponentName(app, NightNotificationListener::class.java)
            val pm = app.packageManager
            runCatching {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
                Handler(Looper.getMainLooper()).postDelayed({
                    runCatching {
                        pm.setComponentEnabledSetting(
                            component,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            PackageManager.DONT_KILL_APP,
                        )
                    }.onFailure { Log.w(TAG, "Unable to re-enable listener component", it) }
                    runCatching {
                        NotificationListenerService.requestRebind(component)
                    }.onFailure { Log.w(TAG, "Unable to rebind listener component", it) }
                }, 700L)
            }.onFailure { Log.w(TAG, "Unable to cycle listener component", it) }
        }

        /** Technical snapshot shown in Settings when the service is not connected. */
        fun diagnostics(context: Context): String {
            val app = context.applicationContext
            val component = ComponentName(app, NightNotificationListener::class.java)
            val pm = app.packageManager
            val info = runCatching { pm.getServiceInfo(component, 0) }.getOrNull()
            val enabledSetting = runCatching {
                pm.getComponentEnabledSetting(component)
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val prefs = AppPrefs(app)
            return "组件=${component.flattenToShortString()}；manifestEnabled=${info?.enabled ?: "未知"}；exported=${info?.exported ?: "未知"}；permission=${info?.permission ?: "未知"}；componentState=$enabledSetting；connected=$connected；serviceStart=${formatTime(prefs.listenerServiceCreatedAt)}；lastConnected=${formatTime(prefs.listenerConnectedAt)}；lastDisconnected=${formatTime(prefs.listenerDisconnectedAt)}"
        }

        private fun formatTime(millis: Long): String {
            if (millis <= 0L) return "无"
            return java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date(millis))
        }

        // Process-wide so a listener rebind does not erase the short anti-spam windows.
        private val processMutex = Mutex()
    }
}
