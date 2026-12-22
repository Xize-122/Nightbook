package com.nazuna.nightbook.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.NotificationsPaused
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.review.SleepRoomHelper
import com.nazuna.nightbook.service.NightNotificationListener
import com.nazuna.nightbook.ui.components.nightTonalButtonColors
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val wakeChoices = listOf(
    7 to 0, 7 to 30, 8 to 0, 8 to 30, 9 to 0, 9 to 30, 10 to 0,
)

/**
 * Full-screen dimmed Sleep Room ("陪睡屋") ritual overlay:
 * activates the NotificationListener work-notification Night Barrier until morning wake time,
 * displays ultra-dim soothing copy with zero AI tokens, and tracks real rest duration.
 */
@Composable
internal fun SleepRoomOverlay(
    prefs: AppPrefs,
    onMinimize: () -> Unit,
    onExitSleep: () -> Unit,
) {
    var lineIndex by remember { mutableIntStateOf(0) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var wakeHour by remember { mutableIntStateOf(prefs.sleepWakeHour) }
    var wakeMinute by remember { mutableIntStateOf(prefs.sleepWakeMinute) }
    var snoozedCount by remember { mutableIntStateOf(prefs.sleepSnoozedCount) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            snoozedCount = prefs.sleepSnoozedCount
            delay(30_000L)
        }
    }

    val clockText = remember(nowMillis) {
        LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
    }
    val elapsedMinutes = remember(nowMillis) {
        val started = prefs.sleepRoomStartedAt
        if (started in 1 until nowMillis) ((nowMillis - started) / 60_000L).toInt() else 0
    }
    val wakeLabel = String.format(Locale.ROOT, "%02d:%02d", wakeHour, wakeMinute)
    val listenerAlive = NightNotificationListener.isConnected()
    val userAddress = prefs.characterPersona.userAddress

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF03040A), Color(0xFF080B18), Color(0xFF04050C)),
                ),
            ),
    ) {
        Image(
            painter = painterResource(R.drawable.nazuna_stand),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(width = 196.dp, height = 320.dp)
                .alpha(0.20f),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = NazunaViolet.copy(alpha = 0.12f),
                    border = BorderStroke(0.75.dp, NazunaViolet.copy(alpha = 0.28f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Bedtime,
                            contentDescription = null,
                            tint = NazunaViolet,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (listenerAlive) "陪睡屋 · 夜间结界已开启" else "陪睡屋 · 护眼休眠",
                            color = NazunaViolet,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    text = clockText,
                    color = TextPrimary.copy(alpha = 0.90f),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (elapsedMinutes > 0) "已安静躺了 $elapsedMinutes 分钟" else "放下手机，剩下的事明早再说",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { lineIndex++ },
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceNight.copy(alpha = 0.80f),
                    border = BorderStroke(0.85.dp, BorderSubtle),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = SleepRoomHelper.lineForIndex(lineIndex, userAddress),
                            color = TextPrimary.copy(alpha = 0.90f),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "轻点换一句 · 零 Token",
                            color = TextMuted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            val currentIdx = wakeChoices.indexOfFirst { it.first == wakeHour && it.second == wakeMinute }
                            val next = wakeChoices[(currentIdx + 1) % wakeChoices.size]
                            wakeHour = next.first
                            wakeMinute = next.second
                            prefs.sleepWakeHour = wakeHour
                            prefs.sleepWakeMinute = wakeMinute
                        },
                    shape = RoundedCornerShape(16.dp),
                    color = BgNightDeep.copy(alpha = 0.82f),
                    border = BorderStroke(0.8.dp, BorderSubtle),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsPaused,
                            contentDescription = null,
                            tint = VendingCyan,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "工作通知暂缓至明早 $wakeLabel（点此切换）",
                                color = VendingCyan,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                text = if (listenerAlive) {
                                    "紧急通知与验证码照常放行 · 本晚已按住 $snoozedCount 条"
                                } else {
                                    "通知使用权未连接，暂缓功能将在重连后自动生效"
                                },
                                color = TextMuted,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onMinimize,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.85.dp, BorderHairline),
                ) {
                    Text("切回手帐", color = TextSecondary)
                }
                Button(
                    onClick = onExitSleep,
                    modifier = Modifier.weight(1.25f),
                    shape = RoundedCornerShape(14.dp),
                    colors = nightTonalButtonColors(NazunaViolet),
                ) {
                    Text("醒了 · 退出陪睡屋")
                }
            }
        }
    }
}
