package com.nazuna.nightbook.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
 * Scheme 6 Serenity Luminous-Halo Sleep Room ("极静光环陪睡屋结界"):
 * Ultra-quiet deep sapphire-obsidian barrier with giant thin digital clock,
 * centered luminous ice-cyan concentric moon halo framing Nazuna (tap halo to toggle
 * between full-body stand and U07 eyes-closed night-breeze sketch), cinema quote strip,
 * and thin glass barrier wake-time control.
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
    var useBreezeSketch by rememberSaveable { mutableStateOf(false) }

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
            .background(Color(0xFF050812)),
    ) {
        // Subtle deeply dimmed nocturnal backdrop
        Image(
            painter = painterResource(R.drawable.bg_nazuna),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.14f),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xE0050812),
                            Color(0xC8080D1F),
                            Color(0xF504060E),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top serenity clock block
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (listenerAlive) "☽ 陪睡屋 · 夜间结界已开启" else "☽ 陪睡屋 · 护眼休眠",
                    color = VendingCyan,
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.4.sp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = clockText,
                    color = TextPrimary.copy(alpha = 0.94f),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 68.sp,
                        fontWeight = FontWeight.ExtraLight,
                        letterSpacing = 3.sp,
                    ),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (elapsedMinutes > 0) {
                        "已安静躺了 $elapsedMinutes 分钟 · 已暂缓 $snoozedCount 条工作通知"
                    } else {
                        "放下手机，工作消息交给我挡到天亮"
                    },
                    color = TextSecondary.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }

            // Center Scheme 6 Concentric Ice-Cyan Luminous Moon Halo + Nazuna
            Box(
                modifier = Modifier
                    .size(258.dp)
                    .clip(CircleShape)
                    .clickable { useBreezeSketch = !useBreezeSketch },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                VendingCyan.copy(alpha = 0.16f),
                                NazunaViolet.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = size.minDimension * 0.50f,
                        ),
                        radius = size.minDimension * 0.50f,
                        center = center,
                    )
                    // Outer crisp halo ring
                    drawCircle(
                        color = VendingCyan.copy(alpha = 0.34f),
                        radius = size.minDimension * 0.44f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    // Inner subtle violet moon ring
                    drawCircle(
                        color = NazunaViolet.copy(alpha = 0.24f),
                        radius = size.minDimension * 0.38f,
                        center = center,
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                }

                if (useBreezeSketch) {
                    Box(
                        modifier = Modifier
                            .size(182.dp)
                            .clip(CircleShape)
                            .border(1.4.dp, VendingCyan.copy(alpha = 0.55f), CircleShape),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.art_u07_sketch_breeze),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0.88f),
                        )
                    }
                } else {
                    Image(
                        painter = painterResource(R.drawable.nazuna_stand),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .height(242.dp)
                            .alpha(0.86f),
                    )
                }
            }

            // Lower serenity cinema quote + glass barrier wake selector + dual actions
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { lineIndex++ },
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0C1224).copy(alpha = 0.64f),
                    border = BorderStroke(
                        1.dp,
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                VendingCyan.copy(alpha = 0.42f),
                                Color.Transparent,
                            ),
                        ),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "「${SleepRoomHelper.lineForIndex(lineIndex, userAddress)}」",
                            color = TextPrimary.copy(alpha = 0.92f),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "轻点换一句 · 点光环切换线稿 / 立绘 · 零 Token",
                            color = TextMuted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            val currentIdx = wakeChoices.indexOfFirst { it.first == wakeHour && it.second == wakeMinute }
                            val next = wakeChoices[(currentIdx + 1) % wakeChoices.size]
                            wakeHour = next.first
                            wakeMinute = next.second
                            prefs.sleepWakeHour = wakeHour
                            prefs.sleepWakeMinute = wakeMinute
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0C1224).copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, VendingCyan.copy(alpha = 0.34f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsPaused,
                            contentDescription = null,
                            tint = VendingCyan,
                            modifier = Modifier.size(19.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "结界解除时间：明早 $wakeLabel（轻点切换）",
                                color = VendingCyan,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                text = if (listenerAlive) {
                                    "紧急通知与验证码照常放行 · 本晚已拦截 $snoozedCount 条"
                                } else {
                                    "通知使用权未连接，重连后将自动启用暂缓结界"
                                },
                                color = TextSecondary.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onMinimize,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.7f)),
                    ) {
                        Text("切回手帐", color = TextSecondary)
                    }
                    Button(
                        onClick = onExitSleep,
                        modifier = Modifier
                            .weight(1.25f)
                            .height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = nightTonalButtonColors(VendingCyan),
                        border = BorderStroke(1.dp, VendingCyan.copy(alpha = 0.65f)),
                    ) {
                        Text("醒了 · 退出结界", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
