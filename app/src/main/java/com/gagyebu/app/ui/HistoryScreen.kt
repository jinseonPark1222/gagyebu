package com.gagyebu.app.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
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
    /** 기간 상관없이 모든 내역에서 찾기 */
    val allTime: Boolean = false,
    val query: String = "",
    val catFilter: Long? = null,
    /** 카드로 거르는 중이면 그 카드 이름 (통계 '카드별 지출'에서 들어옴) */
    val cardFilterName: String? = null,
    val groups: List<DayGroup> = emptyList(),
    val totalExpense: Long = 0,
    val totalIncome: Long = 0,
    val count: Int = 0,
    val filterCats: List<Category> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = app.repo

    private val period = MutableStateFlow(
        (handle.get<String>("ym")?.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() })
            ?: repo.currentPeriod()
    )
    private val allTime = MutableStateFlow(false)
    private val query = MutableStateFlow("")
    private val catFilter = MutableStateFlow(handle.get<Long>("cat")?.takeIf { it != -1L })
    private val cardFilter = MutableStateFlow(handle.get<Long>("card")?.takeIf { it > 0L })

    private data class Base(
        val ym: YearMonth,
        val sd: Int,
        val all: Boolean,
        val items: List<LedgerItem>,
        val cats: List<Category>,
        val cards: Map<Long, String>,
    )

    private val base = combine(period, repo.prefs.monthStartDay, allTime) { ym, sd, all -> Triple(ym, sd, all) }
        .flatMapLatest { (ym, sd, all) ->
            val items = if (all) repo.allItems() else repo.monthItems(ym, sd)
            combine(items, repo.categories, repo.prefs.cards) { list, cats, cards ->
                Base(ym, sd, all, list, cats, cards.associate { it.id to it.name })
            }
        }

    val state: StateFlow<HistoryState> =
        combine(base, query, catFilter, cardFilter) { b, q, cf, card ->
            val lookup = CategoryLookup(b.cats)
            val saving = repo.savingIds(b.cats)
            val hhmm = DateTimeFormatter.ofPattern("HH:mm")
            val qq = q.trim()
            val filtered = b.items.filter { item ->
                val catOk = when (cf) {
                    null -> true
                    FILTER_UNCATEGORIZED -> item.categoryId == null
                    else -> item.categoryId == cf || lookup.top(item.categoryId)?.id == cf
                }
                val qOk = qq.isBlank() || item.merchant.contains(qq, ignoreCase = true) || item.memo.contains(qq, ignoreCase = true)
                val cardOk = card == null || item.cardId == card
                catOk && qOk && cardOk
            }
            fun spendOf(list: List<LedgerItem>) =
                list.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }.sumOf { it.amount }
            fun incomeOf(list: List<LedgerItem>) = list.filter { it.kind == Kind.INCOME }.sumOf { it.amount }

            val byDate = filtered.groupBy { Time.toLocal(it.occurredAt).toLocalDate() }
            val groups = byDate.toSortedMap(reverseOrder()).map { (date, list) ->
                DayGroup(
                    date = date,
                    rows = list.sortedByDescending { it.occurredAt }.map { item -> item.toRow(lookup, hhmm, b.cards) },
                    expense = spendOf(list),
                    income = incomeOf(list),
                )
            }
            val used = b.items.mapNotNull { lookup.top(it.categoryId)?.id }.toSet()
            HistoryState(
                period = b.ym,
                startDay = b.sd,
                isCurrent = b.ym >= repo.currentPeriod(),
                allTime = b.all,
                query = q,
                catFilter = cf,
                cardFilterName = card?.let { b.cards[it] ?: "카드" },
                groups = groups,
                totalExpense = spendOf(filtered),
                totalIncome = incomeOf(filtered),
                count = filtered.size,
                // 이 기간에 쓴 카테고리만 거르기 칩으로 보여준다 (고른 카테고리는 항상)
                filterCats = b.cats.filter { it.parentId == null && (it.id in used || it.id == cf) },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState())

    fun setQuery(q: String) { query.value = q }
    fun setCat(id: Long?) { catFilter.value = id }
    fun clearCard() { cardFilter.value = null }
    fun setAllTime(on: Boolean) { allTime.value = on }
    fun setPeriod(ym: YearMonth) { period.value = ym }
    fun prev() = period.update { it.minusMonths(1) }
    fun next() = period.update { if (it < repo.currentPeriod()) it.plusMonths(1) else it }
}

/** 내역 한 건을 목록 한 줄로 */
fun LedgerItem.toRow(
    lookup: CategoryLookup,
    hhmm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm"),
    cards: Map<Long, String> = emptyMap(),
): ItemRow {
    val at = Time.toLocal(occurredAt)
    val isIncome = kind == Kind.INCOME
    return ItemRow(
        id = id,
        emoji = lookup.emoji(categoryId),
        title = merchant.ifBlank { lookup.label(categoryId) },
        subtitle = listOfNotNull(
            lookup.label(categoryId),
            at.format(hhmm),
            cardId?.let { cards[it] },
            memo.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        amountText = (if (isIncome || amount < 0) "+" else "−") + won(kotlin.math.abs(amount)),
        isIncome = isIncome || amount < 0,
        date = at.toLocalDate(),
    )
}

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpenItem: (Long) -> Unit, vm: HistoryViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(AppIcons.Left, contentDescription = "뒤로", tint = Palette.Sub) }
            Text("목록·검색", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        }
        // 기간 이동 ('전체 기간'이면 숨김)
        if (s.allTime) {
            Text(
                "전체 기간",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        } else {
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
        }
        HistoryList(s, vm, onOpenItem)
    }
}

/** 목록 위쪽 고정 줄 수 (검색칸·기간 전환·카테고리 칩·합계). 날짜로 스크롤할 때 쓴다. */
const val HISTORY_HEADER_ITEMS = 4

/**
 * 검색칸 + 이 기간/전체 기간 + 카테고리 거르기 + 날짜별 내역.
 * 목록·검색 화면과, 넓은 화면(폴드 펼침) 홈의 오른쪽 칸에서 같이 쓴다.
 * highlight: 홈 달력에서 고른 날 (테두리로 표시)
 */
@Composable
fun HistoryList(
    s: HistoryState,
    vm: HistoryViewModel,
    onOpenItem: (Long) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    highlight: LocalDate? = null,
) {
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "search") {
            OutlinedTextField(
                value = s.query,
                onValueChange = vm::setQuery,
                placeholder = { Text("가게 이름이나 메모로 찾기", color = Palette.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "scope") {
            SmallSegment(
                options = listOf(monthName(s.period, s.isCurrent), "전체 기간"),
                selected = if (s.allTime) 1 else 0,
                onSelect = { vm.setAllTime(it == 1) },
            )
        }
        item(key = "chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChipSmall("전체", s.catFilter == null) { vm.setCat(null) } }
                items(s.filterCats, key = { it.id }) { c ->
                    FilterChipSmall("${c.emoji} ${c.name}", s.catFilter == c.id) { vm.setCat(c.id) }
                }
                item { FilterChipSmall("미분류", s.catFilter == FILTER_UNCATEGORIZED) { vm.setCat(FILTER_UNCATEGORIZED) } }
            }
        }
        item(key = "sum") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                s.cardFilterName?.let { name ->
                    Text(
                        "💳 $name ✕",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.TealDark,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Palette.TealSoft)
                            .clickable { vm.clearCard() }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("${s.count}건", fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                Text("지출 ${won(s.totalExpense)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (s.totalIncome > 0) {
                    Text("  ·  수입 +${won(s.totalIncome)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Blue)
                }
            }
        }
        if (s.groups.isEmpty()) {
            item(key = "empty") {
                WhiteCard {
                    Text(
                        if (s.query.isNotBlank() || s.catFilter != null) "조건에 맞는 내역이 없어요" else "${monthName(s.period, s.isCurrent)}에 저장한 내역이 없어요",
                        color = Palette.Muted,
                        fontSize = 14.sp,
                    )
                }
            }
        }
        s.groups.forEach { g ->
            item(key = "g${g.date}") { DayCard(g, onOpenItem, highlighted = g.date == highlight) }
        }
    }
}

@Composable
fun DayCard(g: DayGroup, onOpenItem: (Long) -> Unit, highlighted: Boolean = false) {
    WhiteCard(
        if (highlighted) Modifier.border(2.dp, Palette.Teal, RoundedCornerShape(20.dp)) else Modifier,
        padding = 16.dp,
    ) {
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
                    .background(if (on) Palette.Card else Color.Transparent)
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
            .background(if (selected) Palette.Ink else Palette.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Palette.OnInk else Palette.Sub,
            maxLines = 1,
        )
    }
}
