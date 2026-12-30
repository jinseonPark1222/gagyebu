package com.gagyebu.app.core

import java.time.LocalDate
import java.time.YearMonth

/**
 * 구독·정기결제 찾기: 같은 가게에서 같은 금액이 여러 달 이어서 나갔으면 '매달 나가는 돈'으로 본다.
 * - 이번 기간이나 지난 기간까지 2달 넘게 이어져야 한다 (예: 10월·11월·12월)
 * - 결제한 날이 달마다 비슷해야 한다 (5일 안쪽)
 * - 할부 내역('할부 k/N' 메모)과 1,000원 미만은 뺀다
 */
object Subscriptions {
    data class Tx(val merchant: String, val amount: Long, val date: LocalDate, val period: YearMonth, val categoryId: Long?, val memo: String = "")
    data class Found(val key: String, val merchant: String, val amount: Long, val months: Int, val day: Int, val categoryId: Long?)

    fun keyOf(merchant: String, amount: Long) = MerchantKey.exact(merchant) + "|" + amount

    fun find(txs: List<Tx>, current: YearMonth, minMonths: Int = 2): List<Found> =
        txs.asSequence()
            .filter { it.amount >= 1_000 && it.merchant.isNotBlank() && !it.memo.startsWith("할부 ") }
            .groupBy { keyOf(it.merchant, it.amount) }
            .mapNotNull { (key, list) ->
                val periods = list.map { it.period }.toSet()
                // 이번 기간 또는 지난 기간에서 끝나는, 이어진 달 수
                val end = if (current in periods) current else current.minusMonths(1)
                var run = 0
                var p = end
                while (p in periods) { run++; p = p.minusMonths(1) }
                if (run < minMonths) return@mapNotNull null
                val days = list.map { it.date.dayOfMonth }.sorted()
                if (days.last() - days.first() > 5 && !(days.first() <= 5 && days.last() >= 26)) return@mapNotNull null
                val last = list.maxBy { it.date }
                Found(key, last.merchant, last.amount, run, days[days.size / 2], list.lastOrNull { it.categoryId != null }?.categoryId)
            }
            .sortedWith(compareByDescending<Found> { it.months }.thenByDescending { it.amount })
}
