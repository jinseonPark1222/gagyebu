package com.gagyebu.app.core

import com.gagyebu.app.data.LedgerItem
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 할부: 결제 알림 문구에서 "3개월", "할부 06", "(03개월)" 같은 할부 개월을 읽고,
 * 한 결제를 매달 나눠 넣을 내역으로 쪼갠다.
 */
object Installments {
    private val MONTHS = listOf(
        Regex("""할부\s*\(?\s*0?(\d{1,2})\s*(?:개월|월)?"""),
        Regex("""\(?\s*0?(\d{1,2})\s*개월\s*\)?"""),
    )

    /** 할부 개월 (2~36). 일시불이거나 못 찾으면 1 */
    fun monthsIn(text: String): Int {
        if (text.contains("일시불")) return 1
        for (re in MONTHS) {
            val n = re.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (n in 2..36) return n
        }
        return 1
    }

    /** 한 달 몫 (나머지는 첫 달에) */
    fun monthly(total: Long, months: Int): Long = if (months <= 1) total else total / months

    /**
     * 할부 내역으로 쪼갠다: k번째 내역은 첫 결제일에서 k달 뒤, 금액은 total/months (나머지는 첫 달).
     * 메모에 "할부 k/N" 을 붙인다.
     */
    fun split(item: LedgerItem, months: Int, zone: ZoneId = ZoneId.systemDefault()): List<LedgerItem> {
        if (months <= 1) return listOf(item)
        val base = item.amount / months
        val rest = item.amount - base * months
        val start = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(item.occurredAt), zone)
        return (0 until months).map { k ->
            val tag = "할부 ${k + 1}/$months"
            item.copy(
                id = 0L,
                amount = base + if (k == 0) rest else 0L,
                occurredAt = start.plusMonths(k.toLong()).atZone(zone).toInstant().toEpochMilli(),
                memo = if (item.memo.isBlank()) tag else "$tag · ${item.memo}",
                pendingId = if (k == 0) item.pendingId else null,
            )
        }
    }
}
