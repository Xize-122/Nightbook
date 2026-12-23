package com.nazuna.nightbook.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.nazuna.nightbook.MainActivity
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.review.NightPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 2x2 real-time nocturnal home-screen widget showing Nazuna's live circadian portrait,
 * current episode ("第 N 夜"), blood flavor / latest BGM, and quick links to Chat & Sleep Room.
 */
class NightbookWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        val app = context.applicationContext
        widgetScope.launch {
            try {
                val views = buildViews(app)
                appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun requestUpdate(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(app, NightbookWidgetProvider::class.java))
            if (ids.isEmpty()) return
            widgetScope.launch {
                runCatching {
                    val views = buildViews(app)
                    ids.forEach { id -> manager.updateAppWidget(id, views) }
                }
            }
        }

        private suspend fun buildViews(context: Context): RemoteViews {
            val prefs = AppPrefs(context)
            val dao = NightbookDatabase.get(context).dao()
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val phase = NightPhase.forTime(LocalTime.now(zone))
            val anchor = runCatching { LlmReviewClient.resolveNightAnchor(prefs, dao, zone) }.getOrNull()
            val nightNo = NightCounter.nightNumber(today, anchor)
            val latestReview = runCatching { dao.dailyReview(today.toString()) }.getOrNull()
            val latestBgm = runCatching { dao.latestNightBgm() }.getOrNull()
                ?.takeIf { it.date == today.toString() }

            val portraitRes = when {
                prefs.sleepRoomActive -> R.drawable.art_u07_sketch_breeze
                phase == NightPhase.NIGHT_PRIME -> R.drawable.art_u03_kuji_star
                phase == NightPhase.DAY_SLEEP -> R.drawable.art_u01_vending
                phase == NightPhase.DAWN_FADE -> R.drawable.art_u08_anime_smile
                else -> R.drawable.art_u08_anime_smile
            }
            val phaseText = if (prefs.sleepRoomActive) "☽ 陪睡屋结界中" else phase.badge
            val statusLine = when {
                prefs.sleepRoomActive -> "已暂缓 ${prefs.sleepSnoozedCount} 条工作消息"
                latestBgm != null -> "♪ ${latestBgm.trackTitle}" +
                    if (latestBgm.artist.isNotBlank()) " — ${latestBgm.artist}" else ""
                !latestReview?.bloodFlavor.isNullOrBlank() -> "血味：${latestReview!!.bloodFlavor}"
                else -> phase.titleHint
            }

            return RemoteViews(context.packageName, R.layout.widget_nightbook).apply {
                setImageViewResource(R.id.widget_portrait, portraitRes)
                setTextViewText(R.id.widget_episode, NightCounter.formatEpisode(nightNo))
                setTextViewText(R.id.widget_phase, phaseText)
                setTextViewText(R.id.widget_status_line, statusLine)
                setOnClickPendingIntent(R.id.widget_root, launchPendingIntent(context, 7801, null))
                setOnClickPendingIntent(R.id.widget_btn_chat, launchPendingIntent(context, 7802, MainActivity.ACTION_CHAT))
                setOnClickPendingIntent(R.id.widget_btn_sleep, launchPendingIntent(context, 7803, MainActivity.ACTION_SLEEP_ROOM))
            }
        }

        private fun launchPendingIntent(context: Context, requestCode: Int, action: String?): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                if (action != null) this.action = action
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
    }
}
