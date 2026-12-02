package com.gagyebu.app.core

import java.time.Duration
import java.time.LocalDate

/** 같은 결제가 문자·알림톡·카드앱으로 여러 번 들어왔는지 판단한다. */
object DuplicateChecker {
    /** 몇 분 안에 들어온 같은 금액을 같은 결제로 볼지. 실제 알림으로 테스트하며 조정한다. */
    const val WINDOW_MINUTES = 3L

    fun isSame(a: ParsedPayment, b: ParsedPayment): Boolean {
        if (a.amount != b.amount || a.type != b.type) return false
        if (a.cardLast4 != null && b.cardLast4 != null && a.cardLast4 != b.cardLast4) return false
        val gap = Duration.between(a.occurredAt, b.occurredAt).abs().toMinutes()
        if (gap > WINDOW_MINUTES) return false
        // 가게 이름을 모르는 알림(예: 결제 메일은 '카카오페이'만 나옴)은 금액·시간만 같으면 같은 결제로 본다.
        if (unknownMerchant(a) || unknownMerchant(b)) return true
        return merchantsCompatible(a.merchant, b.merchant)
    }

    private fun unknownMerchant(p: ParsedPayment): Boolean =
        p.merchant.isBlank() || (p.issuer != null && MerchantKey.exact(p.merchant) == MerchantKey.exact(p.issuer))

    private fun merchantsCompatible(x: String, y: String): Boolean {
        if (x.isBlank() || y.isBlank()) return true
        val ex = MerchantKey.exact(x)
        val ey = MerchantKey.exact(y)
        return ex == ey || ex.contains(ey) || ey.contains(ex) || MerchantKey.brand(x) == MerchantKey.brand(y)
    }
}

/** 가맹점 이름을 기억해 두고 다음에 같은 카테고리를 채우기 위한 키. */
object MerchantKey {
    /** 띄어쓰기를 없앤 전체 이름. "삼동소바 오산갈곶점" -> "삼동소바오산갈곶점" */
    fun exact(merchant: String): String =
        merchant.replace(Regex("""\s+"""), "").lowercase()

    /** 지점명을 뺀 첫 단어. "삼동소바 오산갈곶점" -> "삼동소바" */
    fun brand(merchant: String): String =
        merchant.replace(Regex("""\(주\)|㈜|주식회사"""), " ")
            .trim().split(Regex("""\s+""")).firstOrNull().orEmpty().lowercase()
}

/** 금액 입력 키패드의 사칙연산. 곱셈·나눗셈을 먼저 계산한다. */
object Calculator {
    private val TOKEN = Regex("""\d+|[+\-*/]""")
    private fun isOp(s: String) = s.length == 1 && s[0] in "+-*/"

    fun evaluate(expr: String): Long {
        val toks = TOKEN.findAll(expr).map { it.value }.toMutableList()
        while (toks.isNotEmpty() && isOp(toks.last())) toks.removeAt(toks.lastIndex)
        while (toks.isNotEmpty() && isOp(toks.first())) toks.removeAt(0)
        if (toks.isEmpty()) return 0

        val nums = mutableListOf(toks[0].toDouble())
        val ops = mutableListOf<Char>()
        var i = 1
        while (i + 1 < toks.size) {
            val op = toks[i][0]
            val n = toks[i + 1].toDouble()
            when (op) {
                '*' -> nums[nums.lastIndex] = nums.last() * n
                '/' -> nums[nums.lastIndex] = if (n == 0.0) 0.0 else nums.last() / n
                else -> { ops += op; nums += n }
            }
            i += 2
        }
        var r = nums[0]
        ops.forEachIndexed { k, op -> r = if (op == '+') r + nums[k + 1] else r - nums[k + 1] }
        return Math.round(r)
    }

    /** 키 하나를 눌렀을 때 새 수식. key: 숫자, "00", "000", + - * /, "=", "C", "back" */
    fun press(expr: String, key: String): String = when {
        key == "C" -> ""
        key == "back" -> expr.dropLast(1)
        key == "=" -> maxOf(0, evaluate(expr)).toString()
        isOp(key) -> when {
            expr.isEmpty() -> expr
            isOp(expr.takeLast(1)) -> expr.dropLast(1) + key
            else -> expr + key
        }
        else -> {
            val last = Regex("""\d+$""").find(expr)?.value.orEmpty()
            when {
                expr.length >= 18 -> expr
                (key == "00" || key == "000") && (last.isEmpty() || last == "0") -> expr
                last == "0" -> expr.dropLast(1) + key
                else -> expr + key
            }
        }
    }

    fun hasOperator(expr: String): Boolean = expr.any { it in "+-*/" }
}

/** 한 달 예산 계산. */
object BudgetMath {
    /** 오늘을 포함해 이번 달에 남은 날. */
    fun daysLeft(today: LocalDate): Int = today.lengthOfMonth() - today.dayOfMonth + 1

    /** 남은 돈을 남은 날로 나눈 하루 권장 지출 (100원 단위 버림). */
    fun dailyAllowance(remaining: Long, today: LocalDate): Long = dailyAllowance(remaining, daysLeft(today))

    /** 남은 날을 직접 넣는 버전 (한 달 시작일을 바꾼 경우) */
    fun dailyAllowance(remaining: Long, daysLeft: Int): Long =
        if (remaining <= 0) 0 else (remaining / daysLeft.coerceAtLeast(1)) / 100 * 100

    /** 예산 대비 사용률 (0~100 이상 가능). 예산이 0이면 0. */
    fun usedPercent(spent: Long, budget: Long): Int =
        if (budget <= 0) 0 else Math.round(spent * 100.0 / budget).toInt()

    /**
     * 예산 알림 단계. 0 = 알림 없음, 1 = 설정한 %에 닿음, 2 = 예산을 넘음.
     * 한 달에 단계마다 한 번만 알리도록, 이미 알린 단계보다 높을 때만 알림을 띄운다.
     */
    fun alertLevel(spent: Long, budget: Long, thresholdPercent: Int): Int = when {
        budget <= 0 -> 0
        spent > budget -> 2
        spent * 100.0 / budget >= thresholdPercent -> 1
        else -> 0
    }
}
