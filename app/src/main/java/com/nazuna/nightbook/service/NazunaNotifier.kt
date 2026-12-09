package com.nazuna.nightbook.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import com.nazuna.nightbook.MainActivity
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot
import java.util.Locale

/**
 * One quiet ongoing status with three fixed actions plus heads-up moments for bills,
 * screenshots, budgets and review completion. All copy in [NazunaStatus] is exact.
 */
sealed class NazunaStatus(
    val isCritical: Boolean,
    val notificationId: Int,
) {
    abstract val title: String
    abstract val body: String
    val fullText: String get() = "$title$body"

    data class Standby(val count: Int) : NazunaStatus(false, ID_ONGOING) {
        override val title: String = "【七草荠正在屋顶吹风】"
        override val body: String = "今日已盯梢通知 $count 条"
    }

    data class VerificationBlocked(val count: Int) : NazunaStatus(false, ID_ONGOING) {
        override val title: String = "【七草荠正在清理杂鱼】"
        override val body: String = "已屏蔽 $count 条敏感验证码，放心没上传"
    }

    data class BillCaptured(val amount: Double, val merchant: String) : NazunaStatus(true, ID_BILL) {
        override val title: String = "【七草荠正在翻你的钱包】"
        override val body: String =
            "刚记下一笔 ¥${formatAmount(amount)}（${safeMerchant(merchant)}），点我确认"
    }


    data object Reviewing : NazunaStatus(false, ID_ONGOING) {
        override val title: String = "【七草荠正在整理彻夜复盘】"
        override val body: String = "稍等，马上把明天的待办甩给你..."
    }

    data class ReviewComplete(val expense: Double) : NazunaStatus(true, ID_REVIEW_COMPLETE) {
        override val title: String = "【七草荠正在喊你复盘】"
        override val body: String = "过去24小时花了 ¥${formatAmount(expense)}，快确认明天的待办"
    }

    data class AutoSummary(val summary: String) : NazunaStatus(true, ID_AUTO_SUMMARY) {
        override val title: String = "【七草荠替你收了这一段】"
        override val body: String = summary
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(150)
            .ifBlank { "这一段没有新的动静，屋顶风很安静。" }
    }

    data class BudgetWarning(
        val percent: Int,
        val spent: Double,
        val budget: Double,
    ) : NazunaStatus(true, ID_BUDGET) {
        override val title: String = if (percent >= 100) {
            "【七草荠进入贫血保护】"
        } else {
            "【七草荠瞥了一眼血库】"
        }
        override val body: String = if (percent >= 100) {
            "血库见底：本月已用 ¥${formatAmount(spent)} / 预算 ¥${formatAmount(budget)}，后台自动复盘先歇会儿。"
        } else {
            "血库已消耗 80%：本月已用 ¥${formatAmount(spent)} / 预算 ¥${formatAmount(budget)}，省着点喝。"
        }
    }

    companion object {
        const val ID_ONGOING = 7301
        const val ID_BILL = 7302
        const val ID_REVIEW_COMPLETE = 7303
        const val ID_SCREENSHOT = 7304
        const val ID_BUDGET = 7305
        const val ID_AUTO_SUMMARY = 7306
    }
}

object NazunaNotifier {
    private const val CHANNEL_QUIET = "nazuna_night_quiet"
    private const val CHANNEL_CRITICAL = "nazuna_night_critical"
    private const val REQUEST_OPEN_APP = 7401
    private const val REQUEST_QUICK_EXPENSE = 7402
    private const val REQUEST_STAGE_REVIEW = 7403
    private const val REQUEST_CHAT = 7404
    private const val REQUEST_SCREENSHOT_RECOGNIZE = 7405
    private const val REQUEST_SCREENSHOT_IGNORE = 7406
    private const val ACTION_OPEN_APP = "com.nazuna.nightbook.action.OPEN"
    private const val ACTION_QUICK_EXPENSE = "com.nazuna.nightbook.action.QUICK_EXPENSE"
    private const val SCREENSHOT_THUMBNAIL_EDGE = 512
    private const val LARGE_ICON_EDGE = 192
    private const val ACCENT = 0xFFFF2E93.toInt()

    @Volatile
    private var foregroundActive = false

    private val iconLock = Any()
    private var cachedIconKey: String? = null
    private var cachedLargeIcon: Bitmap? = null

    val isForegroundActive: Boolean get() = foregroundActive

    /** Must be called by the foreground service on every (re)start so its notice is never late. */
    fun startForeground(service: Service) {
        ensureChannels(service)
        val count = AppPrefs(service).todayCounters().watched
        val notification = buildOngoing(service, NazunaStatus.Standby(count))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            service.startForeground(
                NazunaStatus.ID_ONGOING,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            service.startForeground(NazunaStatus.ID_ONGOING, notification)
        }
        foregroundActive = true
    }

    fun onForegroundServiceDestroyed(service: Service) {
        foregroundActive = false
        service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
    }

    /**
     * Unified state refresh. Quiet states update the foreground notification; the two critical
     * states additionally raise one heads-up alert. Outside a live service a quiet state is a no-op.
     */
    fun refresh(context: Context, status: NazunaStatus) {
        val app = context.applicationContext
        ensureChannels(app)
        val manager = app.getSystemService(NotificationManager::class.java)

        if (foregroundActive) {
            manager.notify(NazunaStatus.ID_ONGOING, buildOngoing(app, status))
        }
        if (status.isCritical) {
            manager.notify(status.notificationId, buildCritical(app, status))
        }
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)

        val quiet = NotificationChannel(
            CHANNEL_QUIET,
            "屋顶夜风（静默保活）",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "无声音、无震动，只安静显示七草荠今晚的状态"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        val critical = NotificationChannel(
            CHANNEL_CRITICAL,
            "七草荠的关键提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "用于新账单、截屏识图、预算提醒和复盘完成，允许横幅弹出"
            enableVibration(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        manager.createNotificationChannel(quiet)
        manager.createNotificationChannel(critical)
    }

    private fun buildOngoing(context: Context, status: NazunaStatus): Notification {
        val builder = baseBuilder(context, CHANNEL_QUIET, status)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(openAppPendingIntent(context))
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_nazuna_note),
                    "记一笔",
                    quickExpensePendingIntent(context),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_nazuna_note),
                    "阶段复盘",
                    stageReviewPendingIntent(context),
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_nazuna_status),
                    "找她聊聊",
                    chatPendingIntent(context),
                ).build(),
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun buildCritical(context: Context, status: NazunaStatus): Notification =
        baseBuilder(context, CHANNEL_CRITICAL, status)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setCategory(Notification.CATEGORY_EVENT)
            .setContentIntent(openAppPendingIntent(context))
            .build()

    private fun baseBuilder(context: Context, channel: String, status: NazunaStatus): Notification.Builder =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_nazuna_status)
            .setLargeIcon(largeAvatar(context))
            .setColor(ACCENT)
            .setContentTitle(status.title)
            .setContentText(status.body)
            .setStyle(Notification.BigTextStyle().bigText(status.fullText))
            .setVisibility(Notification.VISIBILITY_PRIVATE)

    private fun openAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_APP
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun quickExpensePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_QUICK_EXPENSE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_QUICK_EXPENSE, true)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_QUICK_EXPENSE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** High-priority screenshot prompt with the native 识图/忽略 action pair. */
    fun showScreenshot(context: Context, uri: Uri, pendingCount: Int) {
        val app = context.applicationContext
        ensureChannels(app)
        val thumbnail = screenshotThumbnail(app, uri)
        val recognizeIntent = screenshotRecognizePendingIntent(app, uri)
        val caption = "待处理 ${pendingCount} 张截图，点此预览。"
        val builder = Notification.Builder(app, CHANNEL_CRITICAL)
            .setSmallIcon(R.drawable.ic_nazuna_status)
            .setLargeIcon(thumbnail ?: largeAvatar(app))
            .setColor(ACCENT)
            .setContentTitle("【七草荠看到你截屏了】")
            .setContentText(caption)
            .setStyle(
                if (thumbnail != null) {
                    Notification.BigPictureStyle()
                        .bigPicture(thumbnail)
                        .setBigContentTitle("【七草荠看到你截屏了】")
                        .setSummaryText(caption)
                } else {
                    Notification.BigTextStyle().bigText("【七草荠看到你截屏了】西沢，这张要识图记账吗？")
                },
            )
            .setContentIntent(recognizeIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setCategory(Notification.CATEGORY_EVENT)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(app, R.drawable.ic_nazuna_note),
                    "✨ 识图记账",
                    recognizeIntent,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(app, R.drawable.ic_nazuna_status),
                    "忽略",
                    ignoreScreenshotPendingIntent(app, uri),
                ).build(),
            )
        app.getSystemService(NotificationManager::class.java)
            .notify(NazunaStatus.ID_SCREENSHOT, builder.build())
    }

    fun dismissScreenshot(context: Context) {
        context.getSystemService(NotificationManager::class.java)
            .cancel(NazunaStatus.ID_SCREENSHOT)
    }

    private fun stageReviewPendingIntent(context: Context): PendingIntent =
        mainActivityPendingIntent(
            context = context,
            requestCode = REQUEST_STAGE_REVIEW,
            action = MainActivity.ACTION_STAGE_REVIEW,
        )

    private fun chatPendingIntent(context: Context): PendingIntent =
        mainActivityPendingIntent(
            context = context,
            requestCode = REQUEST_CHAT,
            action = MainActivity.ACTION_CHAT,
        )

    private fun screenshotRecognizePendingIntent(context: Context, uri: Uri): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_RECOGNIZE_SCREENSHOT
            data = uri
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_SCREENSHOT_URI, uri.toString())
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_SCREENSHOT_RECOGNIZE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun mainActivityPendingIntent(
        context: Context,
        requestCode: Int,
        action: String,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ignoreScreenshotPendingIntent(context: Context, uri: Uri): PendingIntent {
        val intent = Intent(context, NightWatchService::class.java).apply {
            action = NightWatchService.ACTION_IGNORE_SCREENSHOT
            data = uri
            putExtra(MainActivity.EXTRA_SCREENSHOT_URI, uri.toString())
        }
        return PendingIntent.getService(
            context,
            REQUEST_SCREENSHOT_IGNORE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun screenshotThumbnail(context: Context, uri: Uri): Bitmap? {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample >
                SCREENSHOT_THUMBNAIL_EDGE * 2
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return null
            val longEdge = maxOf(decoded.width, decoded.height)
            if (longEdge <= SCREENSHOT_THUMBNAIL_EDGE) {
                decoded
            } else {
                val scale = SCREENSHOT_THUMBNAIL_EDGE.toFloat() / longEdge
                val scaled = Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== decoded) decoded.recycle()
                scaled
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun largeAvatar(context: Context): Bitmap? {
        synchronized(iconLock) {
            val file = AppPrefs(context).imageFile(ImageSlot.AVATAR)
            val key = file?.let { "file:${it.path}:${it.lastModified()}:${it.length()}" } ?: "default"
            if (key == cachedIconKey) return cachedLargeIcon

            val fresh = if (file != null) {
                decodeSquare(file) ?: drawableBitmap(context)
            } else {
                drawableBitmap(context)
            }
            cachedIconKey = key
            cachedLargeIcon = fresh
            return fresh
        }
    }

    private fun decodeSquare(file: java.io.File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > LARGE_ICON_EDGE * 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return null
        return try {
            val side = minOf(decoded.width, decoded.height)
            val left = (decoded.width - side) / 2
            val top = (decoded.height - side) / 2
            val square = Bitmap.createBitmap(LARGE_ICON_EDGE, LARGE_ICON_EDGE, Bitmap.Config.ARGB_8888)
            Canvas(square).drawBitmap(
                decoded,
                Rect(left, top, left + side, top + side),
                Rect(0, 0, LARGE_ICON_EDGE, LARGE_ICON_EDGE),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
            square
        } catch (_: Exception) {
            null
        } finally {
            decoded.recycle()
        }
    }

    private fun drawableBitmap(context: Context): Bitmap? {
        return try {
            val drawable = context.getDrawable(R.drawable.avatar_nazuna) ?: return null
            val bitmap = Bitmap.createBitmap(LARGE_ICON_EDGE, LARGE_ICON_EDGE, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).also {
                drawable.setBounds(0, 0, LARGE_ICON_EDGE, LARGE_ICON_EDGE)
                drawable.draw(it)
            }
            bitmap
        } catch (_: Exception) {
            null
        }
    }
}

private fun formatAmount(amount: Double): String {
    val safe = if (amount.isFinite() && amount > 0.0) amount else 0.0
    return String.format(Locale.US, "%.2f", safe)
}

private fun safeMerchant(merchant: String): String =
    merchant.replace(Regex("\\s+"), " ").trim().ifBlank { "未知商户" }
