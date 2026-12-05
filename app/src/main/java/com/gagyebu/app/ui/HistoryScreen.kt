package com.gagyebu.app.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.core.Periods
import com.gagyebu.app.data.Category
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
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** 미분류만 보기 */
const val FILTER_UNCATEGORIZED = -2L

data class DayGroup(val date: LocalDate, val rows: List<ItemRow>, val expense: Long, val income: Long)

data class HistoryState(
    val period: YearMonth = YearMonth.now(),
    val startDay: Int = 1,
    val isCurrent: Boolean = true,
    val query: String = "",
    val catFilter: Long? = null,
    val calendar: Boolean = false,
    val selectedDay: LocalDate? = null,
    val groups: List<DayGroup> = emptyList(),
    val totalExpense: Long = 0,
    val totalIncome: Long = 0,
    val count: Int = 0,
    /** 달력용: 날짜 -> (쓴 돈, 들어온 돈) */
    val daySums: Map<LocalDate, Pair<Long, Long>> = emptyMap(),
    val filterCats: List<Category> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = app.repo

    private val period = MutableStateFlow(
        (handle.get<String>("ym")?.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() })
            ?: repo.currentPeriod()
    )
    private val query = MutableStateFlow("")
    private val catFilter = MutableStateFlow(handle.get<Long>("cat")?.takeIf { it != -1L })
    private val calendar = MutableStateFlow(handle.get<Boolean>("cal") ?: false)
    private val selectedDay = MutableStateFlow<LocalDate?>(LocalDate.now())

    private data class Base(val ym: YearMonth, val sd: Int, val items: List<LedgerItem>, val cats: List<Category>)

    private val base = combine(period, repo.prefs.monthStartDay) { ym, sd -> ym to sd }
        .flatMapLatest { (ym, sd) ->
            combine(repo.monthItems(ym, sd), repo.categories) { items, cats -> Base(ym, sd, items, cats) }
        }

    val state: StateFlow<HistoryState> =
        combine(base, query, catFilter, calendar, selectedDay) { b, q, cf, cal, day ->
            val lookup = CategoryLookup(b.cats)
            val saving = repo.savingIds(b.cats)
            val hhmm = DateTimeFormatter.ofPattern("HH:mm")
            val filtered = b.items.filter { item ->
                val catOk = when (cf) {
                    null -> true
                    FILTER_UNCATEGORIZED -> item.categoryId == null
                    else -> item.categoryId == cf || lookup.top(item.categoryId)?.id == cf
                }
                val qOk = q.isBlank() || item.merchant.contains(q, ignoreCase = true) || item.memo.contains(q, ignoreCase = true)
                catOk && qOk
            }
            fun spendOf(list: List<LedgerItem>) =
                list.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }.sumOf { it.amount }
            fun incomeOf(list: List<LedgerItem>) = list.filter { it.kind == Kind.INCOME }.sumOf { it.amount }

            val byDate = filtered.groupBy { Time.toLocal(it.occurredAt).toLocalDate() }
            val groups = byDate.toSortedMap(reverseOrder()).map { (date, list) ->
                DayGroup(
                    date = date,
                    rows = list.sortedByDescending { it.occurredAt }.map { item ->
                        val at = Time.toLocal(item.occurredAt)
                        val isIncome = item.kind == Kind.INCOME
                        ItemRow(
                            id = item.id,
                            emoji = lookup.emoji(item.categoryId),
                            title = item.merchant.ifBlank { lookup.label(item.categoryId) },
                            subtitle = lookup.label(item.categoryId) + " · " + at.format(hhmm) +
                                if (item.memo.isNotBlank()) " · ${item.memo}" else "",
                            amountText = (if (isIncome || item.amount < 0) "+" else "−") + won(kotlin.math.abs(item.amount)),
                            isIncome = isIncome || item.amount < 0,
                            date = date,
                        )
                    },
                    expense = spendOf(list),
                    income = incomeOf(list),
                )
            }
            val used = b.items.mapNotNull { lookup.top(it.categoryId)?.id }.toSet()
            HistoryState(
                period = b.ym,
                startDay = b.sd,
                isCurrent = b.ym >= repo.currentPeriod(),
                query = q,
                catFilter = cf,
                calendar = cal,
                selectedDay = day,
                groups = groups,
                totalExpense = spendOf(filtered),
                totalIncome = incomeOf(filtered),
                count = filtered.size,
                daySums = byDate.mapValues { (_, list) -> spendOf(list) to incomeOf(list) },
                // 이 기간에 쓴 카테고리만 거르기 칩으로 보여준다 (고른 카테고리는 항상)
                filterCats = b.cats.filter { it.parentId == null && (it.id in used || it.id == cf) },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState())

    fun setQuery(q: String) { query.value = q }
    fun setCat(id: Long?) { catFilter.value = id }
    fun setCalendar(on: Boolean) { calendar.value = on }
    fun selectDay(d: LocalDate) { selectedDay.value = if (selectedDay.value == d) null else d }
    fun prev() = period.update { it.minusMonths(1) }
    fun next() = period.update { if (it < repo.currentPeriod()) it.plusMonths(1) else it }
}

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpenItem: (Long) -> Unit, vm: HistoryViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        // 상단: 뒤로 · 제목 · 목록/달력
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(AppIcons.Left, contentDescription = "뒤로", tint = Palette.Sub) }
            Text("내역", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            SmallSegment(
                options = listOf("목록", "달력"),
                selected = if (s.calendar) 1 else 0,
                onSelect = { vm.setCalendar(it == 1) },
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        // 기간 이동
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::prev) { Icon(AppIcons.Left, contentDescription = "이전 달", tint = Palette.Muted) }
            Text(
                Periods.label(s.period, s.startDay),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = vm::next, enabled = !s.isCurrent) {
                Icon(AppIcons.Right, contentDescription = "다음 달", tint = if (s.isCurrent) Palette.Line else Palette.Muted)
            }
        }

        if (s.calendar) {
            CalendarView(s, vm::selectDay, onOpenItem, onClearFilter = { vm.setCat(null); vm.setQuery("") })
        } else {
            ListView(s, vm, onOpenItem)
        }
    }
}

@Composable
private fun ListView(s: HistoryState, vm: HistoryViewModel, onOpenItem: (Long) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = s.query,
                onValueChange = vm::setQuery,
                placeholder = { Text("가게 이름이나 메모로 찾기", color = Palette.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChipSmall("전체", s.catFilter == null) { vm.setCat(null) } }
                items(s.filterCats, key = { it.id }) { c ->
                    FilterChipSmall("${c.emoji} ${c.name}", s.catFilter == c.id) { vm.setCat(c.id) }
                }
                item { FilterChipSmall("미분류", s.catFilter == FILTER_UNCATEGORIZED) { vm.setCat(FILTER_UNCATEGORIZED) } }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                Text("${s.count}건", fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                Text("지출 ${won(s.totalExpense)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (s.totalIncome > 0) {
                    Text("  ·  수입 +${won(s.totalIncome)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Blue)
                }
            }
        }
        if (s.groups.isEmpty()) {
            item {
                WhiteCard {
                    Text(
                        if (s.query.isNotBlank() || s.catFilter != null) "조건에 맞는 내역이 없어요" else "이 기간에 저장한 내역이 없어요",
                        color = Palette.Muted,
                        fontSize = 14.sp,
                    )
                }
            }
        }
        s.groups.forEach { g ->
            item(key = "g${g.date}") { DayCard(g, onOpenItem) }
        }
    }
}

@Composable
private fun DayCard(g: DayGroup, onOpenItem: (Long) -> Unit) {
    WhiteCard(padding = 16.dp) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(dayLabel(g.date), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Sub, modifier = Modifier.weight(1f))
            if (g.income > 0) Text("+${num(g.income)}  ", fontSize = 12.sp, color = Palette.Blue)
            if (g.expense > 0) Text("−${num(g.expense)}", fontSize = 12.sp, color = Palette.Muted)
            // 승인 취소만 있는 날은 돌려받은 돈으로 보여준다
            if (g.expense < 0) Text("+${num(-g.expense)}", fontSize = 12.sp, color = Palette.Blue)
        }
        g.rows.forEach { row -> ItemRowView(row) { onOpenItem(row.id) } }
    }
}

// ---------------- 달력 ----------------

/** 달력 칸에 들어갈 짧은 금액: 8,500 / 1.2만 / 120만 */
private fun shortWon(n: Long): String = when {
    n < 10_000 -> num(n)
    n < 1_000_000 -> {
        val v = n / 1_000L / 10.0
        if (v == Math.floor(v)) "${v.toLong()}만" else "${"%.1f".format(v)}만"
    }
    else -> "${n / 10_000}만"
}

@Composable
private fun CalendarView(
    s: HistoryState,
    onSelect: (LocalDate) -> Unit,
    onOpenItem: (Long) -> Unit,
    onClearFilter: () -> Unit,
) {
    val first = Periods.start(s.period, s.startDay)
    val last = Periods.lastDay(s.period, s.startDay)
    // 일요일부터 시작하는 주 단위로 칸을 만든다
    val gridStart = first.minusDays((first.dayOfWeek.value % 7).toLong())
    val gridEnd = last.plusDays((6 - last.dayOfWeek.value % 7).toLong())
    val days = generateSequence(gridStart) { it.plusDays(1) }.takeWhile { !it.isAfter(gridEnd) }.toList()
    val today = LocalDate.now()
    val selectedGroup = s.selectedDay?.let { d -> s.groups.firstOrNull { it.date == d } }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (s.catFilter != null || s.query.isNotBlank()) {
            item {
                val catName = when (s.catFilter) {
                    null -> null
                    FILTER_UNCATEGORIZED -> "미분류"
                    else -> s.filterCats.firstOrNull { it.id == s.catFilter }?.let { "${it.emoji} ${it.name}" }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.TealSoft).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        listOfNotNull(catName, s.query.takeIf { it.isNotBlank() }?.let { "'$it' 검색" }).joinToString(" · ") + "만 보는 중",
                        fontSize = 13.sp,
                        color = Palette.TealDark,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    androidx.compose.material3.TextButton(onClick = onClearFilter) {
                        Text("전체 보기", fontSize = 13.sp, color = Palette.Teal, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item {
            WhiteCard(padding = 12.dp) {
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
                days.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { d ->
                            val inPeriod = !d.isBefore(first) && !d.isAfter(last)
                            val sums = s.daySums[d]
                            val selected = d == s.selectedDay
                            Column(
                                Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) Palette.TealSoft else Color.Transparent)
                                    .clickable(enabled = inPeriod) { onSelect(d) }
                                    .padding(top = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                // 시작일이 1일이 아니면 달이 바뀌는 날에 '1/1'처럼 달을 붙인다
                                val showMonth = s.startDay != 1 && inPeriod && (d == first || d.dayOfMonth == 1)
                                Text(
                                    if (showMonth) "${d.monthValue}/${d.dayOfMonth}" else "${d.dayOfMonth}",
                                    fontSize = 13.sp,
                                    fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        !inPeriod -> Palette.Line
                                        d == today -> Palette.Teal
                                        d.dayOfWeek == DayOfWeek.SUNDAY -> Palette.Orange
                                        else -> Palette.Ink
                                    },
                                )
                                if (inPeriod && sums != null) {
                                    if (sums.first > 0) Text("−${shortWon(sums.first)}", fontSize = 10.sp, color = Palette.Sub, maxLines = 1)
                                    val back = sums.second + if (sums.first < 0) -sums.first else 0L
                                    if (back > 0) Text("+${shortWon(back)}", fontSize = 10.sp, color = Palette.Blue, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Text("이 기간", fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                Text("지출 ${won(s.totalExpense)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (s.totalIncome > 0) {
                    Text("  ·  수입 +${won(s.totalIncome)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Blue)
                }
            }
        }
        item {
            when {
                s.selectedDay == null -> Text(
                    "날짜를 누르면 그날 내역이 보여요",
                    fontSize = 13.sp,
                    color = Palette.Muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                selectedGroup == null -> WhiteCard(padding = 16.dp) {
                    Text(dayLabel(s.selectedDay ?: today), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Sub)
                    Spacer(Modifier.height(6.dp))
                    Text("이날은 내역이 없어요", fontSize = 14.sp, color = Palette.Muted)
                }
                else -> DayCard(selectedGroup, onOpenItem)
            }
        }
    }
}

// ---------------- 작은 부품 ----------------

/** 둘~셋 중 하나 고르는 작은 전환 버튼 (목록/달력 등) */
@Composable
fun SmallSegment(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(Palette.Track).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = if (on) Palette.Ink else Palette.Sub,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) Color.White else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** 거르기용 작은 칩 */
@Composable
fun FilterChipSmall(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Palette.Ink else Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else Palette.Sub,
            maxLines = 1,
        )
    }
}
