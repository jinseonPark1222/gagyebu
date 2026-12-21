package com.gagyebu.app.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.core.BudgetMath
import com.gagyebu.app.core.Periods
import com.gagyebu.app.data.Category
import com.gagyebu.app.data.FixedItem
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.LedgerItem
import com.gagyebu.app.data.Time
import com.gagyebu.app.repo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class ItemRow(
    val id: Long,
    val emoji: String,
    val title: String,
    val subtitle: String,
    val amountText: String,
    val isIncome: Boolean,
    val date: LocalDate,
)

/** 홈 예산 카드의 카드별 한 줄: 예산이 있으면 예산 대비, 없으면 이번 달 지출 중 비중 */
data class HomeCardRow(val id: Long, val name: String, val spent: Long, val budget: Long, val share: Float)

/** 아직 대기함에 올라오지 않은 고정 항목 (달력에 '예정'으로 보임) */
data class PlannedFixed(val name: String, val amount: Long, val isIncome: Boolean, val emoji: String)

/** 달력 한 칸 */
data class DayCell(
    val date: LocalDate,
    val inPeriod: Boolean,
    /** 쓴 돈 (저축 빼고, 승인 취소는 빼서) */
    val spent: Long = 0,
    /** 들어온 돈 + 돌려받은 돈 */
    val back: Long = 0,
    /** 이날 나갈 고정 지출 합계 */
    val planned: Long = 0,
    val hasPlan: Boolean = false,
    /** 많이 쓴 날 색칠 단계: 0 없음, 1 하루 예산보다 많이, 2 두 배 넘게 */
    val tint: Int = 0,
)

data class HomeState(
    val period: YearMonth = YearMonth.now(),
    val startDay: Int = 1,
    val periodLabel: String = "",
    val isCurrent: Boolean = true,
    val daysLeft: Int = 1,
    val budget: Long = 0,
    val spent: Long = 0,
    val saved: Long = 0,
    val income: Long = 0,
    val pendingCount: Int = 0,
    val cells: List<DayCell> = emptyList(),
    val selected: LocalDate? = null,
    val dayRows: List<ItemRow> = emptyList(),
    val dayExpense: Long = 0,
    val dayIncome: Long = 0,
    val dayPlanned: List<PlannedFixed> = emptyList(),
    /** 많이 쓴 날 칠하기 기준(하루 예산). 0이면 칠하지 않는다 */
    val tintBase: Long = 0,
    val tintColor: String = "orange",
    /** 넓은 화면에서 달력·목록 자리 바꿈 */
    val swap: Boolean = false,
    /** 이번 기간 카드별 사용 (많이 쓴 순) */
    val cardRows: List<HomeCardRow> = emptyList(),
    /** 오늘선: 기간 중 오늘까지 지난 날짜 비율(%). 지난 달이면 100 */
    val todayPercent: Int = 100,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    private val period = MutableStateFlow(repo.currentPeriod())
    private val selected = MutableStateFlow<LocalDate?>(LocalDate.now())

    private data class Settings(
        val budget: Long,
        val fixed: List<FixedItem>,
        val tintOn: Boolean,
        val tintColor: String,
        val swap: Boolean,
    )

    private data class Data(
        val ym: YearMonth,
        val sd: Int,
        val items: List<LedgerItem>,
        val cats: List<Category>,
        val pending: Int,
        val cards: Map<Long, String>,
        val cardList: List<com.gagyebu.app.data.PayCard>,
    )

    private val settings = combine(
        repo.prefs.budget, repo.prefs.fixedItems, repo.prefs.dayTintOn, repo.prefs.dayTintColor, repo.prefs.homeSwap,
    ) { b, f, on, c, sw -> Settings(b, f, on, c, sw) }

    private val data = combine(period, repo.prefs.monthStartDay) { ym, sd -> ym to sd }.flatMapLatest { (ym, sd) ->
        combine(repo.monthItems(ym, sd), repo.categories, repo.pendingCount, repo.prefs.cards) { items, cats, pend, cards ->
            Data(ym, sd, items, cats, pend, cards.associate { it.id to it.name }, cards)
        }
    }

    val state: StateFlow<HomeState> = combine(data, settings, selected) { d, st, sel -> build(d, st, sel) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    private fun build(d: Data, st: Settings, sel: LocalDate?): HomeState {
        val today = LocalDate.now()
        val first = Periods.start(d.ym, d.sd)
        val last = Periods.lastDay(d.ym, d.sd)
        val lookup = CategoryLookup(d.cats)
        val saving = repo.savingIds(d.cats)
        fun spendOf(list: List<LedgerItem>) = list.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }.sumOf { it.amount }
        fun incomeOf(list: List<LedgerItem>) = list.filter { it.kind == Kind.INCOME }.sumOf { it.amount }

        val byDate = d.items.groupBy { Time.toLocal(it.occurredAt).toLocalDate() }
        val plans = upcomingFixed(st.fixed, first, last, today)
        val periodDays = ChronoUnit.DAYS.between(first, last) + 1
        val base = if (st.tintOn && st.budget > 0) st.budget / periodDays else 0L

        // 일요일부터 시작하는 주 단위로 칸을 만든다
        val gridStart = first.minusDays((first.dayOfWeek.value % 7).toLong())
        val gridEnd = last.plusDays((6 - last.dayOfWeek.value % 7).toLong())
        val cells = generateSequence(gridStart) { it.plusDays(1) }.takeWhile { !it.isAfter(gridEnd) }.map { date ->
            if (date.isBefore(first) || date.isAfter(last)) {
                DayCell(date, inPeriod = false)
            } else {
                val list = byDate[date].orEmpty()
                val spent = spendOf(list)
                val pl = plans[date].orEmpty()
                DayCell(
                    date = date,
                    inPeriod = true,
                    spent = spent,
                    back = incomeOf(list) + if (spent < 0) -spent else 0L,
                    planned = pl.filter { it.kind == Kind.EXPENSE }.sumOf { it.amount },
                    hasPlan = pl.isNotEmpty(),
                    tint = when {
                        base <= 0 || spent <= base -> 0
                        spent > base * 2 -> 2
                        else -> 1
                    },
                )
            }
        }.toList()

        // 카드별 사용: 이번 기간에 쓴 카드 + 예산을 정한 카드
        val spendItems = d.items.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }
        val totalSpend = spendItems.sumOf { it.amount }.coerceAtLeast(1L)
        val byCard = spendItems.filter { it.cardId != null }.groupBy { it.cardId!! }.mapValues { (_, v) -> v.sumOf { it.amount } }
        val cardRows = d.cardList
            .filter { !it.archived && ((byCard[it.id] ?: 0L) > 0 || it.budget > 0) }
            .map { c ->
                val sp = byCard[c.id] ?: 0L
                HomeCardRow(c.id, c.name, sp, c.budget, sp.toFloat() / totalSpend)
            }
            .sortedByDescending { it.spent }

        val day = sel?.takeIf { !it.isBefore(first) && !it.isAfter(last) }
        val dayItems = day?.let { byDate[it] }.orEmpty().sortedByDescending { it.occurredAt }
        val hhmm = DateTimeFormatter.ofPattern("HH:mm")
        return HomeState(
            period = d.ym,
            startDay = d.sd,
            periodLabel = Periods.label(d.ym, d.sd),
            isCurrent = d.ym >= repo.currentPeriod(),
            daysLeft = Periods.daysLeft(today, d.ym, d.sd),
            todayPercent = if (today.isBefore(first)) 0 else if (today.isAfter(last)) 100
                else ((ChronoUnit.DAYS.between(first, today) + 1) * 100 / periodDays).toInt(),
            budget = st.budget,
            spent = spendOf(d.items),
            saved = d.items.filter { it.kind == Kind.EXPENSE && it.categoryId in saving }.sumOf { it.amount },
            income = incomeOf(d.items),
            pendingCount = d.pending,
            cells = cells,
            selected = day,
            dayRows = dayItems.map { it.toRow(lookup, hhmm, d.cards) },
            dayExpense = spendOf(dayItems),
            dayIncome = incomeOf(dayItems),
            dayPlanned = day?.let { plans[it] }.orEmpty().map { f ->
                PlannedFixed(f.name, f.amount, f.kind == Kind.INCOME, f.categoryId?.let { lookup.emoji(it) } ?: "📌")
            },
            tintBase = base,
            tintColor = st.tintColor,
            swap = st.swap,
            cardRows = cardRows,
        )
    }

    /**
     * 이 기간 안에 아직 오지 않은 고정 항목의 날짜. 오늘 이전이거나 그 달에 이미 처리한 것은 뺀다.
     * (정한 날이 되면 대기함에 올라가고 '처리함'으로 바뀐다)
     */
    private fun upcomingFixed(fixed: List<FixedItem>, first: LocalDate, last: LocalDate, today: LocalDate): Map<LocalDate, List<FixedItem>> {
        val m = mutableMapOf<LocalDate, MutableList<FixedItem>>()
        val end = YearMonth.from(last)
        for (f in fixed) {
            if (!f.active) continue
            var ym = YearMonth.from(first)
            while (ym <= end) {
                val due = f.dueDate(ym)
                val inside = !due.isBefore(first) && !due.isAfter(last)
                if (inside && !due.isBefore(today) && f.lastMonth != ym.toString()) {
                    m.getOrPut(due) { mutableListOf() }.add(f)
                }
                ym = ym.plusMonths(1)
            }
        }
        return m
    }

    fun select(d: LocalDate) { selected.value = d }

    /** 기간 이동 (-1 이전, +1 다음). 이번 기간보다 뒤로는 가지 않는다 */
    fun shift(delta: Int) {
        val cur = repo.currentPeriod()
        val next = period.value.plusMonths(delta.toLong())
        if (next > cur) return
        period.value = next
        selected.value = if (next == cur) LocalDate.now() else null
    }

    fun toggleSwap() = repo.prefs.setHomeSwap(!repo.prefs.homeSwap.value)

    fun setBudget(value: Long) = repo.setBudget(value)

    /** 고정지출 날짜가 됐으면 대기함에 올린다 */
    fun runFixed() = viewModelScope.launch { runCatching { repo.runFixedItems() } }
}

@Composable
fun HomeScreen(
    onOpenInbox: () -> Unit,
    onOpenItem: (Long) -> Unit,
    onOpenHistory: () -> Unit,
    onAddOn: (LocalDate) -> Unit,
    vm: HomeViewModel = viewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    var showBudget by remember { mutableStateOf(false) }
    val askNotify = rememberNotificationPermissionRequest()
    val prefs = LocalContext.current.repo.prefs
    // 새 결제·예산 알림을 띄우려면 폰 알림 권한이 필요하다. 처음 한 번만 묻는다.
    LaunchedEffect(Unit) {
        if (!prefs.askedNotifyPermission) {
            prefs.askedNotifyPermission = true
            askNotify()
        }
    }
    LifecycleResumeEffect(Unit) {
        vm.runFixed()
        onPauseOrDispose { }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth < WIDE_MIN) {
            // 보통 폰: 달력 한 칸
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { HomeHeader(s, vm, wide = false, onOpenHistory = onOpenHistory) }
                item { ListenerPermissionCard() }
                item { BudgetStrip(s) { showBudget = true } }
                if (s.pendingCount > 0) item { InboxBanner(s.pendingCount, onOpenInbox) }
                item { CalendarCard(s, vm::select, vm::shift) }
                item { PeriodTotals(s) }
                item { SelectedDayCard(s, onOpenItem, onAddOn) }
            }
        } else {
            // 넓은 화면(폴드 펼침·태블릿): 왼쪽 달력, 오른쪽 목록·검색 (⇄로 자리 바꿈)
            val listVm: HistoryViewModel = viewModel(key = "home-list")
            val ls by listVm.state.collectAsStateWithLifecycle()
            val listState = rememberLazyListState()
            LaunchedEffect(s.period) { listVm.setPeriod(s.period) }
            // 달력에서 날짜를 누르면 오른쪽 목록을 그 날로 옮긴다
            LaunchedEffect(s.selected, ls.period, ls.allTime, ls.groups.size) {
                val d = s.selected ?: return@LaunchedEffect
                val i = ls.groups.indexOfFirst { it.date == d }
                if (i >= 0) listState.animateScrollToItem(HISTORY_HEADER_ITEMS + i)
            }
            Row(Modifier.fillMaxSize()) {
                if (s.swap) {
                    ListPane(ls, listVm, onOpenItem, listState, s.selected, Modifier.weight(1f))
                    CalendarPane(s, vm, onOpenInbox, onAddOn, { showBudget = true }, Modifier.weight(1f))
                } else {
                    CalendarPane(s, vm, onOpenInbox, onAddOn, { showBudget = true }, Modifier.weight(1f))
                    ListPane(ls, listVm, onOpenItem, listState, s.selected, Modifier.weight(1f))
                }
            }
        }
    }

    if (showBudget) {
        BudgetDialog(
            current = s.budget,
            onSave = { vm.setBudget(it); showBudget = false; askNotify() },
            onDismiss = { showBudget = false },
        )
    }
}

/** 이 폭(dp) 이상이면 두 칸으로 나눈다 (Z 폴드 펼친 화면 등) */
private val WIDE_MIN = 600.dp

@Composable
private fun CalendarPane(
    s: HomeState,
    vm: HomeViewModel,
    onOpenInbox: () -> Unit,
    onAddOn: (LocalDate) -> Unit,
    onSetBudget: () -> Unit,
    modifier: Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxHeight(),
        contentPadding = PaddingValues(start = 16.dp, end = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { HomeHeader(s, vm, wide = true, onOpenHistory = {}) }
        item { ListenerPermissionCard() }
        item { BudgetStrip(s, onSetBudget) }
        if (s.pendingCount > 0) item { InboxBanner(s.pendingCount, onOpenInbox) }
        item { CalendarCard(s, vm::select, vm::shift) }
        item { PeriodTotals(s) }
        s.selected?.let { day ->
            item {
                OutlinedButton(
                    onClick = { onAddOn(day) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(AppIcons.Plus, contentDescription = null, tint = Palette.Teal, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${day.monthValue}월 ${day.dayOfMonth}일 내역 입력", color = Palette.Ink, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ListPane(
    ls: HistoryState,
    listVm: HistoryViewModel,
    onOpenItem: (Long) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    highlight: LocalDate?,
    modifier: Modifier,
) {
    Column(modifier.fillMaxHeight()) {
        Text(
            "목록·검색",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 24.dp, top = 22.dp, bottom = 12.dp),
        )
        HistoryList(ls, listVm, onOpenItem, listState = listState, highlight = highlight)
    }
}

/** 위 줄: ‹ 기간 › + (폰) 목록·검색 / (넓은 화면) 자리 바꾸기 */
@Composable
private fun HomeHeader(s: HomeState, vm: HomeViewModel, wide: Boolean, onOpenHistory: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.shift(-1) }) { Icon(AppIcons.Left, contentDescription = "이전 달", tint = Palette.Sub) }
        Text(s.periodLabel, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        IconButton(onClick = { vm.shift(1) }, enabled = !s.isCurrent) {
            Icon(AppIcons.Right, contentDescription = "다음 달", tint = if (s.isCurrent) Palette.Line else Palette.Sub)
        }
        Spacer(Modifier.weight(1f))
        if (wide) {
            IconButton(onClick = vm::toggleSwap) {
                Icon(AppIcons.Swap, contentDescription = "달력과 목록 자리 바꾸기", tint = Palette.Sub)
            }
        } else {
            Row(
                Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Palette.Card)
                    .border(1.dp, Palette.Border, RoundedCornerShape(50))
                    .clickable(onClick = onOpenHistory)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Search, contentDescription = null, tint = Palette.Teal, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("목록·검색", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            }
        }
    }
}

/**
 * 예산 카드 (0.6.1, 시안 E): 남은 생활비 + 하루 권장, 큰 바 안에 'N% 사용'·'예산',
 * 바 위 세로선 = 오늘선(기간 중 오늘까지 지난 날짜 비율). 아래 한 줄로 오늘선과 비교.
 * 오른쪽 위 '카드별' 버튼으로 카드별 사용률 보기와 바꾼다 (고른 보기는 기억).
 */
@Composable
private fun BudgetStrip(s: HomeState, onSetBudget: () -> Unit) {
    val prefs = LocalContext.current.repo.prefs
    val view by prefs.homeBudgetView.collectAsStateWithLifecycle()
    val cardMode = view == "card"
    val left = s.budget - s.spent
    val percent = if (s.budget > 0) BudgetMath.usedPercent(s.spent, s.budget) else 0
    val over = s.budget > 0 && left < 0

    WhiteCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    cardMode -> "${monthName(s.period, s.isCurrent)} 카드별 사용"
                    s.budget <= 0 || !s.isCurrent -> "${monthName(s.period, s.isCurrent)} 쓴 돈"
                    over -> "예산을 넘었어요"
                    else -> "남은 생활비"
                },
                fontSize = 12.sp,
                color = if (!cardMode && over && s.isCurrent) Palette.Orange else Palette.Muted,
                modifier = Modifier.weight(1f),
            )
            ViewToggle(cardMode) { prefs.setHomeBudgetView(if (it) "card" else "total") }
        }
        Spacer(Modifier.height(4.dp))

        if (cardMode) {
            CardUsageRows(s.cardRows)
            val limited = s.cardRows.filter { it.budget > 0 }
            if (limited.isNotEmpty()) {
                val lim = limited.sumOf { it.budget }
                val used = limited.sumOf { it.spent }
                Spacer(Modifier.height(6.dp))
                Text(
                    "카드 한도 합계 ${won(lim)} 중 ${BudgetMath.usedPercent(used, lim)}%",
                    fontSize = 12.sp,
                    color = if (used > lim) Palette.Orange else Palette.Muted,
                )
            }
            return@WhiteCard
        }

        if (s.budget <= 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(won(s.spent), fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Button(
                    onClick = onSetBudget,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
                ) { Text("예산 정하기") }
            }
            return@WhiteCard
        }

        val accent = if (over) Palette.Orange else Palette.Teal
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                when {
                    !s.isCurrent -> won(s.spent)
                    over -> "−" + won(-left)
                    else -> won(left)
                },
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = if (over && s.isCurrent) Palette.Orange else Palette.Ink,
                modifier = Modifier.weight(1f),
            )
            if (s.isCurrent) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("하루 권장 · ${s.daysLeft}일 남음", fontSize = 12.sp, color = Palette.Muted)
                    Text(won(BudgetMath.dailyAllowance(left, s.daysLeft)), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // 큰 바: 채운 부분 + 오늘선 + 안쪽 글씨. 누르면 예산 바꾸기
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Palette.Track)
                .clickable(onClick = onSetBudget),
        ) {
            val w = maxWidth
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(w * (percent.coerceIn(0, 100) / 100f))
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
            )
            if (s.isCurrent) {
                Box(
                    Modifier
                        .padding(start = (w * (s.todayPercent.coerceIn(0, 100) / 100f) - 1.dp).coerceAtLeast(0.dp), top = 3.dp, bottom = 3.dp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(Palette.Ink.copy(alpha = 0.55f))
                )
            }
            Text(
                "$percent% 사용",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (percent >= 22) Color.White else Palette.Ink,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp),
            )
            Text(
                "예산 ${shortWon(s.budget)}",
                fontSize = 12.sp,
                color = Palette.Sub,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
            )
        }

        // 아래 한 줄: 오늘선과 비교 + (저축한 달만) 저축
        val diff = percent - s.todayPercent
        if (s.isCurrent || s.saved > 0) {
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        !s.isCurrent -> ""
                        diff > 0 -> "오늘선보다 빨리 쓰는 중 (+$diff%)"
                        diff < 0 -> "오늘선보다 ${-diff}% 덜 썼어요 👍"
                        else -> "오늘선과 딱 맞게 쓰고 있어요"
                    },
                    fontSize = 12.sp,
                    color = if (diff > 0) Palette.Orange else Palette.TealDark,
                    modifier = Modifier.weight(1f),
                )
                if (s.saved > 0) Text("저축 ${shortWon(s.saved)}", fontSize = 12.sp, color = Palette.TealDark, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** 한 번 누를 때마다 전체 ↔ 카드로 바뀌는 작은 글씨 버튼. 글자는 '누르면 볼 화면' */
@Composable
private fun ViewToggle(cardMode: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onChange(!cardMode) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Swap, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(3.dp))
        Text(if (cardMode) "전체" else "카드별", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Palette.Muted)
    }
}

@Composable
private fun UsageBar(percent: Int, color: Color, height: androidx.compose.ui.unit.Dp) {
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(Palette.Track)) {
        Box(
            Modifier
                .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(color)
        )
    }
}

/**
 * 카드별 사용률: 카드 이름 · 막대 · %.
 * 사용한도(카드 화면에서 정한 한 달 한도)가 있으면 한도 대비, 없으면 이번 달 지출 중 비중.
 * 줄을 누르면 그 자리에서 한도를 정하거나 고칠 수 있다 (카드 화면과 같은 값).
 */
@Composable
private fun CardUsageRows(rows: List<HomeCardRow>) {
    val repo = LocalContext.current.repo
    var editing by remember { mutableStateOf<HomeCardRow?>(null) }
    if (rows.isEmpty()) {
        Text(
            "카드로 저장한 지출이 아직 없어요. 입력할 때 카드를 고르거나, 결제 알림으로 저장하면 여기에 보여요.",
            fontSize = 13.sp,
            color = Palette.Muted,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        return
    }
    val shown = rows.take(4)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        shown.forEach { r ->
            val hasBudget = r.budget > 0
            val pct = if (hasBudget) BudgetMath.usedPercent(r.spent, r.budget) else (r.share * 100).toInt()
            val over = hasBudget && r.spent > r.budget
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { editing = r }
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(100.dp)) {
                    Text(r.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (hasBudget) "${shortWon(r.spent)} / ${shortWon(r.budget)}" else "한도 정하기 ›",
                        fontSize = 11.sp,
                        color = if (over) Palette.Orange else if (hasBudget) Palette.Muted else Palette.TealDark,
                        maxLines = 1,
                    )
                }
                Box(Modifier.weight(1f)) {
                    UsageBar(pct, if (over) Palette.Orange else if (hasBudget) Palette.Teal else Palette.Blue, 8.dp)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(60.dp)) {
                    Text("$pct%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (over) Palette.Orange else Palette.Ink)
                    Text(if (over) "한도 넘음" else if (hasBudget) "한도 대비" else "지출 비중", fontSize = 10.sp, color = if (over) Palette.Orange else Palette.Muted)
                }
            }
        }
        if (rows.size > shown.size) {
            Text("외 ${rows.size - shown.size}장 · 더보기 → 카드에서 전부 볼 수 있어요", fontSize = 11.sp, color = Palette.Muted)
        }
    }
    editing?.let { r ->
        BudgetDialog(
            current = r.budget,
            title = "${r.name} 한 달 사용한도",
            note = "0이나 빈칸으로 저장하면 한도를 없애요. 더보기 → 카드에서도 같은 값을 고칠 수 있어요.",
            onSave = { v ->
                repo.prefs.cards.value.firstOrNull { it.id == r.id }?.let { repo.saveCard(it.copy(budget = v)) }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

/** 한 달 달력: 날짜마다 쓴 돈·들어온 돈·예정 고정 지출. 좌우로 밀면 기간 이동 */
@Composable
private fun CalendarCard(s: HomeState, onSelect: (LocalDate) -> Unit, onSwipe: (Int) -> Unit) {
    val today = LocalDate.now()
    val swipe by rememberUpdatedState(onSwipe)
    val tint = Palette.tint(s.tintColor)
    WhiteCard(
        Modifier.pointerInput(Unit) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = {
                    val limit = 72.dp.toPx()
                    if (total > limit) swipe(-1) else if (total < -limit) swipe(1)
                },
            ) { change, dx ->
                total += dx
                change.consume()
            }
        },
        padding = 10.dp,
    ) {
        Row(Modifier.fillMaxWidth()) {
            listOf("일", "월", "화", "수", "목", "금", "토").forEachIndexed { i, w ->
                Text(
                    w,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    color = when (i) { 0 -> Palette.Orange; 6 -> Palette.Blue; else -> Palette.Muted },
                    modifier = Modifier.weight(1f).padding(bottom = 6.dp),
                )
            }
        }
        s.cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { c -> DayCellView(c, c.date == s.selected, c.date == today, s, tint, onSelect, Modifier.weight(1f)) }
            }
        }
        if (s.tintBase > 0) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(tint.copy(alpha = 0.30f)))
                Spacer(Modifier.width(4.dp))
                Text("하루 예산 ${won(s.tintBase / 100 * 100)}보다 많이", fontSize = 11.sp, color = Palette.Muted)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(tint.copy(alpha = 0.58f)))
                Spacer(Modifier.width(4.dp))
                Text("2배 넘게", fontSize = 11.sp, color = Palette.Muted)
            }
        }
    }
}

@Composable
private fun DayCellView(
    c: DayCell,
    selected: Boolean,
    isToday: Boolean,
    s: HomeState,
    tint: Color,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = when {
        c.tint == 2 -> tint.copy(alpha = 0.58f)
        c.tint == 1 -> tint.copy(alpha = 0.30f)
        selected -> Palette.TealSoft
        else -> Color.Transparent
    }
    Column(
        modifier
            .height(68.dp)
            .clip(shape)
            .background(bg)
            .then(if (selected) Modifier.border(1.5.dp, Palette.Teal, shape) else Modifier)
            .clickable(enabled = c.inPeriod) { onSelect(c.date) }
            .padding(top = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val d = c.date
        // 시작일이 1일이 아니면 달이 바뀌는 날에 '1/1'처럼 달을 붙인다
        val first = Periods.start(s.period, s.startDay)
        val showMonth = s.startDay != 1 && c.inPeriod && (d == first || d.dayOfMonth == 1)
        Text(
            if (showMonth) "${d.monthValue}/${d.dayOfMonth}" else "${d.dayOfMonth}",
            fontSize = 15.sp,
            lineHeight = 18.sp,
            fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
            color = when {
                !c.inPeriod -> Palette.Line
                isToday -> Palette.Teal
                d.dayOfWeek == DayOfWeek.SUNDAY -> Palette.Orange
                d.dayOfWeek == DayOfWeek.SATURDAY -> Palette.Blue
                else -> Palette.Ink
            },
        )
        if (c.inPeriod) {
            if (c.spent > 0) AmountLine("−${shortWon(c.spent)}", Palette.Sub, 12)
            if (c.back > 0) AmountLine("+${shortWon(c.back)}", Palette.Blue, 12)
            if (c.hasPlan) AmountLine(if (c.planned > 0) "예정 ${shortWon(c.planned)}" else "예정", Palette.Muted, 10)
        }
    }
}

@Composable
private fun AmountLine(text: String, color: Color, size: Int) {
    Text(
        text,
        fontSize = size.sp,
        lineHeight = (size + 2).sp,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
    )
}

@Composable
private fun PeriodTotals(s: HomeState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text(monthName(s.period, s.isCurrent), fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
        Text("지출 ${won(s.spent)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (s.income > 0) {
            Text("  ·  수입 +${won(s.income)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Blue)
        }
    }
}

/** 달력에서 고른 날의 내역 + 그날 올라올 고정 항목 */
@Composable
private fun SelectedDayCard(s: HomeState, onOpenItem: (Long) -> Unit, onAddOn: (LocalDate) -> Unit) {
    val day = s.selected
    if (day == null) {
        Text(
            "날짜를 누르면 그날 내역이 보여요",
            fontSize = 13.sp,
            color = Palette.Muted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        return
    }
    WhiteCard(padding = 16.dp) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(dayLabel(day), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Sub, modifier = Modifier.weight(1f))
            if (s.dayIncome > 0) Text("+${num(s.dayIncome)}  ", fontSize = 12.sp, color = Palette.Blue)
            if (s.dayExpense > 0) Text("−${num(s.dayExpense)}", fontSize = 12.sp, color = Palette.Muted)
            if (s.dayExpense < 0) Text("+${num(-s.dayExpense)}", fontSize = 12.sp, color = Palette.Blue)
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Palette.TealSoft)
                    .clickable { onAddOn(day) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Plus, contentDescription = null, tint = Palette.Teal, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("입력", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.TealDark)
            }
        }
        s.dayRows.forEach { row -> ItemRowView(row) { onOpenItem(row.id) } }
        s.dayPlanned.forEach { f -> PlannedRow(f) }
        if (s.dayRows.isEmpty() && s.dayPlanned.isEmpty()) {
            Text("이날은 내역이 없어요", fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun PlannedRow(f: PlannedFixed) {
    Row(Modifier.fillMaxWidth().alpha(0.75f).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CategoryIcon(f.emoji, size = 38.dp, background = if (f.isIncome) Palette.BlueSoft else Palette.Chip)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("고정 항목 · 이날 대기함에 올라와요", fontSize = 12.sp, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text("예정 ${if (f.isIncome) "+" else "−"}${won(f.amount)}", fontSize = 14.sp, color = Palette.Muted)
    }
}

@Composable
private fun InboxBanner(count: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.TealSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Teal),
            contentAlignment = Alignment.Center,
        ) { Icon(AppIcons.Inbox, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(
            "대기함에 결제 ${count}건",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text("정리하기", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Teal)
        Icon(AppIcons.Right, contentDescription = null, tint = Palette.Teal, modifier = Modifier.size(16.dp))
    }
}

@Composable
fun ItemRowView(row: ItemRow, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryIcon(row.emoji, size = 38.dp, background = if (row.isIncome) Palette.BlueSoft else Palette.Chip)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(row.subtitle, fontSize = 12.sp, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            row.amountText,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (row.isIncome) Palette.Blue else Palette.Ink,
        )
    }
}

/** 구역 제목 + 오른쪽 작은 링크 */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) {
            Row(Modifier.clickable(onClick = onAction).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(action, fontSize = 13.sp, color = Palette.Sub)
                Icon(AppIcons.Right, contentDescription = null, tint = Palette.Sub, modifier = Modifier.size(14.dp))
            }
        }
    }
}
