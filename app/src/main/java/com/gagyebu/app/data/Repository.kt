package com.gagyebu.app.data

import android.content.Context
import androidx.core.content.edit
import com.gagyebu.app.core.DuplicateChecker
import com.gagyebu.app.core.MerchantKey
import com.gagyebu.app.core.ParsedPayment
import com.gagyebu.app.core.PaymentParser
import com.gagyebu.app.core.TxType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** 예산과 알림 끈 앱 목록 같은 간단한 설정. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _budget = MutableStateFlow(sp.getLong("monthly_budget", 0L))
    val budget: StateFlow<Long> = _budget

    private val _blocked = MutableStateFlow(sp.getStringSet("blocked_sources", emptySet())!!.toSet())
    val blockedSources: StateFlow<Set<String>> = _blocked

    fun setBudget(value: Long) {
        sp.edit { putLong("monthly_budget", value) }
        _budget.value = value
    }

    fun setSourceBlocked(pkg: String, blocked: Boolean) {
        val next = if (blocked) _blocked.value + pkg else _blocked.value - pkg
        sp.edit { putStringSet("blocked_sources", next) }
        _blocked.value = next
    }

    // ----- 예산 알림 -----

    private val _alertEnabled = MutableStateFlow(sp.getBoolean("alert_enabled", true))
    val alertEnabled: StateFlow<Boolean> = _alertEnabled

    /** 예산의 몇 %를 쓰면 알릴지 (50~100) */
    private val _alertThreshold = MutableStateFlow(sp.getInt("alert_threshold", 80))
    val alertThreshold: StateFlow<Int> = _alertThreshold

    fun setAlertEnabled(on: Boolean) {
        sp.edit { putBoolean("alert_enabled", on) }
        _alertEnabled.value = on
    }

    fun setAlertThreshold(percent: Int) {
        val p = percent.coerceIn(50, 100)
        sp.edit { putInt("alert_threshold", p) }
        _alertThreshold.value = p
    }

    /** 이번 달에 이미 띄운 알림 단계 (0, 1, 2) */
    fun alertLevelSent(ym: YearMonth): Int = sp.getInt("alert_sent_$ym", 0)
    fun setAlertLevelSent(ym: YearMonth, level: Int) = sp.edit { putInt("alert_sent_$ym", level) }

    // ----- 새 결제 알림 -----

    /** 대기함에 결제가 들어오면 폰 알림을 띄울지 */
    private val _inboxNotify = MutableStateFlow(sp.getBoolean("inbox_notify", true))
    val inboxNotify: StateFlow<Boolean> = _inboxNotify

    fun setInboxNotify(on: Boolean) {
        sp.edit { putBoolean("inbox_notify", on) }
        _inboxNotify.value = on
    }

    /** 폰 알림 권한을 한 번 물어봤는지 (앱을 켤 때마다 묻지 않으려고) */
    var askedNotifyPermission: Boolean
        get() = sp.getBoolean("asked_notify_permission", false)
        set(value) = sp.edit { putBoolean("asked_notify_permission", value) }

    // ----- 그래프 모양 -----

    private val _chartStyle = MutableStateFlow(sp.getString("chart_style", ChartStyle.DONUT) ?: ChartStyle.DONUT)
    val chartStyle: StateFlow<String> = _chartStyle

    fun setChartStyle(style: String) {
        sp.edit { putString("chart_style", style) }
        _chartStyle.value = style
    }
}

/** 통계의 카테고리 그래프 모양 */
object ChartStyle {
    const val DONUT = "DONUT"
    const val PIE = "PIE"
    const val BAR = "BAR"
}

object Time {
    val zone: ZoneId get() = ZoneId.systemDefault()
    fun toMillis(t: LocalDateTime): Long = t.atZone(zone).toInstant().toEpochMilli()
    fun toLocal(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)
    fun monthStart(ym: YearMonth): Long = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

class Repository(private val db: AppDatabase, val prefs: Prefs) {

    private val inboxLock = Mutex()

    /** 내역이나 예산 설정이 바뀌면 신호를 보낸다. 예산 알림이 이걸 듣고 다시 계산한다. */
    val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    fun requestBudgetCheck() { changes.tryEmit(Unit) }

    suspend fun monthSpent(ym: YearMonth): Long =
        db.ledger().sumExpense(Time.monthStart(ym), Time.monthStart(ym.plusMonths(1)))

    /** 예산이나 알림 설정을 바꾸면 이번 달 알림 기록을 지우고 다시 계산한다. */
    fun setBudget(value: Long) {
        prefs.setBudget(value)
        prefs.setAlertLevelSent(YearMonth.now(), 0)
        requestBudgetCheck()
    }

    fun setAlertEnabled(on: Boolean) {
        prefs.setAlertEnabled(on)
        prefs.setAlertLevelSent(YearMonth.now(), 0)
        requestBudgetCheck()
    }

    fun setAlertThreshold(percent: Int) {
        prefs.setAlertThreshold(percent)
        prefs.setAlertLevelSent(YearMonth.now(), 0)
        requestBudgetCheck()
    }

    val categories: Flow<List<Category>> = db.categories().observeAll()
    val pendingList: Flow<List<PendingPayment>> = db.pending().observeByStatus(PendingStatus.PENDING)
    val discardedList: Flow<List<PendingPayment>> = db.pending().observeByStatus(PendingStatus.DISCARDED)
    val pendingCount: Flow<Int> = db.pending().observePendingCount()
    val sources: Flow<List<SourceApp>> = db.pending().observeSources()

    fun recent(limit: Int = 30): Flow<List<LedgerItem>> = db.ledger().observeRecent(limit)

    fun monthItems(ym: YearMonth): Flow<List<LedgerItem>> =
        db.ledger().observeRange(Time.monthStart(ym), Time.monthStart(ym.plusMonths(1)))

    /** from월 1일부터 to월 말일까지. */
    fun itemsBetween(from: YearMonth, to: YearMonth): Flow<List<LedgerItem>> =
        db.ledger().observeRange(Time.monthStart(from), Time.monthStart(to.plusMonths(1)))

    // ---------- 알림 → 대기함 ----------

    /**
     * 알림 한 건을 처리한다. 결제로 읽히고 새 결제면 대기함에 넣고 그 결제를 돌려준다.
     * 같은 결제가 이미 있으면(다른 앱으로 또 온 경우) 합친 횟수만 늘리고 null.
     * @param trustedSource 은행·카드·페이 앱에서 온 알림이면 그 앱 이름 (PaymentParser 참고)
     */
    suspend fun onNotification(
        pkg: String,
        label: String,
        text: String,
        postedAt: Long,
        trustedSource: String? = null,
    ): PendingPayment? {
        if (pkg in prefs.blockedSources.value) return null
        val parsed = PaymentParser.parse(text, Time.toLocal(postedAt), trustedSource) ?: return null
        return inboxLock.withLock { addParsed(parsed, pkg, label, text) }
    }

    private suspend fun addParsed(parsed: ParsedPayment, pkg: String, label: String, text: String): PendingPayment? {
        val at = Time.toMillis(parsed.occurredAt)
        val window = DuplicateChecker.WINDOW_MINUTES * 60_000
        val near = db.pending().inWindow(at - window, at + window)
        val dup = near.firstOrNull { DuplicateChecker.isSame(it.toParsed(), parsed) }
        if (dup != null) {
            // 같은 앱이 같은 알림을 다시 띄운 경우(업데이트)는 그냥 무시한다.
            if (dup.sourcePackage == pkg && dup.rawText == text) return null
            val labels = (dup.mergedLabels.split(",").filter { it.isNotBlank() } + label).distinct()
            db.pending().update(
                dup.copy(
                    mergedCount = dup.mergedCount + 1,
                    mergedLabels = labels.joinToString(","),
                    merchant = dup.merchant.ifBlank { parsed.merchant },
                    cardLast4 = dup.cardLast4 ?: parsed.cardLast4,
                )
            )
            return null
        }
        val kind = if (parsed.type == TxType.INCOME) Kind.INCOME else Kind.EXPENSE
        val row = PendingPayment(
            amount = parsed.amount,
            txType = parsed.type.name,
            merchant = parsed.merchant,
            occurredAt = at,
            issuer = parsed.issuer,
            cardLast4 = parsed.cardLast4,
            sourcePackage = pkg,
            sourceLabel = label,
            rawText = text,
            suggestedCategoryId = suggestCategory(parsed.merchant, kind),
        )
        val id = db.pending().insert(row)
        return row.copy(id = id)
    }

    suspend fun pendingCountNow(): Int = db.pending().countPending()

    private fun PendingPayment.toParsed() = ParsedPayment(
        amount = amount,
        merchant = merchant,
        occurredAt = Time.toLocal(occurredAt),
        type = TxType.valueOf(txType),
        issuer = issuer,
        cardLast4 = cardLast4,
    )

    /** 기억해 둔 가맹점이면 그 카테고리. 지운 카테고리나 종류가 다른 카테고리는 무시한다. */
    suspend fun suggestCategory(merchant: String, kind: String): Long? {
        if (merchant.isBlank()) return null
        val rule = db.rules().get(MerchantKey.exact(merchant))
            ?: db.rules().get("b:" + MerchantKey.brand(merchant))
            ?: return null
        val cat = db.categories().get(rule.categoryId) ?: return null
        return if (!cat.archived && cat.kind == kind) cat.id else null
    }

    suspend fun rememberMerchant(merchant: String, categoryId: Long) {
        if (merchant.isBlank()) return
        db.rules().put(MerchantRule(MerchantKey.exact(merchant), categoryId))
        val brand = MerchantKey.brand(merchant)
        if (brand.isNotBlank()) db.rules().put(MerchantRule("b:$brand", categoryId))
    }

    suspend fun savePending(p: PendingPayment, categoryId: Long?) {
        val isCancel = p.txType == TxType.CANCEL.name
        val kind = if (p.txType == TxType.INCOME.name) Kind.INCOME else Kind.EXPENSE
        db.ledger().insert(
            LedgerItem(
                kind = kind,
                amount = if (isCancel) -p.amount else p.amount,
                categoryId = categoryId,
                merchant = p.merchant.ifBlank { p.issuer ?: p.sourceLabel },
                memo = if (isCancel) "승인 취소" else "",
                occurredAt = p.occurredAt,
                pendingId = p.id,
            )
        )
        db.pending().update(p.copy(status = PendingStatus.SAVED))
        if (categoryId != null) rememberMerchant(p.merchant, categoryId)
        requestBudgetCheck()
    }

    /** choices: 사용자가 카드에서 고른 카테고리. 없으면 추천 카테고리(없으면 미분류). */
    suspend fun saveAllPending(choices: Map<Long, Long>) {
        inboxLock.withLock {
            db.pending().allPending().forEach { p ->
                savePending(p, choices[p.id] ?: p.suggestedCategoryId)
            }
        }
    }

    suspend fun discardPending(p: PendingPayment) =
        db.pending().update(p.copy(status = PendingStatus.DISCARDED))

    suspend fun restorePending(p: PendingPayment) =
        db.pending().update(p.copy(status = PendingStatus.PENDING))

    // ---------- 내역 ----------

    suspend fun getItem(id: Long): LedgerItem? = db.ledger().get(id)

    suspend fun upsertItem(item: LedgerItem): Long {
        val id = if (item.id == 0L) db.ledger().insert(item) else { db.ledger().update(item); item.id }
        requestBudgetCheck()
        return id
    }

    suspend fun deleteItem(id: Long) {
        db.ledger().delete(id)
        requestBudgetCheck()
    }

    // ---------- 카테고리 ----------

    suspend fun getCategory(id: Long): Category? = db.categories().get(id)

    suspend fun addCategory(name: String, emoji: String, kind: String, parentId: Long? = null): Long =
        db.categories().insert(
            Category(name = name, emoji = emoji, kind = kind, parentId = parentId,
                sortOrder = db.categories().maxOrder(kind) + 1)
        )

    suspend fun updateCategory(c: Category) = db.categories().update(c)

    suspend fun archiveCategory(c: Category) = db.categories().update(c.copy(archived = true))

    suspend fun ensureSeeded() {
        if (db.categories().count() > 0) return
        var order = 0
        suspend fun add(name: String, emoji: String, kind: String, parent: Long? = null): Long =
            db.categories().insert(Category(name = name, emoji = emoji, kind = kind, parentId = parent, sortOrder = order++))

        val food = add("식비", "🍜", Kind.EXPENSE)
        add("외식", "🍽️", Kind.EXPENSE, food)
        add("배달", "🛵", Kind.EXPENSE, food)
        add("장보기", "🥬", Kind.EXPENSE, food)
        add("카페", "☕", Kind.EXPENSE)
        add("교통", "🚌", Kind.EXPENSE)
        add("생활", "🛒", Kind.EXPENSE)
        add("구독", "📺", Kind.EXPENSE)
        add("주거·통신", "🏠", Kind.EXPENSE)
        add("의료", "💊", Kind.EXPENSE)
        add("취미", "🎮", Kind.EXPENSE)
        add("선물", "🎁", Kind.EXPENSE)
        add("기타", "📦", Kind.EXPENSE)
        add("용돈", "💵", Kind.INCOME)
        add("월급", "💼", Kind.INCOME)
        add("기타 수입", "🏦", Kind.INCOME)
    }
}
