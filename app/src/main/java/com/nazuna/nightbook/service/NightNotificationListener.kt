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
import com.nazuna.nightbook.data.NotificationParser
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TransactionDeduplicator
import com.nazuna.nightbook.data.TransactionEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

class NightNotificationListener : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var aiFilterJob: Job? = null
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
        prefs.listenerConnectedAt = System.currentTimeMillis()
        runCatching {
            val counters = prefs.todayCounters()
            NazunaNotifier.refresh(applicationContext, NazunaStatus.Standby(counters.watched))
        }.onFailure { Log.w(TAG, "Listener connected but refresh failed", it) }
        scheduleAiFilter()
    }

    override fun onListenerDisconnected() {
        connected = false
        runCatching { prefs.listenerDisconnectedAt = System.currentTimeMillis() }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val incoming = extract(sbn) ?: return
        serviceScope.launch {
            processMutex.withLock {
                process(incoming)
            }
        }
    }

    override fun onDestroy() {
        connected = false
        serviceScope.cancel()
        super.onDestroy()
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
                postedAt = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            )
        } catch (error: Exception) {
            Log.w(TAG, "Skipped malformed notification payload", error)
            null
        }
    }

    private suspend fun process(incoming: Incoming) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (isPayloadDuplicate(incoming, now)) return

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
            if (payment != null && isRecentPayment(payment.amount, payment.merchant, now)) {
                return
            }

            if (payment != null &&
                !TransactionDeduplicator.shouldAccept(payment.amount, payment.channel, now)
            ) {
                return
            }

            val counters = prefs.recordWatchedNotification()
            val redactedTitle = NotificationParser.redactSensitive(
                incoming.title,
                incoming.body,
            ).text
            dao.insertNotifLog(
                NotifLogEntity(
                    packageName = incoming.packageName,
                    appName = appName,
                    title = redactedTitle,
                    content = analysis.redactedContent,
                    timestamp = incoming.postedAt,
                ),
            )
            scheduleAiFilter()

            if (payment == null) {
                NazunaNotifier.refresh(
                    applicationContext,
                    NazunaStatus.Standby(counters.watched),
                )
                return
            }

            dao.insertTransaction(
                TransactionEntity(
                    amount = payment.amount,
                    type = payment.type,
                    merchant = payment.merchant,
                    category = payment.category,
                    channel = payment.channel,
                    status = "PENDING",
                    timestamp = incoming.postedAt,
                ),
            )
            NazunaNotifier.refresh(
                applicationContext,
                NazunaStatus.BillCaptured(payment.amount, payment.merchant),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Unable to persist notification event", error)
        }
    }

    /**
     * Debounced batch: wait until a burst settles, then assess all new rows and delete only the
     * high-confidence casual/ad results. Unassessed/failed rows stay unscreened.
     */
    private fun scheduleAiFilter() {
        if (!prefs.aiMessageFilterEnabled) return
        if (aiFilterJob?.isActive == true) return
        aiFilterJob = serviceScope.launch {
            try {
                delay(AI_FILTER_DEBOUNCE_MILLIS)
                AiMessageFilter.screenPending(applicationContext, maxBatches = 3)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Listener AI filter failed", error)
            } finally {
                aiFilterJob = null
            }
        }
    }

    /**
     * Deduplicate the same package/title/body payload, not merely the same group title.
     * A three-minute title-only window was swallowing every new group chat message.
     */
    private fun isPayloadDuplicate(incoming: Incoming, now: Long): Boolean {
        recentPayloads.entries.removeAll { now - it.value > PAYLOAD_DEDUPE_MILLIS }
        val key = "${incoming.packageName}\u0000${incoming.title}\u0000${incoming.body}"
        val previous = recentPayloads[key]
        recentPayloads[key] = now
        return previous != null && now - previous < PAYLOAD_DEDUPE_MILLIS
    }

    /** The timestamp is refreshed for every repeated amount+merchant pair, preventing bursts. */
    private fun isRecentPayment(amount: Double, merchant: String, now: Long): Boolean {
        recentPayments.entries.removeAll { now - it.value > PAYMENT_DEDUPE_MILLIS }
        val key = String.format(Locale.US, "%.2f", amount) + "\u0000" + merchant.trim()
        val previous = recentPayments[key]
        recentPayments[key] = now
        return previous != null && now - previous < PAYMENT_DEDUPE_MILLIS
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
        val packageName: String,
        val title: String,
        val body: String,
        val postedAt: Long,
    )

    companion object {
        private const val TAG = "NightNotification"
        private const val PAYLOAD_DEDUPE_MILLIS = 12_000L
        private const val PAYMENT_DEDUPE_MILLIS = 60L * 1000L
        private const val AI_FILTER_DEBOUNCE_MILLIS = 120_000L

        @Volatile
        private var connected = false

        fun isConnected(): Boolean = connected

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
        private val recentPayloads = LinkedHashMap<String, Long>()
        private val recentPayments = LinkedHashMap<String, Long>()
    }
}
