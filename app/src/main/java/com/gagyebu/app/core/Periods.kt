package com.gagyebu.app.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * '한 달'의 기간 계산. 시작일이 25일이면 12월 기간 = 12월 25일 ~ 1월 24일.
 * 기간은 그 기간이 시작되는 달(YearMonth)로 나타낸다.
 * 시작일은 모든 달에 있는 1~28일만 쓴다.
 */
object Periods {
    fun clampDay(startDay: Int): Int = startDay.coerceIn(1, 28)

    /** today가 속한 기간 */
    fun current(today: LocalDate, startDay: Int): YearMonth {
        val ym = YearMonth.from(today)
        return if (today.dayOfMonth >= clampDay(startDay)) ym else ym.minusMonths(1)
    }

    /** 기간 첫날 */
    fun start(ym: YearMonth, startDay: Int): LocalDate = ym.atDay(clampDay(startDay))

    /** 기간 다음 날 (이 날짜는 기간에 들어가지 않는다) */
    fun endExclusive(ym: YearMonth, startDay: Int): LocalDate = start(ym.plusMonths(1), startDay)

    /** 기간 마지막 날 */
    fun lastDay(ym: YearMonth, startDay: Int): LocalDate = endExclusive(ym, startDay).minusDays(1)

    /** 오늘을 포함해 기간에 남은 날 (최소 1) */
    fun daysLeft(today: LocalDate, ym: YearMonth, startDay: Int): Int =
        ChronoUnit.DAYS.between(today, endExclusive(ym, startDay)).toInt().coerceAtLeast(1)

    /** 화면 제목: 시작일이 1일이면 "2026년 12월", 아니면 "12/25 ~ 1/24" */
    fun label(ym: YearMonth, startDay: Int): String {
        if (clampDay(startDay) == 1) return "${ym.year}년 ${ym.monthValue}월"
        val s = start(ym, startDay)
        val e = lastDay(ym, startDay)
        return "${s.monthValue}/${s.dayOfMonth} ~ ${e.monthValue}/${e.dayOfMonth}"
    }
}
