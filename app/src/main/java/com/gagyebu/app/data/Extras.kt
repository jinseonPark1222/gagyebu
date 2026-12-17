package com.gagyebu.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

/**
 * 매달 같은 날 나가는(들어오는) 돈. 월세·구독료·월급 같은 것.
 * 정한 날이 되면 대기함에 올린다. 같은 금액의 실제 결제 알림이 그 무렵 오면 그걸로 대신한다.
 */
data class FixedItem(
    val id: Long,
    val name: String,
    val amount: Long,
    val kind: String,
    val categoryId: Long?,
    /** 매달 며칠 (1~31, 그 달에 없는 날이면 말일) */
    val day: Int,
    val active: Boolean = true,
    /** 마지막으로 처리한 달 "2026-12" */
    val lastMonth: String? = null,
) {
    fun dueDate(ym: YearMonth): LocalDate = ym.atDay(day.coerceIn(1, ym.lengthOfMonth()))
}

/**
 * 저축 목표. '저축' 카테고리 아래 소분류 하나와 짝을 이룬다.
 * 시작일부터 그 소분류로 저장한 금액을 모은 돈으로 본다.
 */
data class SavingsGoal(
    val id: Long,
    val name: String,
    val emoji: String,
    val startDate: LocalDate,
    /** 목표 금액. 0이면 목표 없이 모으기만 */
    val target: Long,
    val categoryId: Long,
)

/**
 * 카드(결제수단). 결제 알림의 카드사·끝자리로 자동으로 생기고, 직접 추가·이름 바꾸기도 된다.
 * 내역에 어떤 카드로 냈는지 저장해서 카드별 지출·예산을 본다.
 */
data class PayCard(
    val id: Long,
    val name: String,
    /** 카드 끝자리 4개 (알림과 맞출 때 씀). 모르면 null */
    val last4: String? = null,
    /** 알림에 찍히는 카드사 이름 (예: 신한체크) */
    val issuer: String? = null,
    /** 한 달 예산. 0이면 정하지 않음 */
    val budget: Long = 0,
    val archived: Boolean = false,
)

object ExtrasJson {
    fun cardsToJson(list: List<PayCard>): String = JSONArray().apply {
        list.forEach { c ->
            put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("last4", c.last4 ?: "")
                put("issuer", c.issuer ?: "")
                put("budget", c.budget)
                put("archived", c.archived)
            })
        }
    }.toString()

    fun cardsFromJson(json: String?): List<PayCard> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PayCard(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    last4 = o.optString("last4", "").ifBlank { null },
                    issuer = o.optString("issuer", "").ifBlank { null },
                    budget = o.optLong("budget", 0L),
                    archived = o.optBoolean("archived", false),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun fixedToJson(list: List<FixedItem>): String = JSONArray().apply {
        list.forEach { f ->
            put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("amount", f.amount)
                put("kind", f.kind)
                put("categoryId", f.categoryId ?: -1L)
                put("day", f.day)
                put("active", f.active)
                put("lastMonth", f.lastMonth ?: "")
            })
        }
    }.toString()

    fun fixedFromJson(json: String?): List<FixedItem> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                FixedItem(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    amount = o.getLong("amount"),
                    kind = o.getString("kind"),
                    categoryId = o.optLong("categoryId", -1L).takeIf { it > 0 },
                    day = o.getInt("day"),
                    active = o.optBoolean("active", true),
                    lastMonth = o.optString("lastMonth", "").ifBlank { null },
                )
            }
        }.getOrDefault(emptyList())
    }

    fun goalsToJson(list: List<SavingsGoal>): String = JSONArray().apply {
        list.forEach { g ->
            put(JSONObject().apply {
                put("id", g.id)
                put("name", g.name)
                put("emoji", g.emoji)
                put("startDate", g.startDate.toString())
                put("target", g.target)
                put("categoryId", g.categoryId)
            })
        }
    }.toString()

    fun goalsFromJson(json: String?): List<SavingsGoal> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SavingsGoal(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    emoji = o.optString("emoji", "🐷"),
                    startDate = LocalDate.parse(o.getString("startDate")),
                    target = o.optLong("target", 0L),
                    categoryId = o.getLong("categoryId"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
