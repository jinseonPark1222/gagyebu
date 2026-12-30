package com.gagyebu.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class PaymentParserTest {
    private val posted = LocalDateTime.of(2026, 11, 30, 12, 13, 20)

    /** 실제로 받은 신한체크 알림톡 형식 (이름·카드번호는 바꿈). */
    private val shinhan = """
        [신한체크승인] 홍*동(1234)
        - 승인일시: 11/30 12:13
        - 승인금액: 16,500원
        - 가맹점명: 삼동소바 오산갈곶점

        [신한카드 1544-7000]
    """.trimIndent()

    @Test fun shinhanCheckKakao() {
        val p = PaymentParser.parse(shinhan, posted)
        assertNotNull(p)
        p!!
        assertEquals(16500L, p.amount)
        assertEquals("삼동소바 오산갈곶점", p.merchant)
        assertEquals(LocalDateTime.of(2026, 11, 30, 12, 13), p.occurredAt)
        assertEquals("신한체크", p.issuer)
        assertEquals("1234", p.cardLast4)
        assertEquals(TxType.EXPENSE, p.type)
    }

    @Test fun shinhanWithKakaoTitleLine() {
        // 카톡 알림은 제목(채널 이름)이 본문 앞에 붙는다.
        val p = PaymentParser.parse("신한카드\n$shinhan", posted)
        assertEquals(16500L, p?.amount)
        assertEquals("신한체크", p?.issuer)
    }

    @Test fun shinhanCancel() {
        val text = "[신한체크승인취소] 홍*동(1234)\n- 취소일시: 11/30 13:02\n- 취소금액: 16,500원\n- 가맹점명: 삼동소바 오산갈곶점"
        val p = PaymentParser.parse(text, posted.plusHours(1))
        assertEquals(TxType.CANCEL, p?.type)
        assertEquals(16500L, p?.amount)
    }

    @Test fun multiLineSms() {
        val text = "[Web발신]\n신한카드(1234)승인\n홍*동\n12,000원(일시불)\n11/30 08:41\n스타벅스 강남점\n누적1,234,567원"
        val p = PaymentParser.parse(text, posted)
        assertEquals(12000L, p?.amount)
        assertEquals("스타벅스 강남점", p?.merchant)
        assertEquals("신한카드", p?.issuer)
    }

    @Test fun oneLineSms() {
        val p = PaymentParser.parse("KB국민체크(1234) 홍*동님 11/30 12:10 8,500원 김밥천국 사용", posted)
        assertEquals(8500L, p?.amount)
        assertEquals("김밥천국", p?.merchant)
    }

    @Test fun ignoresChatsAndAds() {
        assertNull(PaymentParser.parse("엄마: 오늘 저녁 뭐 먹어?", posted))
        assertNull(PaymentParser.parse("치킨 18,000원 결제했어 ㅋㅋ", posted))
        assertNull(PaymentParser.parse("(광고) 신한카드 결제 시 5,000원 할인 쿠폰", posted))
    }

    @Test fun skipsAccumulatedAmount() {
        val p = PaymentParser.parse("[Web발신]\n누적 1,234,567원\nKB국민카드(1234)승인 5,000원 11/30 09:00 GS25", posted)
        assertEquals(5000L, p?.amount)
    }

    @Test fun kakaoBankTransfer() {
        // 실제 카카오뱅크 알림 형식 (이름은 바꿈). 은행 앱에서 온 알림만 믿고 읽는다.
        val income = PaymentParser.parse("입금 1,000원\n홍길동 → 입출금통장(5413)", posted, trustedSource = "카카오뱅크")
        assertEquals(TxType.INCOME, income?.type)
        assertEquals(1000L, income?.amount)
        assertEquals("홍길동", income?.merchant)
        assertEquals("카카오뱅크", income?.issuer)

        val expense = PaymentParser.parse("출금 1,000원\n입출금통장(3261) → 홍길동", posted, trustedSource = "카카오뱅크")
        assertEquals(TxType.EXPENSE, expense?.type)
        assertEquals("홍길동", expense?.merchant)

        val self = PaymentParser.parse("출금 50,000원\n입출금통장(3261) → 세이프박스(1111)", posted, trustedSource = "카카오뱅크")
        assertTrue(self?.merchant?.isNotBlank() == true)

        // 카톡 대화처럼 은행 앱이 아닌 곳에서 온 같은 문구는 무시
        assertNull(PaymentParser.parse("입금 1,000원\n홍길동 → 입출금통장(5413)", posted))
    }

    @Test fun newYearUsesLastYear() {
        val text = "[신한체크승인] 홍*동(1234)\n- 승인일시: 12/31 23:50\n- 승인금액: 3,000원\n- 가맹점명: CU"
        val p = PaymentParser.parse(text, LocalDateTime.of(2027, 1, 1, 0, 2))
        assertEquals(LocalDateTime.of(2026, 12, 31, 23, 50), p?.occurredAt)
    }
}

class RulesTest {
    private val base = ParsedPayment(16500, "삼동소바 오산갈곶점", LocalDateTime.of(2026, 11, 30, 12, 13), TxType.EXPENSE, "신한체크", "1234")

    @Test fun duplicates() {
        val other = base.copy(occurredAt = base.occurredAt.plusMinutes(1), merchant = "삼동소바")
        assertTrue(DuplicateChecker.isSame(base, other))
        assertFalse(DuplicateChecker.isSame(base, other.copy(amount = 16000)))
        assertFalse(DuplicateChecker.isSame(base, other.copy(cardLast4 = "9999")))
        assertFalse(DuplicateChecker.isSame(base, base.copy(occurredAt = base.occurredAt.plusMinutes(10))))
        assertFalse(DuplicateChecker.isSame(base, other.copy(merchant = "스타벅스 강남점")))
    }

    @Test fun merchantKeys() {
        assertEquals("삼동소바", MerchantKey.brand("삼동소바 오산갈곶점"))
        assertEquals(MerchantKey.exact("삼동소바 오산갈곶점"), MerchantKey.exact("삼동소바오산갈곶점"))
    }

    @Test fun calculator() {
        assertEquals(16500L, Calculator.evaluate("12000+4500"))
        assertEquals(2500L, Calculator.evaluate("1000*3-500"))
        assertEquals(33L, Calculator.evaluate("100/3"))
        assertEquals(500L, Calculator.evaluate("500+"))
        assertEquals(0L, Calculator.evaluate("500/0"))
        var e = ""
        listOf("1", "2", "000", "+", "-", "4", "500", "=").forEach { e = Calculator.press(e, it) }
        assertEquals("7500", e)
        assertEquals("0", Calculator.press("0", "00"))
        assertEquals("7", Calculator.press("0", "7"))
    }

    @Test fun budget() {
        val dec15 = LocalDate.of(2026, 12, 15)
        assertEquals(17, BudgetMath.daysLeft(dec15))
        assertEquals(24_200L, BudgetMath.dailyAllowance(412_300, dec15))
        assertEquals(66, BudgetMath.usedPercent(787_700, 1_200_000))
    }

    @Test fun budgetAlertLevel() {
        assertEquals(0, BudgetMath.alertLevel(700_000, 1_000_000, 80))
        assertEquals(1, BudgetMath.alertLevel(800_000, 1_000_000, 80))
        assertEquals(1, BudgetMath.alertLevel(1_000_000, 1_000_000, 80))
        assertEquals(2, BudgetMath.alertLevel(1_000_001, 1_000_000, 80))
        assertEquals(1, BudgetMath.alertLevel(1_000_000, 1_000_000, 100))
        assertEquals(0, BudgetMath.alertLevel(500_000, 0, 80))
    }
}

class PeriodsTest {
    private val dec = java.time.YearMonth.of(2026, 12)

    @Test fun startDayOne() {
        assertEquals(dec, Periods.current(LocalDate.of(2026, 12, 15), 1))
        assertEquals("2026년 12월", Periods.label(dec, 1))
        assertEquals(17, Periods.daysLeft(LocalDate.of(2026, 12, 15), dec, 1))
    }

    @Test fun startDayTwentyFive() {
        assertEquals(java.time.YearMonth.of(2026, 11), Periods.current(LocalDate.of(2026, 12, 24), 25))
        assertEquals(dec, Periods.current(LocalDate.of(2026, 12, 25), 25))
        assertEquals(LocalDate.of(2027, 1, 24), Periods.lastDay(dec, 25))
        assertEquals("12/25 ~ 1/24", Periods.label(dec, 25))
    }
}

class DuplicateAndChatTest {
    private val posted = LocalDateTime.of(2026, 12, 2, 10, 47)

    @Test fun mailAndPushMerge() {
        val mail = ParsedPayment(11990, "카카오페이", posted, TxType.EXPENSE, "카카오페이", null)
        val push = ParsedPayment(11990, "스타벅스 강남점", posted.plusMinutes(2), TxType.EXPENSE, "카카오페이", null)
        assertTrue(DuplicateChecker.isSame(mail, push))
        assertFalse(DuplicateChecker.isSame(mail, push.copy(amount = 12000)))
    }

    @Test fun strictChat() {
        assertNull(PaymentParser.parse("신한카드로 30,000원 결제했어", posted, strictChat = true))
        val kakao = "신한카드\n[신한체크승인] 홍*동(1234)\n- 승인일시: 12/02 12:13\n- 승인금액: 16,500원\n- 가맹점명: 삼동소바"
        assertEquals(16500L, PaymentParser.parse(kakao, posted, strictChat = true)?.amount)
    }
}

class BrandCategoriesTest {
    @Test fun knownBrands() {
        assertEquals("카페", BrandCategories.guess("스타벅스 강남R점"))
        assertEquals("카페", BrandCategories.guess("메가MGC커피 오산점"))
        assertEquals("식비>장보기", BrandCategories.guess("(주)코스트코코리아"))
        assertEquals("식비>외식", BrandCategories.guess("삼동소바 오산갈곶점"))
        assertEquals("식비>배달", BrandCategories.guess("배달의민족"))
    }

    @Test fun similarNamesStayApart() {
        assertEquals("생활>편의점", BrandCategories.guess("이마트24 역삼점"))
        assertEquals("식비>장보기", BrandCategories.guess("이마트 동탄점"))
        assertEquals("교통>대중교통", BrandCategories.guess("KTX 서울역"))
        assertEquals("주거·통신>통신", BrandCategories.guess("KT 통신요금"))
        assertEquals("생활>편의점", BrandCategories.guess("CU강남역점"))
        assertNull(BrandCategories.guess("CUCKOO"))
        assertNull(BrandCategories.guess("카카오페이"))
    }
}

class InstallmentsTest {
    @Test fun monthsFromNotification() {
        assertEquals(3, Installments.monthsIn("[현대카드] 홍*동 300,000원 03개월 승인 쿠팡"))
        assertEquals(6, Installments.monthsIn("삼성카드 승인 홍*동 120,000원 할부(06) 12/21 14:10 하이마트"))
        assertEquals(12, Installments.monthsIn("KB국민카드1234승인 홍*동 1,200,000원 12개월 12/21 애플스토어"))
        assertEquals(2, Installments.monthsIn("할부 2개월 50,000원"))
        assertEquals(1, Installments.monthsIn("[신한체크승인] 홍*동(1234) 16,500원 일시불"))
        assertEquals(1, Installments.monthsIn("신한카드 승인 10,000원 스타벅스"))
    }

    @Test fun splitKeepsTotal() {
        val item = com.gagyebu.app.data.LedgerItem(kind = "EXPENSE", amount = 100_000, categoryId = null, merchant = "쿠팡", occurredAt = 0L)
        val parts = Installments.split(item, 3, java.time.ZoneOffset.UTC)
        assertEquals(3, parts.size)
        assertEquals(100_000L, parts.sumOf { it.amount })
        assertEquals(33_334L, parts[0].amount)
        assertEquals("할부 2/3", parts[1].memo)
        assertEquals(LocalDate.of(1970, 2, 1), java.time.Instant.ofEpochMilli(parts[1].occurredAt).atZone(java.time.ZoneOffset.UTC).toLocalDate())
    }
}


class SubscriptionsTest {
    private fun tx(m: String, amt: Long, y: Int, mo: Int, d: Int, memo: String = "") =
        Subscriptions.Tx(m, amt, LocalDate.of(y, mo, d), java.time.YearMonth.of(y, mo), 5L, memo)

    @Test fun findsMonthlySameAmount() {
        val now = java.time.YearMonth.of(2026, 12)
        val found = Subscriptions.find(
            listOf(
                tx("넷플릭스", 17_000, 2026, 10, 14), tx("넷플릭스", 17_000, 2026, 11, 14), tx("넷플릭스", 17_000, 2026, 12, 15),
                tx("스타벅스", 6_500, 2026, 11, 3), tx("스타벅스", 6_500, 2026, 12, 20),
                tx("쿠팡", 33_334, 2026, 11, 2, "할부 1/3"), tx("쿠팡", 33_334, 2026, 12, 2, "할부 2/3"),
                tx("유튜브", 14_900, 2026, 9, 1), tx("유튜브", 14_900, 2026, 10, 1),
            ),
            now,
        )
        assertEquals(listOf("넷플릭스"), found.map { it.merchant })
        assertEquals(3, found[0].months)
        assertEquals(14, found[0].day)
    }

    @Test fun lastMonthEndingCounts() {
        val found = Subscriptions.find(
            listOf(tx("멜론", 10_900, 2026, 10, 25), tx("멜론", 10_900, 2026, 11, 25)),
            java.time.YearMonth.of(2026, 12),
        )
        assertEquals(1, found.size)
    }
}

class ShinhanSolTest {
    private val posted = java.time.LocalDateTime.of(2026, 12, 24, 12, 51, 30)

    @Test fun superSolDeposit() {
        val p = PaymentParser.parse("입금\n100원 박진선 입출금(4326)\n12.24 12:51", posted, trustedSource = "신한 슈퍼SOL")!!
        assertEquals(TxType.INCOME, p.type)
        assertEquals(100L, p.amount)
        assertEquals("박진선", p.merchant)
        assertEquals("4326", p.cardLast4)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 24, 12, 51), p.occurredAt)
    }

    @Test fun superSolWithdrawal() {
        val p = PaymentParser.parse("출금\n35,000원 홍길동 입출금(4326)\n12.24 18:02", posted, trustedSource = "신한 슈퍼SOL")!!
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("홍길동", p.merchant)
    }

    @Test fun kakaoBankStillWorks() {
        val p = PaymentParser.parse("출금 100원\n입출금통장(3261) → 박진선", posted, trustedSource = "카카오뱅크")!!
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("박진선", p.merchant)
    }
}

