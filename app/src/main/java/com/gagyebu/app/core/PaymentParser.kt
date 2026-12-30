package com.gagyebu.app.core

import java.time.LocalDateTime

/** 결제 알림 한 건에서 읽어낸 내용. */
data class ParsedPayment(
    val amount: Long,
    val merchant: String,
    val occurredAt: LocalDateTime,
    val type: TxType,
    val issuer: String?,
    val cardLast4: String?,
)

enum class TxType { EXPENSE, INCOME, CANCEL }

/**
 * 결제 알림 문구를 읽어 금액·가맹점·일시·카드를 뽑는다.
 *
 * 확인된 형식
 * - 신한체크 승인 (카톡 알림톡): "[신한체크승인] 홍*동(1234)" 다음 줄에
 *   "- 승인일시: 11/30 12:13", "- 승인금액: 16,500원", "- 가맹점명: ..." 가 온다.
 *
 * 그 밖의 형식(항목 이름 없이 줄만 나열하는 카드 문자, 한 줄짜리 문자)은
 * 추정 규칙으로 읽는다. 실제 알림을 받는 대로 테스트를 추가한다.
 */
object PaymentParser {

    private const val NUM = """(\d{1,3}(?:,\d{3})+|\d+)"""
    private val AMOUNT = Regex("""$NUM\s*원""")
    private val LABELED_AMOUNT = Regex("""(?:승인|결제|거래|이용|출금|입금|취소)?\s*금액\s*[:：]\s*$NUM\s*원""")
    private val LABELED_MERCHANT = Regex("""(?:가맹점명?|이용처|사용처|결제처|거래처)\s*[:：]\s*(.+)""")
    // "12/24 12:51" 과 "12.24 12:51"(신한 SOL 입출금 알림) 둘 다
    private val LABELED_DATETIME = Regex("""일시\s*[:：]\s*(\d{1,2})[/.](\d{1,2})\s+(\d{1,2}):(\d{2})""")
    private val ANY_DATETIME = Regex("""(\d{1,2})[/.](\d{1,2})\s+(\d{1,2}):(\d{2})""")

    /** "[신한체크승인]", "[신한체크승인취소]" 같은 머리말. */
    private val HEADER = Regex("""\[([^\]\n]*?)(승인취소|취소|승인|결제)]""")
    private val BRACKET_ISSUER = Regex("""\[[^\]\n]*(카드|체크|은행|뱅크|페이)[^\]\n]*]""")
    private val ISSUER_WORD = Regex("""([가-힣A-Za-z]+(?:카드|체크|은행|뱅크|페이|머니))""")
    private val LAST4 = Regex("""\((\d{4})\)""")
    private val MASKED_NAME = Regex("""^[가-힣]\*[가-힣]{1,3}(님)?$""")

    private val KEYWORDS = listOf("승인", "결제", "취소", "출금", "입금", "사용")

    /** 광고·이벤트 알림은 결제가 아니다. */
    private val AD_WORDS = listOf("(광고)", "[광고]", "쿠폰", "이벤트")
    private val IGNORE_BEFORE_AMOUNT = listOf("누적", "잔액", "한도", "가능")
    private val NOISE_WORDS = Regex("""(일시불|\d+개월|할부|사용|승인|결제|님)""")
    private val MONEY_WORDS = Regex("""입출금|입금|출금|승인|결제|취소|사용""")

    /**
     * @param text 알림 본문 (제목과 본문을 줄바꿈으로 이어 붙인 것)
     * @param postedAt 알림이 도착한 시각. 문구에 연도가 없어서 연도를 정할 때 쓴다.
     * @param trustedSource 은행·카드·페이 앱에서 온 알림이면 그 앱 이름.
     *   이런 앱은 문구에 은행 이름이 없어도 결제로 읽는다. (예: 카카오뱅크 "입금 1,000원")
     *   카톡·문자·메일처럼 대화가 섞이는 곳에서 온 알림은 null로 둔다.
     * @param strictChat 카톡 같은 메신저에서 온 알림이면 true. 카드사 알림톡 형식
     *   ([…승인] 머리말, '금액:' 항목, [○○카드] 같은 대괄호 이름, [Web발신])일 때만 읽는다.
     *   친구가 "신한카드로 3만원 결제했어"라고 보낸 대화를 결제로 잡지 않으려는 것.
     * @return 결제 알림이 아니면 null
     */
    fun parse(
        text: String,
        postedAt: LocalDateTime,
        trustedSource: String? = null,
        strictChat: Boolean = false,
    ): ParsedPayment? {
        val t = text.replace("\r", "").trim()
        if (KEYWORDS.none { it in t }) return null
        if (AD_WORDS.any { it in t }) return null

        val header = HEADER.find(t)
        val labeledAmount = LABELED_AMOUNT.find(t)
        val issuer = header?.groupValues?.get(1)?.trim()?.ifBlank { null }
            ?: ISSUER_WORD.find(t)?.groupValues?.get(1)
            ?: trustedSource?.trim()?.ifBlank { null }

        // 카드사·은행 이름도, 항목 이름도 없으면 개인 대화일 가능성이 높아 건너뛴다.
        if (issuer == null && labeledAmount == null) return null
        if (strictChat && header == null && labeledAmount == null &&
            !BRACKET_ISSUER.containsMatchIn(t) && "[Web발신]" !in t
        ) return null

        val amount = labeledAmount?.groupValues?.get(1)?.toAmount()
            ?: firstPlainAmount(t)
            ?: return null
        if (amount <= 0) return null

        val type = when {
            header?.groupValues?.get(2)?.contains("취소") == true -> TxType.CANCEL
            Regex("""(승인|결제)\s*취소|취소\s*(승인|완료)""").containsMatchIn(t) -> TxType.CANCEL
            firstMoneyWord(t) == "입금" -> TxType.INCOME
            else -> TxType.EXPENSE
        }

        val dt = LABELED_DATETIME.find(t) ?: ANY_DATETIME.find(t)
        val occurredAt = dt?.let { toDateTime(it, postedAt) } ?: postedAt

        val merchant = LABELED_MERCHANT.find(t)?.groupValues?.get(1)?.cleanMerchant()
            ?: transferCounterpart(t, type)
            ?: guessMerchant(t)

        return ParsedPayment(
            amount = amount,
            merchant = merchant,
            occurredAt = occurredAt,
            type = type,
            issuer = issuer,
            cardLast4 = LAST4.find(t)?.groupValues?.get(1),
        )
    }

    private fun String.toAmount(): Long? = replace(",", "").toLongOrNull()

    /**
     * 문구에서 가장 먼저 나오는 돈 관련 낱말 (입금·출금·승인·결제·사용).
     * '입출금통장' 같은 계좌 이름 안의 '출금'은 세지 않는다.
     */
    private fun firstMoneyWord(t: String): String? {
        val cleaned = t.replace("입출금", "")
        return listOf("입금", "출금", "승인", "결제", "사용")
            .mapNotNull { k -> cleaned.indexOf(k).takeIf { it >= 0 }?.let { k to it } }
            .minByOrNull { it.second }?.first
    }

    private fun firstPlainAmount(t: String): Long? =
        AMOUNT.findAll(t).firstOrNull { m ->
            val before = t.substring(maxOf(0, m.range.first - 6), m.range.first)
            IGNORE_BEFORE_AMOUNT.none { it in before }
        }?.groupValues?.get(1)?.toAmount()

    private fun toDateTime(m: MatchResult, postedAt: LocalDateTime): LocalDateTime? {
        val (mo, d, h, mi) = m.destructured
        return try {
            var candidate = LocalDateTime.of(postedAt.year, mo.toInt(), d.toInt(), h.toInt(), mi.toInt())
            // 1월 1일에 받은 12월 31일 결제처럼, 미래 날짜가 되면 작년으로 본다.
            if (candidate.isAfter(postedAt.plusDays(1))) candidate = candidate.minusYears(1)
            candidate
        } catch (e: Exception) {
            null
        }
    }

    private val ARROW = Regex("""\s*(?:→|->|⇒|▶)\s*""")
    private val ACCOUNT = Regex("""[^\s()]*\(\d{3,6}\)""")

    /**
     * 송금 알림의 "보낸 쪽 → 받는 쪽" 줄에서 상대 이름을 뽑는다.
     * 입금이면 보낸 사람(왼쪽), 출금이면 받는 사람(오른쪽).
     * 예) "박진선 → 입출금통장(5413)" 입금 -> "박진선"
     */
    private fun transferCounterpart(t: String, type: TxType): String? {
        val line = t.lines().firstOrNull { ARROW.containsMatchIn(it) } ?: return null
        val parts = line.split(ARROW, limit = 2)
        if (parts.size < 2) return null
        val (left, right) = parts[0].trim() to parts[1].trim()
        val preferred = if (type == TxType.INCOME) left else right
        val other = if (type == TxType.INCOME) right else left
        fun clean(s: String) = s.replace(ACCOUNT, " ").cleanMerchant()
        return clean(preferred).ifBlank { clean(other) }.ifBlank { preferred.cleanMerchant() }.ifBlank { null }
    }

    /** 항목 이름이 없는 문자에서 가맹점을 추정한다. 못 찾으면 빈 문자열. */
    private fun guessMerchant(t: String): String {
        val lines = t.lines().map { it.trim().removePrefix("-").trim() }.filter { it.isNotEmpty() }

        // 1) 날짜가 들어 있는 줄에 날짜 뒤로 글자가 더 있으면 그게 가맹점이다. (한 줄 문자)
        for (line in lines) {
            val m = ANY_DATETIME.find(line) ?: continue
            val rest = line.substring(m.range.last + 1)
                .replace(AMOUNT, " ")
                .replace(NOISE_WORDS, " ")
                .cleanMerchant()
            if (rest.isNotEmpty()) return rest
        }

        // 1-2) 금액과 계좌가 한 줄에 있는 입출금 알림: "100원 박진선 입출금(4326)" -> "박진선"
        for (line in lines) {
            if (!AMOUNT.containsMatchIn(line) || !ACCOUNT.containsMatchIn(line)) continue
            if (IGNORE_BEFORE_AMOUNT.any { it in line }) continue
            val rest = line.replace(AMOUNT, " ")
                .replace(ACCOUNT, " ")
                .replace(MONEY_WORDS, " ")
                .replace(NOISE_WORDS, " ")
                .cleanMerchant()
            if (rest.isNotEmpty() && !MASKED_NAME.matches(rest)) return rest
        }

        // 2) 날짜 줄 다음에 오는 줄 중 금액·이름·누적 같은 것이 아닌 첫 줄.
        val dateIdx = lines.indexOfFirst { ANY_DATETIME.containsMatchIn(it) }
        val candidates = lines.withIndex().filter { (i, line) ->
            !line.startsWith("[") &&
                !AMOUNT.containsMatchIn(line) &&
                !ANY_DATETIME.containsMatchIn(line) &&
                !MASKED_NAME.matches(line) &&
                IGNORE_BEFORE_AMOUNT.none { it in line } &&
                !(ISSUER_WORD.containsMatchIn(line) && KEYWORDS.any { it in line }) &&
                // "입금", "출금 알림" 처럼 낱말뿐인 제목 줄은 가게 이름이 아니다
                line.replace(MONEY_WORDS, "").replace(Regex("""알림|완료|안내"""), "").isNotBlank() &&
                (dateIdx < 0 || i > dateIdx)
        }
        return candidates.firstOrNull()?.value?.cleanMerchant() ?: ""
    }

    private fun String.cleanMerchant(): String =
        replace(Regex("""\s+"""), " ").trim().trimEnd('.', ',')
}
