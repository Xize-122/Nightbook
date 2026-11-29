package com.nazuna.nightbook.data

import java.math.BigDecimal
import java.math.RoundingMode

object Ledger {
    fun cents(amount: Double): Long =
        BigDecimal.valueOf(amount).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()

    fun yuan(cents: Long): Double = cents / 100.0

    fun share(total: Long, people: Int): Long {
        require(total > 0 && people >= 2)
        return total / people + if (total % people == 0L) 0 else 1
    }

    fun receivable(row: TransactionEntity): Long {
        if (row.type != "EXPENSE" || row.purpose !in setOf("SPLIT", "REIMBURSEMENT", "REFUND")) return 0
        val paid = cents(row.amount)
        return paid - (row.personalCents ?: paid).coerceIn(0, paid)
    }

    fun totals(rows: Iterable<TransactionEntity>): LedgerTotals {
        var expense = 0L
        var personal = 0L
        var income = 0L
        var receivable = 0L
        var recovered = 0L
        for (row in rows) {
            if (row.status != "CONFIRMED") continue
            val amount = cents(row.amount)
            when {
                row.type == "EXPENSE" -> {
                    expense += amount
                    receivable += receivable(row)
                    personal += amount - receivable(row)
                }
                row.settlesId != null -> recovered += amount
                row.type == "INCOME" -> income += amount
            }
        }
        return LedgerTotals(expense, personal, income, receivable, recovered)
    }
}

data class LedgerTotals(
    val expense: Long,
    val personal: Long,
    val income: Long,
    val receivable: Long,
    val recovered: Long,
)
