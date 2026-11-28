package com.nazuna.nightbook.data

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Process-wide, in-memory short-window gate for automatic bill capture.
 *
 * Rules required by v0.2.0:
 * - the same amount + same channel is accepted at most once per 60 seconds;
 * - the same amount is accepted at most once per 30 seconds across source channels,
 *   which covers notification bursts that describe the same payment.
 *
 * Only accepted entries are remembered, and timestamps are supplied by callers using
 * elapsedRealtime so wall-clock changes cannot break the windows.
 */
object TransactionDeduplicator {
    private const val SAME_CHANNEL_WINDOW_MILLIS = 60_000L
    private const val ANY_CHANNEL_WINDOW_MILLIS = 30_000L

    private data class RecentBill(
        val amountCents: Long,
        val channel: String,
        val acceptedAt: Long,
    )

    private val recent = ArrayDeque<RecentBill>()

    @Synchronized
    fun shouldAccept(amount: Double, channel: String, nowMillis: Long): Boolean {
        if (!amount.isFinite() || amount <= 0.0) return false
        val cents = (amount * 100.0).roundToLong()
        if (cents <= 0L) return false

        prune(nowMillis)
        val normalizedChannel = channel.trim().lowercase(Locale.ROOT)
        val sameChannelDuplicate = recent.any { previous ->
            previous.amountCents == cents &&
                previous.channel == normalizedChannel &&
                nowMillis - previous.acceptedAt < SAME_CHANNEL_WINDOW_MILLIS
        }
        val crossChannelDuplicate = recent.any { previous ->
            previous.amountCents == cents &&
                nowMillis - previous.acceptedAt < ANY_CHANNEL_WINDOW_MILLIS
        }
        if (sameChannelDuplicate || crossChannelDuplicate) return false

        recent.addLast(
            RecentBill(
                amountCents = cents,
                channel = normalizedChannel,
                acceptedAt = nowMillis,
            ),
        )
        return true
    }

    private fun prune(nowMillis: Long) {
        while (true) {
            val first = recent.firstOrNull() ?: return
            if (nowMillis - first.acceptedAt < SAME_CHANNEL_WINDOW_MILLIS) return
            recent.removeFirst()
        }
    }
}
