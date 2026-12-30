package com.gagyebu.app.data

import com.gagyebu.app.core.Installments

import android.content.Context
import androidx.core.content.edit
import com.gagyebu.app.core.BrandCategories
import com.gagyebu.app.core.DuplicateChecker
import com.gagyebu.app.core.MerchantKey
import com.gagyebu.app.core.ParsedPayment
import com.gagyebu.app.core.PaymentParser
import com.gagyebu.app.core.Periods
import com.gagyebu.app.core.TxType
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/** 예산과 알림 끈 앱 목록 같은 간단한 설정. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 기본 소분류를 한 번 넣었는지 */
    var subsV2Done: Boolean
        get() = sp.getBoolean("subs_v2_done", false)
        set(v) = sp.edit { putBoolean("subs_v2_done", v) }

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

    // ----- 한 달 시작일 (1~28) -----

    private val _startDay = MutableStateFlow(Periods.clampDay(sp.getInt("month_start_day", 1)))
    val monthStartDay: StateFlow<Int> = _startDay

    fun setMonthStartDay(day: Int) {
        val d = Periods.clampDay(day)
        sp.edit { putInt("month_start_day", d) }
        _startDay.value = d
    }

    // ----- 고정지출·고정수입 -----

    private val _fixed = MutableStateFlow(ExtrasJson.fixedFromJson(sp.getString("fixed_items", null)))
    val fixedItems: StateFlow<List<FixedItem>> = _fixed

    fun setFixedItems(list: List<FixedItem>) {
        sp.edit { putString("fixed_items", ExtrasJson.fixedToJson(list)) }
        _fixed.value = list
    }

    // ----- 저축 -----

    private val _goals = MutableStateFlow(ExtrasJson.goalsFromJson(sp.getString("savings_goals", null)))
    val savingsGoals: StateFlow<List<SavingsGoal>> = _goals

    fun setSavingsGoals(list: List<SavingsGoal>) {
        sp.edit { putString("savings_goals", ExtrasJson.goalsToJson(list)) }
        _goals.value = list
    }

    /** '저축' 대분류 카테고리 id (-1 = 아직 없음) */
    var savingsParentId: Long
        get() = sp.getLong("savings_parent_id", -1L)
        set(value) = sp.edit { putLong("savings_parent_id", value) }

    // ----- 화면 (0.5.0) -----

    /** 화면 모드: system(폰 설정 따라) / light / dark */
    private val _theme = MutableStateFlow(sp.getString("theme", "system") ?: "system")
    val theme: StateFlow<String> = _theme
    fun setTheme(v: String) {
        sp.edit { putString("theme", v) }
        _theme.value = v
    }

    /** 넓은 화면(폴드 펼침)에서 달력과 목록 자리 바꾸기 */
    private val _homeSwap = MutableStateFlow(sp.getBoolean("home_swap", false))
    val homeSwap: StateFlow<Boolean> = _homeSwap
    fun setHomeSwap(v: Boolean) {
        sp.edit { putBoolean("home_swap", v) }
        _homeSwap.value = v
    }

    /** 달력에 무지출 데이(🌱) 표시 (기본 켜짐, 0.7.0) */
    private val _noSpendOn = MutableStateFlow(sp.getBoolean("no_spend_on", true))
    val noSpendOn: StateFlow<Boolean> = _noSpendOn
    fun setNoSpendOn(v: Boolean) {
        sp.edit { putBoolean("no_spend_on", v) }
        _noSpendOn.value = v
    }

    /** 달마다 결산 알림 (기본 켜짐, 0.7.0) */
    private val _reportOn = MutableStateFlow(sp.getBoolean("monthly_report_on", true))
    val monthlyReportOn: StateFlow<Boolean> = _reportOn
    fun setMonthlyReportOn(v: Boolean) {
        sp.edit { putBoolean("monthly_report_on", v) }
        _reportOn.value = v
    }
    /** 마지막으로 결산 알림을 보낸 기간 ("2026-11"). 처음 깔았을 때는 비어 있다 */
    var lastReportYm: String
        get() = sp.getString("last_report_ym", "") ?: ""
        set(v) = sp.edit { putString("last_report_ym", v) }

    /** 정기결제 제안에서 '아니요'를 고른 것 ("가게|금액") */
    private val _dismissedSubs = MutableStateFlow(sp.getStringSet("dismissed_subs", emptySet())!!.toSet())
    val dismissedSubs: StateFlow<Set<String>> = _dismissedSubs
    fun dismissSub(key: String) {
        val next = _dismissedSubs.value + key
        sp.edit { putStringSet("dismissed_subs", next) }
        _dismissedSubs.value = next
    }
    private fun setDismissedSubs(v: Set<String>) {
        sp.edit { putStringSet("dismissed_subs", v) }
        _dismissedSubs.value = v
    }

    /** 달력에서 하루 예산보다 많이 쓴 날 칠하기 (기본 꺼짐) */
    private val _tintOn = MutableStateFlow(sp.getBoolean("day_tint_on", false))
    val dayTintOn: StateFlow<Boolean> = _tintOn
    private val _tintColor = MutableStateFlow(sp.getString("day_tint_color", "orange") ?: "orange")
    val dayTintColor: StateFlow<String> = _tintColor
    fun setDayTint(on: Boolean, color: String = _tintColor.value) {
        sp.edit { putBoolean("day_tint_on", on); putString("day_tint_color", color) }
        _tintOn.value = on
        _tintColor.value = color
    }

    // ----- 카테고리 예산 (대분류 id -> 한 달 예산) -----

    private val _catBudgets = MutableStateFlow(catBudgetsFromJson(sp.getString("cat_budgets", null)))
    val catBudgets: StateFlow<Map<Long, Long>> = _catBudgets
    fun setCatBudget(categoryId: Long, amount: Long) {
        val next = if (amount > 0) _catBudgets.value + (categoryId to amount) else _catBudgets.value - categoryId
        sp.edit { putString("cat_budgets", catBudgetsToJson(next)) }
        _catBudgets.value = next
    }
    private fun setCatBudgets(map: Map<Long, Long>) {
        sp.edit { putString("cat_budgets", catBudgetsToJson(map)) }
        _catBudgets.value = map
    }
    fun catAlertLevelSent(ym: YearMonth, categoryId: Long): Int = sp.getInt("alert_sent_${ym}_c$categoryId", 0)
    fun setCatAlertLevelSent(ym: YearMonth, categoryId: Long, level: Int) =
        sp.edit { putInt("alert_sent_${ym}_c$categoryId", level) }
    /** 카테고리·카드 예산 알림 기록 지우기 */
    fun clearCatAlerts(ym: YearMonth) = sp.edit {
        sp.all.keys.filter { it.startsWith("alert_sent_${ym}_") }.forEach { remove(it) }
    }

    private fun catBudgetsToJson(map: Map<Long, Long>): String =
        JSONObject().apply { map.forEach { (k, v) -> put(k.toString(), v) } }.toString()

    private fun catBudgetsFromJson(json: String?): Map<Long, Long> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val o = JSONObject(json)
            o.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { it to o.optLong(k, 0L) } }
                .filter { it.second > 0 }.toMap()
        }.getOrDefault(emptyMap())
    }

    /** 마지막으로 '바뀐 점'을 보여준 버전 */
    var seenVersion: String?
        get() = sp.getString("seen_version", null)
        set(v) = sp.edit { putString("seen_version", v) }

    /** 홈 예산 카드 보기: total(남은 생활비) / card(카드별 사용률) */
    private val _homeBudgetView = MutableStateFlow(sp.getString("home_budget_view", "total") ?: "total")
    val homeBudgetView: StateFlow<String> = _homeBudgetView
    fun setHomeBudgetView(v: String) {
        sp.edit { putString("home_budget_view", v) }
        _homeBudgetView.value = v
    }

    // ----- 카드 (0.5.1) -----

    private val _cards = MutableStateFlow(ExtrasJson.cardsFromJson(sp.getString("pay_cards", null)))
    val cards: StateFlow<List<PayCard>> = _cards
    fun setCards(list: List<PayCard>) {
        sp.edit { putString("pay_cards", ExtrasJson.cardsToJson(list)) }
        _cards.value = list
    }
    fun cardAlertLevelSent(ym: YearMonth, cardId: Long): Int = sp.getInt("alert_sent_${ym}_k$cardId", 0)
    fun setCardAlertLevelSent(ym: YearMonth, cardId: Long, level: Int) =
        sp.edit { putInt("alert_sent_${ym}_k$cardId", level) }

    // ----- 백업 -----

    fun toJson(): JSONObject = JSONObject().apply {
        put("budget", budget.value)
        put("blocked", JSONArray(blockedSources.value.toList()))
        put("alertEnabled", alertEnabled.value)
        put("alertThreshold", alertThreshold.value)
        put("inboxNotify", inboxNotify.value)
        put("chartStyle", chartStyle.value)
        put("monthStartDay", monthStartDay.value)
        put("fixed", ExtrasJson.fixedToJson(fixedItems.value))
        put("goals", ExtrasJson.goalsToJson(savingsGoals.value))
        put("savingsParentId", savingsParentId)
        put("theme", theme.value)
        put("homeSwap", homeSwap.value)
        put("dayTintOn", dayTintOn.value)
        put("dayTintColor", dayTintColor.value)
        put("catBudgets", catBudgetsToJson(catBudgets.value))
        put("cards", ExtrasJson.cardsToJson(cards.value))
        put("noSpendOn", noSpendOn.value)
        put("monthlyReportOn", monthlyReportOn.value)
        put("dismissedSubs", org.json.JSONArray(dismissedSubs.value.toList()))
    }

    fun restore(o: JSONObject) {
        setBudget(o.optLong("budget", 0L))
        val blockedArr = o.optJSONArray("blocked") ?: JSONArray()
        val blocked = (0 until blockedArr.length()).map { blockedArr.getString(it) }.toSet()
        sp.edit { putStringSet("blocked_sources", blocked) }
        _blocked.value = blocked
        setAlertEnabled(o.optBoolean("alertEnabled", true))
        setAlertThreshold(o.optInt("alertThreshold", 80))
        setInboxNotify(o.optBoolean("inboxNotify", true))
        setChartStyle(o.optString("chartStyle", ChartStyle.DONUT))
        setMonthStartDay(o.optInt("monthStartDay", 1))
        setFixedItems(ExtrasJson.fixedFromJson(o.optString("fixed", "")))
        setSavingsGoals(ExtrasJson.goalsFromJson(o.optString("goals", "")))
        savingsParentId = o.optLong("savingsParentId", -1L)
        // 0.5.0 이전 백업에는 없는 값들: 없으면 지금 설정을 그대로 둔다
        if (o.has("theme")) setTheme(o.optString("theme", "system"))
        if (o.has("homeSwap")) setHomeSwap(o.optBoolean("homeSwap", false))
        if (o.has("dayTintOn")) setDayTint(o.optBoolean("dayTintOn", false), o.optString("dayTintColor", "orange"))
        if (o.has("catBudgets")) setCatBudgets(catBudgetsFromJson(o.optString("catBudgets", "")))
        if (o.has("cards")) setCards(ExtrasJson.cardsFromJson(o.optString("cards", "")))
        if (o.has("noSpendOn")) setNoSpendOn(o.optBoolean("noSpendOn", true))
        if (o.has("monthlyReportOn")) setMonthlyReportOn(o.optBoolean("monthlyReportOn", true))
        o.optJSONArray("dismissedSubs")?.let { a -> setDismissedSubs((0 until a.length()).map { a.optString(it) }.toSet()) }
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
    fun dayStart(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
}

/** 방금 한 일을 되돌리는 함수 */
typealias Undo = suspend () -> Unit

data class UndoEvent(val message: String, val undo: Undo, val at: Long = System.nanoTime())

/** 고정지출로 대기함에 올린 항목의 출처 표시 */
const val FIXED_SOURCE = "gagyebu.fixed"

class Repository(private val db: AppDatabase, val prefs: Prefs) {

    private val inboxLock = Mutex()

    /** 내역이나 예산 설정이 바뀌면 신호를 보낸다. 예산 알림이 이걸 듣고 다시 계산한다. */
    val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    fun requestBudgetCheck() { changes.tryEmit(Unit) }

    // ---------- 한 달 기간 (시작일 설정 반영) ----------

    fun startDay(): Int = prefs.monthStartDay.value

    /** 오늘이 속한 기간 */
    fun currentPeriod(): YearMonth = Periods.current(LocalDate.now(), startDay())

    fun periodStartMillis(ym: YearMonth, startDay: Int = startDay()): Long = Time.dayStart(Periods.start(ym, startDay))
    fun periodEndMillis(ym: YearMonth, startDay: Int = startDay()): Long = Time.dayStart(Periods.endExclusive(ym, startDay))

    /** '저축' 대분류와 그 소분류 id. 이 카테고리로 저장한 돈은 지출 합계에서 뺀다. */
    fun savingIds(cats: List<Category>): Set<Long> {
        val parent = prefs.savingsParentId
        if (parent <= 0) return emptySet()
        return cats.filter { it.id == parent || it.parentId == parent }.map { it.id }.toSet()
    }

    /** 기간 동안 대분류별로 쓴 돈 (카테고리 예산 알림용) */
    suspend fun periodSpentByTop(ym: YearMonth): Map<Long, Long> {
        val cats = db.categories().all().associateBy { it.id }
        return db.ledger().rangeList(periodStartMillis(ym), periodEndMillis(ym))
            .filter { it.kind == Kind.EXPENSE }
            .mapNotNull { item ->
                val c = item.categoryId?.let { cats[it] } ?: return@mapNotNull null
                (c.parentId ?: c.id) to item.amount
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, v) -> v.sum() }
    }

    suspend fun categoryName(id: Long): String? = db.categories().get(id)?.name

    /** 기간 동안 쓴 돈 (저축 빼고, 승인 취소는 빼서 계산) */
    suspend fun periodSpent(ym: YearMonth): Long {
        val saving = savingIds(db.categories().all())
        return db.ledger().rangeList(periodStartMillis(ym), periodEndMillis(ym))
            .filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }
            .sumOf { it.amount }
    }

    /** 예산이나 알림 설정을 바꾸면 이번 기간 알림 기록을 지우고 다시 계산한다. */
    // ---------- 카드 ----------

    /** 카드 추가·고치기 (id 0이면 새로) */
    fun saveCard(card: PayCard): Long {
        val list = prefs.cards.value
        return if (card.id == 0L) {
            val id = (list.maxOfOrNull { it.id } ?: 0L) + 1
            prefs.setCards(list + card.copy(id = id))
            id
        } else {
            val old = list.firstOrNull { it.id == card.id }
            prefs.setCards(list.map { if (it.id == card.id) card else it })
            if (old?.budget != card.budget) {
                prefs.setCardAlertLevelSent(currentPeriod(), card.id, 0)
                requestBudgetCheck()
            }
            card.id
        }
    }

    /** 카드 지우기: 목록에서만 숨긴다 (지난 내역의 카드 이름은 남음) */
    fun archiveCard(id: Long) = prefs.setCards(prefs.cards.value.map { if (it.id == id) it.copy(archived = true, budget = 0) else it })

    private val cardLock = Mutex()

    /**
     * 결제 알림의 카드사·끝자리로 카드를 찾는다. 처음 보는 카드면 '신한체크 1234'처럼 만들어 둔다.
     * 카드 정보가 없는 알림(카카오뱅크 이체 등)은 null.
     */
    suspend fun cardFor(issuer: String?, last4: String?): Long? = cardLock.withLock {
        // '카카오페이머니'·'네이버페이포인트'처럼 페이 뒤에 붙은 말은 떼고 같은 페이로 본다
        val iss = issuer?.trim()?.replace(PAY_SUFFIX, "$1")?.ifBlank { null }
        val l4 = last4?.trim()?.ifBlank { null }
        if (iss == null && l4 == null) return@withLock null
        // 지운 카드도 찾는다: 지운 카드의 알림이면 카드를 비워 두고 다시 만들지 않는다
        val all = prefs.cards.value.sortedBy { it.archived }
        val found = if (l4 != null) {
            all.firstOrNull { it.last4 == l4 }
        } else {
            // 끝자리가 없으면 발급사나 카드 이름이 같은 카드 (직접 만든 '카카오페이' 카드도 찾게)
            all.firstOrNull { it.last4 == null && (it.issuer == iss || it.name.trim() == iss) }
        }
        if (found != null) return@withLock if (found.archived) null else found.id
        saveCard(PayCard(id = 0, name = listOfNotNull(iss ?: "카드", l4).joinToString(" "), last4 = l4, issuer = iss))
    }

    suspend fun cardFor(p: PendingPayment): Long? =
        if (p.txType == TxType.INCOME.name || p.sourcePackage == FIXED_SOURCE) null else cardFor(p.issuer, p.cardLast4)

    /** 기간 동안 카드별로 쓴 돈 (저축 빼고) */
    suspend fun periodSpentByCard(ym: YearMonth): Map<Long, Long> {
        val saving = savingIds(db.categories().all())
        return db.ledger().rangeList(periodStartMillis(ym), periodEndMillis(ym))
            .filter { it.kind == Kind.EXPENSE && it.cardId != null && it.categoryId !in saving }
            .groupBy { it.cardId!! }
            .mapValues { (_, v) -> v.sumOf { it.amount } }
    }

    fun setCatBudget(categoryId: Long, amount: Long) {
        prefs.setCatBudget(categoryId, amount)
        prefs.setCatAlertLevelSent(currentPeriod(), categoryId, 0)
        requestBudgetCheck()
    }

    fun setBudget(value: Long) {
        prefs.setBudget(value)
        prefs.setAlertLevelSent(currentPeriod(), 0)
        requestBudgetCheck()
    }

    fun setAlertEnabled(on: Boolean) {
        prefs.setAlertEnabled(on)
        prefs.setAlertLevelSent(currentPeriod(), 0)
        prefs.clearCatAlerts(currentPeriod())
        requestBudgetCheck()
    }

    fun setAlertThreshold(percent: Int) {
        prefs.setAlertThreshold(percent)
        prefs.setAlertLevelSent(currentPeriod(), 0)
        prefs.clearCatAlerts(currentPeriod())
        requestBudgetCheck()
    }

    fun setMonthStartDay(day: Int) {
        prefs.setMonthStartDay(day)
        prefs.setAlertLevelSent(currentPeriod(), 0)
        prefs.clearCatAlerts(currentPeriod())
        requestBudgetCheck()
    }

    val categories: Flow<List<Category>> = db.categories().observeAll()
    val pendingList: Flow<List<PendingPayment>> = db.pending().observeByStatus(PendingStatus.PENDING)
    val discardedList: Flow<List<PendingPayment>> = db.pending().observeByStatus(PendingStatus.DISCARDED)
    val pendingCount: Flow<Int> = db.pending().observePendingCount()
    /** 한 기간의 내역 (결산용) */
    suspend fun itemsInPeriod(ym: YearMonth): List<LedgerItem> =
        db.ledger().rangeList(periodStartMillis(ym), periodEndMillis(ym))

    suspend fun allCategories(): List<Category> = db.categories().all()

    suspend fun firstItemAtNow(): Long? = db.ledger().firstAt()

        /** 가장 처음 기록한 내역 시각 (없으면 null) */
    val firstItemAt: Flow<Long?> = db.ledger().observeFirstAt()
    val sources: Flow<List<SourceApp>> =
        db.pending().observeSources().map { list -> list.filter { it.sourcePackage != FIXED_SOURCE } }

    fun recent(limit: Int = 30): Flow<List<LedgerItem>> = db.ledger().observeRecent(limit)

    /** 한 기간(시작일 반영)의 내역 */
    fun monthItems(ym: YearMonth, startDay: Int = startDay()): Flow<List<LedgerItem>> =
        db.ledger().observeRange(periodStartMillis(ym, startDay), periodEndMillis(ym, startDay))

    /** from 기간 첫날부터 to 기간 마지막 날까지 */
    fun itemsBetween(from: YearMonth, to: YearMonth, startDay: Int = startDay()): Flow<List<LedgerItem>> =
        db.ledger().observeRange(periodStartMillis(from, startDay), periodEndMillis(to, startDay))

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
        strictChat: Boolean = false,
    ): PendingPayment? {
        if (pkg in prefs.blockedSources.value) return null
        val parsed = PaymentParser.parse(text, Time.toLocal(postedAt), trustedSource, strictChat) ?: return null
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
            // 먼저 온 알림에 가게 이름이 없거나 결제사 이름뿐이면(예: 카카오페이 메일) 나중 알림의 가게 이름을 쓴다
            val dupUnknown = dup.merchant.isBlank() || dup.merchant == dup.issuer
            val newUnknown = parsed.merchant.isBlank() || parsed.merchant == parsed.issuer
            val merchant = if (dupUnknown && !newUnknown) parsed.merchant else dup.merchant
            val kind = if (parsed.type == TxType.INCOME) Kind.INCOME else Kind.EXPENSE
            db.pending().update(
                dup.copy(
                    mergedCount = dup.mergedCount + 1,
                    mergedLabels = labels.joinToString(","),
                    merchant = merchant,
                    cardLast4 = dup.cardLast4 ?: parsed.cardLast4,
                    suggestedCategoryId = if (merchant != dup.merchant) {
                        suggestCategory(merchant, kind) ?: dup.suggestedCategoryId
                    } else {
                        dup.suggestedCategoryId
                    },
                )
            )
            return null
        }
        val kind = if (parsed.type == TxType.INCOME) Kind.INCOME else Kind.EXPENSE
        // 고정지출과 금액이 같고 그 날짜 무렵이면 고정지출의 카테고리를 쓰고, 미리 올려둔 고정지출 항목은 치운다.
        val fixed = matchFixed(parsed.amount, kind, parsed.occurredAt.toLocalDate())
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
            suggestedCategoryId = suggestCategory(parsed.merchant, kind) ?: fixed?.categoryId,
        )
        val id = db.pending().insert(row)
        return row.copy(id = id)
    }

    // ---------- 고정지출·고정수입 ----------

    private fun ymKey(ym: YearMonth) = ym.toString()

    /**
     * 금액·종류가 같고 정한 날 ±3일 안의 고정 항목을 찾는다. 찾으면 그 달은 처리한 것으로 표시하고,
     * 미리 대기함에 올려둔 고정 항목이 있으면 버린다(실제 알림이 왔으니까).
     */
    private suspend fun matchFixed(amount: Long, kind: String, date: LocalDate): FixedItem? {
        val ym = YearMonth.from(date)
        val f = prefs.fixedItems.value.firstOrNull {
            it.active && it.amount == amount && it.kind == kind &&
                kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(it.dueDate(ym), date)) <= 3
        } ?: return null
        val due = f.dueDate(ym)
        db.pending().inWindow(Time.dayStart(due.minusDays(3)), Time.dayStart(due.plusDays(4)))
            .filter { it.sourcePackage == FIXED_SOURCE && it.status == PendingStatus.PENDING && it.amount == amount }
            .forEach { db.pending().update(it.copy(status = PendingStatus.DISCARDED, discardedAt = System.currentTimeMillis())) }
        prefs.setFixedItems(prefs.fixedItems.value.map { if (it.id == f.id) it.copy(lastMonth = ymKey(ym)) else it })
        return f
    }

    /**
     * 정한 날이 지난 고정 항목을 대기함에 올린다. 그 무렵 같은 금액의 결제가 이미 있으면 올리지 않는다.
     * 앱을 켤 때와 홈 화면을 열 때 부른다.
     */
    suspend fun runFixedItems(today: LocalDate = LocalDate.now()): Int = inboxLock.withLock {
        val ym = YearMonth.from(today)
        var added = 0
        val updated = prefs.fixedItems.value.map { f ->
            val due = f.dueDate(ym)
            if (!f.active || f.lastMonth == ymKey(ym) || today.isBefore(due)) return@map f
            val from = Time.dayStart(due.minusDays(3))
            val to = Time.dayStart(due.plusDays(4))
            val already = db.pending().inWindow(from, to).any {
                it.amount == f.amount && (if (it.txType == TxType.INCOME.name) Kind.INCOME else Kind.EXPENSE) == f.kind
            } || db.ledger().rangeList(from, to).any { it.amount == f.amount && it.kind == f.kind }
            if (!already) {
                db.pending().insert(
                    PendingPayment(
                        amount = f.amount,
                        txType = if (f.kind == Kind.INCOME) TxType.INCOME.name else TxType.EXPENSE.name,
                        merchant = f.name,
                        occurredAt = Time.toMillis(LocalDateTime.of(due, LocalTime.of(9, 0))),
                        issuer = null,
                        cardLast4 = null,
                        sourcePackage = FIXED_SOURCE,
                        sourceLabel = if (f.kind == Kind.INCOME) "고정수입" else "고정지출",
                        rawText = "고정: ${f.name}",
                        suggestedCategoryId = f.categoryId,
                    )
                )
                added++
            }
            f.copy(lastMonth = ymKey(ym))
        }
        if (updated != prefs.fixedItems.value) prefs.setFixedItems(updated)
        added
    }

    fun saveFixed(item: FixedItem) {
        val list = prefs.fixedItems.value
        val next = if (item.id == 0L) {
            // 이번 달 날짜가 이미 지났으면 이번 달 것은 이미 냈다고 보고 다음 달부터 올린다
            val ym = YearMonth.now()
            val passed = !LocalDate.now().isBefore(item.dueDate(ym))
            list + item.copy(id = (list.maxOfOrNull { it.id } ?: 0L) + 1, lastMonth = if (passed) ymKey(ym) else null)
        } else {
            list.map { if (it.id == item.id) item else it }
        }
        prefs.setFixedItems(next)
    }

    fun deleteFixed(id: Long) = prefs.setFixedItems(prefs.fixedItems.value.filterNot { it.id == id })

    // ---------- 저축 ----------

    /** '저축' 대분류가 없으면 만든다. */
    suspend fun ensureSavingsCategory(): Long {
        val known = prefs.savingsParentId
        val existing = if (known > 0) db.categories().get(known) else null
        if (existing != null && !existing.archived) return existing.id
        val byName = db.categories().all().firstOrNull {
            it.kind == Kind.EXPENSE && it.parentId == null && !it.archived && it.name == "저축"
        }
        val id = byName?.id ?: addCategory("저축", "🐷", Kind.EXPENSE)
        prefs.savingsParentId = id
        return id
    }

    /** 저축 목표 추가: '저축' 아래 소분류를 함께 만든다. */
    suspend fun addSavingsGoal(name: String, emoji: String, start: LocalDate, target: Long) {
        val parent = ensureSavingsCategory()
        val catId = addCategory(name, emoji, Kind.EXPENSE, parent)
        val list = prefs.savingsGoals.value
        prefs.setSavingsGoals(list + SavingsGoal((list.maxOfOrNull { it.id } ?: 0L) + 1, name, emoji, start, target, catId))
    }

    suspend fun updateSavingsGoal(g: SavingsGoal) {
        prefs.setSavingsGoals(prefs.savingsGoals.value.map { if (it.id == g.id) g else it })
        db.categories().get(g.categoryId)?.let { db.categories().update(it.copy(name = g.name, emoji = g.emoji)) }
    }

    /** 목표만 지운다. 그동안 모은 내역은 '저축'에 그대로 남는다. */
    suspend fun deleteSavingsGoal(g: SavingsGoal) {
        prefs.setSavingsGoals(prefs.savingsGoals.value.filterNot { it.id == g.id })
        db.categories().get(g.categoryId)?.let { db.categories().update(it.copy(archived = true)) }
    }

    /** 저축으로 저장한 모든 내역 (목표별 합계 계산용) */
    fun savingItems(): Flow<List<LedgerItem>> = db.ledger().observeRange(0L, Long.MAX_VALUE)

    /** 모든 기간의 내역 (목록·검색의 '전체 기간') */
    fun allItems(): Flow<List<LedgerItem>> = db.ledger().observeRange(0L, Long.MAX_VALUE)

    // ---------- 되돌리기 ----------

    /** 방금 한 일을 되돌리는 알림. 화면 아래 '되돌리기'로 보여준다. */
    val undoEvents = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 4)
    fun offerUndo(message: String, undo: Undo) {
        undoEvents.tryEmit(UndoEvent(message, undo))
    }

    /** 가맹점 기억(정확한 이름·브랜드)을 바꾸기 전 상태 */
    private suspend fun rulesBefore(merchant: String): List<Pair<String, MerchantRule?>> {
        if (merchant.isBlank()) return emptyList()
        val keys = listOfNotNull(MerchantKey.exact(merchant), MerchantKey.brand(merchant).takeIf { it.isNotBlank() }?.let { "b:$it" })
        return keys.map { it to db.rules().get(it) }
    }

    private suspend fun restoreRules(before: List<Pair<String, MerchantRule?>>) {
        before.forEach { (key, rule) -> if (rule == null) db.rules().delete(key) else db.rules().put(rule) }
    }

    // ---------- 백업·내보내기 ----------

    suspend fun exportBackupJson(): String {
        val o = JSONObject()
        o.put("app", "gagyebu")
        o.put("version", 1)
        o.put("exportedAt", LocalDateTime.now().toString())
        o.put("categories", JSONArray().apply {
            db.categories().all().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("name", c.name); put("emoji", c.emoji); put("kind", c.kind)
                    put("parentId", c.parentId ?: -1L); put("sortOrder", c.sortOrder); put("archived", c.archived)
                })
            }
        })
        o.put("ledger", JSONArray().apply {
            db.ledger().all().forEach { i ->
                put(JSONObject().apply {
                    put("id", i.id); put("kind", i.kind); put("amount", i.amount); put("categoryId", i.categoryId ?: -1L)
                    put("merchant", i.merchant); put("memo", i.memo); put("occurredAt", i.occurredAt)
                    put("pendingId", i.pendingId ?: -1L); put("createdAt", i.createdAt); put("cardId", i.cardId ?: -1L)
                })
            }
        })
        o.put("pending", JSONArray().apply {
            db.pending().all().forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("amount", p.amount); put("txType", p.txType); put("merchant", p.merchant)
                    put("occurredAt", p.occurredAt); put("issuer", p.issuer ?: ""); put("cardLast4", p.cardLast4 ?: "")
                    put("sourcePackage", p.sourcePackage); put("sourceLabel", p.sourceLabel); put("rawText", p.rawText)
                    put("mergedCount", p.mergedCount); put("mergedLabels", p.mergedLabels)
                    put("suggestedCategoryId", p.suggestedCategoryId ?: -1L); put("status", p.status); put("receivedAt", p.receivedAt); p.discardedAt?.let { put("discardedAt", it) }
                })
            }
        })
        o.put("rules", JSONArray().apply {
            db.rules().all().forEach { r ->
                put(JSONObject().apply { put("key", r.key); put("categoryId", r.categoryId); put("updatedAt", r.updatedAt) })
            }
        })
        o.put("prefs", prefs.toJson())
        return o.toString()
    }

    /** 백업 파일로 지금 데이터를 통째로 바꾼다. 형식이 맞지 않으면 예외. */
    suspend fun importBackupJson(json: String) {
        val o = JSONObject(json)
        require(o.optString("app") == "gagyebu") { "가계부 백업 파일이 아니에요" }
        fun JSONObject.optId(name: String): Long? = optLong(name, -1L).takeIf { it > 0 }
        fun arr(name: String): List<JSONObject> {
            val a = o.optJSONArray(name) ?: JSONArray()
            return (0 until a.length()).map { a.getJSONObject(it) }
        }
        val cats = arr("categories").map { c ->
            Category(
                id = c.getLong("id"), name = c.getString("name"), emoji = c.getString("emoji"), kind = c.getString("kind"),
                parentId = c.optId("parentId"), sortOrder = c.optInt("sortOrder"), archived = c.optBoolean("archived"),
            )
        }
        val items = arr("ledger").map { i ->
            LedgerItem(
                id = i.getLong("id"), kind = i.getString("kind"), amount = i.getLong("amount"), categoryId = i.optId("categoryId"),
                merchant = i.optString("merchant"), memo = i.optString("memo"), occurredAt = i.getLong("occurredAt"),
                pendingId = i.optId("pendingId"), createdAt = i.optLong("createdAt", System.currentTimeMillis()),
                cardId = i.optId("cardId"),
            )
        }
        val pend = arr("pending").map { p ->
            PendingPayment(
                id = p.getLong("id"), amount = p.getLong("amount"), txType = p.getString("txType"), merchant = p.optString("merchant"),
                occurredAt = p.getLong("occurredAt"), issuer = p.optString("issuer").ifBlank { null },
                cardLast4 = p.optString("cardLast4").ifBlank { null }, sourcePackage = p.optString("sourcePackage"),
                sourceLabel = p.optString("sourceLabel"), rawText = p.optString("rawText"), mergedCount = p.optInt("mergedCount"),
                mergedLabels = p.optString("mergedLabels"), suggestedCategoryId = p.optId("suggestedCategoryId"),
                status = p.optString("status", PendingStatus.PENDING), receivedAt = p.optLong("receivedAt"), discardedAt = if (p.has("discardedAt")) p.optLong("discardedAt") else null,
            )
        }
        val rules = arr("rules").map { r -> MerchantRule(r.getString("key"), r.getLong("categoryId"), r.optLong("updatedAt")) }

        db.withTransaction {
            db.ledger().deleteAll()
            db.pending().deleteAll()
            db.rules().deleteAll()
            db.categories().deleteAll()
            db.categories().insertAll(cats)
            db.ledger().insertAll(items)
            db.pending().insertAll(pend)
            db.rules().insertAll(rules)
        }
        o.optJSONObject("prefs")?.let { prefs.restore(it) }
        requestBudgetCheck()
    }

    /** 엑셀에서 열 수 있는 CSV (한글이 깨지지 않게 맨 앞에 BOM) */
    suspend fun exportCsv(): String {
        val cats = db.categories().all().associateBy { it.id }
        val fmtDate = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val fmtTime = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
        fun esc(v: String) = if (v.any { it == ',' || it == '"' || it == '\n' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
        val sb = StringBuilder("\uFEFF")
        val cards = prefs.cards.value.associateBy { it.id }
        sb.append("날짜,시간,구분,대분류,소분류,사용처,금액,메모,카드\n")
        db.ledger().all().sortedBy { it.occurredAt }.forEach { i ->
            val t = Time.toLocal(i.occurredAt)
            val c = i.categoryId?.let { cats[it] }
            val parent = c?.parentId?.let { cats[it] }
            val top = parent ?: c
            val sub = if (parent != null) c else null
            sb.append(listOf(
                t.format(fmtDate), t.format(fmtTime), if (i.kind == Kind.INCOME) "수입" else "지출",
                top?.name ?: "미분류", sub?.name ?: "", i.merchant, i.amount.toString(), i.memo,
                i.cardId?.let { cards[it]?.name } ?: "",
            ).joinToString(",") { esc(it) }).append("\n")
        }
        return sb.toString()
    }

    // ---------- 대기함에서 고쳐서 저장 ----------

    suspend fun getPending(id: Long): PendingPayment? = db.pending().get(id)

    /** 내역 입력 화면에서 고친 내용으로 저장하고, 대기함 항목은 저장됨으로 표시한다. */
    suspend fun savePendingAs(pendingId: Long, item: LedgerItem, months: Int = 1) {
        insertSplit(item.copy(id = 0L, pendingId = pendingId), months)
        db.pending().get(pendingId)?.let { db.pending().update(it.copy(status = PendingStatus.SAVED)) }
        if (item.categoryId != null) rememberMerchant(item.merchant, item.categoryId)
        requestBudgetCheck()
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
        // 1) 내가 전에 분류한 가게
        val rule = db.rules().get(MerchantKey.exact(merchant))
            ?: db.rules().get("b:" + MerchantKey.brand(merchant))
        if (rule != null) {
            val cat = db.categories().get(rule.categoryId)
            if (cat != null && !cat.archived && cat.kind == kind) return cat.id
        }
        // 2) 많이 가는 브랜드·가게 종류 (스타벅스 → 카페, 코스트코 → 식비>장보기)
        if (kind != Kind.EXPENSE) return null
        val path = BrandCategories.guess(merchant) ?: return null
        return categoryByPath(path)
    }

    /** "식비>외식" 같은 이름 경로로 카테고리 찾기. 소분류가 없으면 대분류, 대분류도 없으면 null */
    private suspend fun categoryByPath(path: String): Long? {
        val names = path.split(">")
        val all = db.categories().all().filter { !it.archived && it.kind == Kind.EXPENSE }
        val parent = all.firstOrNull { it.parentId == null && it.name == names[0] } ?: return null
        val child = names.getOrNull(1)?.let { n -> all.firstOrNull { it.parentId == parent.id && it.name == n } }
        return (child ?: parent).id
    }

    suspend fun rememberMerchant(merchant: String, categoryId: Long) {
        if (merchant.isBlank()) return
        db.rules().put(MerchantRule(MerchantKey.exact(merchant), categoryId))
        val brand = MerchantKey.brand(merchant)
        if (brand.isNotBlank()) db.rules().put(MerchantRule("b:$brand", categoryId))
    }

    suspend fun savePending(p: PendingPayment, categoryId: Long?, splitInstallments: Boolean = true): Undo {
        val isCancel = p.txType == TxType.CANCEL.name
        val kind = if (p.txType == TxType.INCOME.name) Kind.INCOME else Kind.EXPENSE
        val before = if (categoryId != null) rulesBefore(p.merchant) else emptyList()
        val cardId = runCatching { cardFor(p) }.getOrNull()
        // 할부 결제면 매달 나눠 넣는다 (대기함에서 '한 번에'를 고르면 나누지 않음)
        val months = if (splitInstallments && kind == Kind.EXPENSE && !isCancel) Installments.monthsIn(p.rawText) else 1
        val ledgerIds = insertSplit(
            LedgerItem(
                kind = kind,
                amount = if (isCancel) -p.amount else p.amount,
                categoryId = categoryId,
                merchant = p.merchant.ifBlank { p.issuer ?: p.sourceLabel },
                memo = if (isCancel) "승인 취소" else "",
                occurredAt = p.occurredAt,
                pendingId = p.id,
                cardId = cardId,
            ),
            months,
        )
        db.pending().update(p.copy(status = PendingStatus.SAVED))
        if (categoryId != null) rememberMerchant(p.merchant, categoryId)
        requestBudgetCheck()
        return {
            ledgerIds.forEach { db.ledger().delete(it) }
            db.pending().get(p.id)?.let { db.pending().update(it.copy(status = PendingStatus.PENDING)) }
            restoreRules(before)
            requestBudgetCheck()
        }
    }

    /**
     * 카테고리가 정해진 결제만 한꺼번에 저장한다 (고른 것 또는 추천된 것).
     * skip: 저장하지 않을 결제 (예: 내 계좌끼리 옮긴 돈). 돌려주는 값: 저장한 건수.
     */
    suspend fun saveAllPending(choices: Map<Long, Long>, skip: Set<Long> = emptySet(), noSplit: Set<Long> = emptySet()): Pair<Int, Undo> =
        inboxLock.withLock {
            val undos = mutableListOf<Undo>()
            db.pending().allPending().forEach { p ->
                if (p.id in skip) return@forEach
                val cat = choices[p.id] ?: p.suggestedCategoryId ?: return@forEach
                undos += savePending(p, cat, splitInstallments = p.id !in noSplit)
            }
            val undo: Undo = { undos.asReversed().forEach { it() } }
            undos.size to undo
        }

    /** 버리기. 되돌리기 함수를 돌려준다. */
    suspend fun discardPending(p: PendingPayment): Undo {
        db.pending().update(p.copy(status = PendingStatus.DISCARDED, discardedAt = System.currentTimeMillis()))
        return { db.pending().get(p.id)?.let { db.pending().update(it.copy(status = PendingStatus.PENDING, discardedAt = null)) } }
    }

    suspend fun restorePending(p: PendingPayment) =
        db.pending().update(p.copy(status = PendingStatus.PENDING, discardedAt = null))

    /** 버린 지 30일 지난 알림 지우기 (앱 시작할 때) */
    suspend fun purgeOldDiscarded(): Int =
        db.pending().purgeDiscarded(System.currentTimeMillis() - DISCARD_KEEP_DAYS * 86_400_000L)

    /** 버린 알림 전부 비우기. 지운 개수를 돌려준다 */
    suspend fun emptyDiscarded(): Int = db.pending().deleteDiscarded()

    // ---------- 내역 ----------

    suspend fun getItem(id: Long): LedgerItem? = db.ledger().get(id)

    /** 내역 넣기. months가 2 이상이면 할부로 매달 나눠 넣는다. 넣은 id들을 돌려준다 */
    suspend fun insertSplit(item: LedgerItem, months: Int = 1): List<Long> {
        val ids = Installments.split(item, months).map { db.ledger().insert(it) }
        requestBudgetCheck()
        return ids
    }

    suspend fun upsertItem(item: LedgerItem): Long {
        val id = if (item.id == 0L) db.ledger().insert(item) else { db.ledger().update(item); item.id }
        requestBudgetCheck()
        return id
    }

    /** 내역 지우기. 되돌리기 함수를 돌려준다. */
    suspend fun deleteItem(id: Long): Undo {
        val item = db.ledger().get(id)
        db.ledger().delete(id)
        requestBudgetCheck()
        return {
            if (item != null) db.ledger().insertAll(listOf(item))
            requestBudgetCheck()
        }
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

    /**
     * 기본 소분류 (12/17 추가: 미용·쇼핑·편의점·여행·교육 등).
     * 새로 깐 폰과 이미 쓰던 폰 모두 한 번만 넣는다. 같은 이름이 이미 있으면 건너뛰고,
     * 넣은 뒤 사용자가 지운 것은 다시 넣지 않는다 (한 번만 실행).
     */
    suspend fun ensureDefaultSubs() {
        if (prefs.subsV2Done) return
        val all = db.categories().all()
        for ((parentName, subs) in DEFAULT_SUBS) {
            val parent = all.firstOrNull { it.parentId == null && it.kind == Kind.EXPENSE && it.name == parentName && !it.archived } ?: continue
            for ((name, emoji) in subs) {
                if (all.any { it.parentId == parent.id && it.name == name }) continue
                addCategory(name, emoji, Kind.EXPENSE, parent.id)
            }
        }
        prefs.subsV2Done = true
    }

    companion object {
        val DEFAULT_SUBS = listOf(
            "생활" to listOf("생활용품" to "🧴", "쇼핑" to "🛍️", "미용" to "💇", "편의점" to "🏪", "반려동물" to "🐶"),
            "교통" to listOf("대중교통" to "🚇", "택시" to "🚕", "차량" to "🚗"),
            "취미" to listOf("문화" to "🎬", "여행" to "✈️", "운동" to "🏋️", "게임" to "🕹️"),
            "의료" to listOf("병원" to "🏥", "약국" to "💊"),
            "주거·통신" to listOf("통신" to "📱", "공과금" to "💡"),
            "기타" to listOf("교육" to "🎓", "경조사" to "💐"),
        )
    }
}

/** 버린 알림을 남겨 두는 날 수 */
const val DISCARD_KEEP_DAYS = 30L

/** 페이 뒤에 붙는 말 (카카오페이머니 → 카카오페이) */
private val PAY_SUFFIX = Regex("(페이)(머니|포인트|충전)$")
