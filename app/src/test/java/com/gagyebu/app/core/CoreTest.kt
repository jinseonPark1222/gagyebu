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
