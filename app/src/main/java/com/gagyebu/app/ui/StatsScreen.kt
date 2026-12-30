package com.gagyebu.app.ui

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.core.Periods
import com.gagyebu.app.data.ChartStyle
import com.gagyebu.app.data.Kind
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
import java.time.YearMonth

data class Slice(
    val label: String,
    val emoji: String,
    val amount: Long,
    val fraction: Float,
    val color: Color,
    /** 누르면 볼 카테고리 (미분류는 FILTER_UNCATEGORIZED, '그 밖'은 null) */
    val catId: Long? = null,
)
data class Bar(val label: String, val amount: Long, val current: Boolean)

/** 카테고리 예산 한 줄 */
data class CatBudgetRow(val catId: Long, val name: String, val emoji: String, val spent: Long, val budget: Long)

/** 카드별 지출 한 줄 (cardId null = 카드 안 고름) */
data class CardSpendRow(val cardId: Long?, val name: String, val spent: Long, val budget: Long)

data class StatsState(
    val month: YearMonth = YearMonth.now(),
    val startDay: Int = 1,
    val isCurrent: Boolean = true,
    val monthSaved: Long = 0,
    /** 그래프에 보여줄 종류: Kind.EXPENSE 또는 Kind.INCOME */
    val kind: String = Kind.EXPENSE,
    val total: Long = 0,
    val slices: List<Slice> = emptyList(),
    val bars: List<Bar> = emptyList(),
    val budget: Long = 0,
    /** 이 달의 수입·지출 합계 (요약 카드용) */
    val monthIncome: Long = 0,
    val monthExpense: Long = 0,
    val catBudgets: List<CatBudgetRow> = emptyList(),
    val cardRows: List<CardSpendRow> = emptyList(),
    /** 대분류를 눌렀을 때 보여줄 소분류별 조각 (대분류 id -> 조각들) */
    val subSlices: Map<Long, List<Slice>> = emptyMap(),
)

@OptIn(ExperimentalCoroutinesApi::class)
/** 다른 곳(결산 알림)에서 통계의 특정 달을 열 때 */
object StatsJump {
    val month = MutableStateFlow<YearMonth?>(null)
}

class StatsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    private val month = MutableStateFlow(repo.currentPeriod())
    private val kind = MutableStateFlow(Kind.EXPENSE)
    private var lastCurrent = repo.currentPeriod()

    /** 화면으로 돌아올 때 달이 바뀌었으면, 이번 달을 보고 있던 경우 새 달로 옮긴다 */
    fun refreshPeriod() {
        val cur = repo.currentPeriod()
        if (cur == lastCurrent) return
        if (month.value == lastCurrent) month.value = cur
        lastCurrent = cur
    }

    val state: StateFlow<StatsState> = combine(month, kind, repo.prefs.monthStartDay) { ym, k, sd -> Triple(ym, k, sd) }.flatMapLatest { (ym, k, sd) ->
        combine(
            repo.itemsBetween(ym.minusMonths(5), ym, sd), repo.categories, repo.prefs.budget, repo.prefs.catBudgets, repo.prefs.cards,
        ) { items, cats, budget, catBudgets, cards ->
            val lookup = CategoryLookup(cats)
            val saving = repo.savingIds(cats)
            val start = repo.periodStartMillis(ym, sd)
            val end = repo.periodEndMillis(ym, sd)
            val monthAll = items.filter { it.occurredAt in start until end }
            // 저축은 지출 그래프에서 뺀다
            val picked = items.filter { it.kind == k && (k == Kind.INCOME || it.categoryId !in saving) }
            val thisMonth = picked.filter { it.occurredAt in start until end }

            // 대분류별 합계 (소분류는 대분류에 합친다)
            val byTop = thisMonth.groupBy { lookup.top(it.categoryId)?.id }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
                .filterValues { it > 0 }
                .toList()
                .sortedByDescending { it.second }
            val total = byTop.sumOf { it.second }
            val shown = if (byTop.size > 6) byTop.take(5) else byTop
            val restSum = byTop.drop(shown.size).sumOf { it.second }
            val slices = shown.mapIndexed { i, (catId, sum) ->
                val c = lookup[catId]
                Slice(
                    c?.name ?: "미분류", c?.emoji ?: "❔", sum, sum.toFloat() / total,
                    Palette.Chart[i % Palette.Chart.size], catId ?: FILTER_UNCATEGORIZED,
                )
            } + if (restSum > 0) listOf(Slice("그 밖", "📦", restSum, restSum.toFloat() / total, Palette.ChartOther)) else emptyList()

            // 대분류 안의 소분류별 합계 (소분류를 안 고른 내역은 '소분류 안 고름')
            val subSlices = byTop.mapNotNull { (topId, _) -> topId }.associateWith { topId ->
                val inTop = thisMonth.filter { lookup.top(it.categoryId)?.id == topId }
                val subs = inTop.groupBy { it.categoryId ?: topId }
                    .mapValues { (_, list) -> list.sumOf { it.amount } }
                    .filterValues { it > 0 }
                    .toList()
                    .sortedByDescending { it.second }
                val sum = subs.sumOf { it.second }
                subs.mapIndexed { i, (id, v) ->
                    val c = lookup[id]
                    val direct = id == topId
                    Slice(
                        if (direct) "소분류 안 고름" else c?.name ?: "?",
                        if (direct) "▫️" else c?.emoji ?: "❔",
                        v, v.toFloat() / sum,
                        if (direct) Palette.ChartOther else Palette.Chart[i % Palette.Chart.size],
                        id,
                    )
                }
            }

            val bars = (5 downTo 0).map { back ->
                val m = ym.minusMonths(back.toLong())
                val s = repo.periodStartMillis(m, sd)
                val e = repo.periodEndMillis(m, sd)
                Bar("${m.monthValue}월", picked.filter { it.occurredAt in s until e }.sumOf { it.amount }, back == 0)
            }
            val spentByTop = monthAll.filter { it.kind == Kind.EXPENSE }
                .groupBy { lookup.top(it.categoryId)?.id }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
            val catRows = catBudgets.mapNotNull { (id, b) ->
                val c = lookup[id]?.takeIf { !it.archived } ?: return@mapNotNull null
                CatBudgetRow(id, c.name, c.emoji, spentByTop[id] ?: 0L, b)
            }.sortedByDescending { it.spent.toDouble() / it.budget }
            // 카드별 지출 (저축 빼고). 카드를 하나도 안 썼으면 비워 둔다
            val byCard = monthAll.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }
                .groupBy { it.cardId }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
            val cardById = cards.associateBy { it.id }
            val cardRows = if (byCard.keys.all { it == null }) emptyList() else {
                byCard.filterValues { it > 0 }.map { (id, sum) ->
                    val c = id?.let { cardById[it] }
                    CardSpendRow(id, c?.name ?: if (id == null) "카드 안 고름" else "지운 카드", sum, c?.budget ?: 0L)
                }.sortedWith(compareBy<CardSpendRow> { it.cardId == null }.thenByDescending { it.spent })
            }
            StatsState(
                month = ym,
                startDay = sd,
                isCurrent = ym >= repo.currentPeriod(),
                monthSaved = monthAll.filter { it.kind == Kind.EXPENSE && it.categoryId in saving }.sumOf { it.amount },
                kind = k,
                total = total,
                slices = slices,
                bars = bars,
                budget = budget,
                monthIncome = monthAll.filter { it.kind == Kind.INCOME }.sumOf { it.amount },
                monthExpense = monthAll.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }.sumOf { it.amount },
                catBudgets = catRows,
                cardRows = cardRows,
                subSlices = subSlices,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsState())

    val chartStyle: StateFlow<String> = repo.prefs.chartStyle
    fun setChartStyle(style: String) = repo.prefs.setChartStyle(style)
    fun setKind(k: String) { kind.value = k }

    fun prev() = month.update { it.minusMonths(1) }
    /** 결산 알림을 눌러 들어왔을 때 그 달로 */
    fun show(ym: YearMonth) { month.value = if (ym > repo.currentPeriod()) repo.currentPeriod() else ym }
    fun next() = month.update { if (it < repo.currentPeriod()) it.plusMonths(1) else it }
}

@Composable
fun StatsScreen(
    onOpenHistory: (catId: Long?, period: YearMonth) -> Unit = { _, _ -> },
    onOpenCard: (cardId: Long, period: YearMonth) -> Unit = { _, _ -> },
    vm: StatsViewModel = viewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val style by vm.chartStyle.collectAsStateWithLifecycle()
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        vm.refreshPeriod()
        onPauseOrDispose { }
    }
    val jump by StatsJump.month.collectAsStateWithLifecycle()
    LaunchedEffect(jump) {
        jump?.let { vm.show(it); StatsJump.month.value = null }
    }
    val isIncome = s.kind == Kind.INCOME
    // 소분류 그래프로 들어간 대분류 (달·지출/수입을 바꾸면 처음으로)
    var drill by rememberSaveable(s.month, s.kind) { mutableStateOf<Long?>(null) }
    val word = if (isIncome) "수입" else "지출"

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("통계") {
            IconButton(onClick = vm::prev) { Icon(AppIcons.Left, contentDescription = "이전 달", tint = Palette.Muted) }
            Text(Periods.label(s.month, s.startDay), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = vm::next, enabled = !s.isCurrent) {
                Icon(AppIcons.Right, contentDescription = "다음 달", tint = Palette.Muted)
            }
        }

        MonthSummary(s)
        Spacer(Modifier.height(12.dp))
        TwoWayToggle(
            left = "지출",
            right = "수입",
            leftSelected = !isIncome,
            onLeft = { vm.setKind(Kind.EXPENSE) },
            onRight = { vm.setKind(Kind.INCOME) },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))

        // 대분류를 누르면 그 안의 소분류별 그래프로 들어간다 (소분류가 없는 카테고리는 바로 내역)
        val drillSlices = drill?.let { s.subSlices[it] }
        val drillCat = drill?.let { id -> s.slices.firstOrNull { it.catId == id } }
        val pickTop: (Long) -> Unit = { id ->
            if (s.subSlices.containsKey(id)) drill = id else onOpenHistory(id, s.month)
        }
        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (drillSlices != null && drillCat != null) {
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { drill = null }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.Left, contentDescription = "전체 카테고리로", tint = Palette.Sub, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("${drillCat.emoji} ${drillCat.label} 안에서", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text("카테고리별 $word", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                ChartStyleSelector(style, vm::setChartStyle)
            }
            val slices = drillSlices ?: s.slices
            val total = if (drillSlices != null) drillSlices.sumOf { it.amount } else s.total
            val onPick: (Long) -> Unit = if (drillSlices != null) ({ onOpenHistory(it, s.month) }) else pickTop
            if (total > 0 && style != ChartStyle.DONUT) {
                Spacer(Modifier.height(4.dp))
                Text("총 ${won(total)}", fontSize = 13.sp, color = Palette.Muted)
            }
            Spacer(Modifier.height(12.dp))
            if (total <= 0) {
                Text("이 달에 저장한 ${word}이 아직 없어요.", fontSize = 13.sp, color = Palette.Muted)
            } else if (style == ChartStyle.BAR) {
                CategoryBars(slices, onPick)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PieChart(slices, total, donut = style != ChartStyle.PIE, centerLabel = if (drillCat != null && drillSlices != null) drillCat.label else "총 $word")
                    Spacer(Modifier.width(14.dp))
                    Legend(slices, Modifier.weight(1f), onPick)
                }
            }
            if (total > 0) {
                Spacer(Modifier.height(10.dp))
                if (drillSlices != null && drill != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val noSubs = slices.size == 1 && slices[0].catId == drill
                        Text(
                            if (noSubs) "소분류로 나눈 내역이 없어요 · 카테고리 편집에서 소분류를 만들 수 있어요" else "소분류를 누르면 그 내역만 보여요",
                            fontSize = 12.sp,
                            color = Palette.Muted,
                            modifier = Modifier.weight(1f),
                        )
                        val id = drill ?: 0L
                        TextButton(onClick = { onOpenHistory(id, s.month) }) {
                            Text("${drillCat?.label ?: ""} 내역 전체", fontSize = 13.sp, color = Palette.Teal, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Text("카테고리를 누르면 그 안의 소분류별로 나눠 보여요", fontSize = 12.sp, color = Palette.Muted)
                }
            }
        }

        if (!isIncome && s.catBudgets.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            CategoryBudgetCard(s.catBudgets) { onOpenHistory(it, s.month) }
        }
        if (!isIncome && s.cardRows.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            CardSpendCard(s.cardRows, s.monthExpense) { onOpenCard(it, s.month) }
        }

        Spacer(Modifier.height(12.dp))
        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("월별 $word", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!isIncome && s.budget > 0) Text("- - 예산 ${manwon(s.budget)} 원", fontSize = 12.sp, color = Palette.Orange)
            }
            Spacer(Modifier.height(12.dp))
            MonthBars(
                s.bars,
                budget = if (isIncome) 0 else s.budget,
                strong = if (isIncome) Palette.Blue else Palette.Teal,
                soft = if (isIncome) Palette.BlueSoft2 else Palette.BarSoft,
                labelColor = if (isIncome) Palette.Blue else Palette.TealDark,
            )
            if (s.isCurrent) {
                Spacer(Modifier.height(8.dp))
                Text(if (isIncome) "이번 달은 오늘까지 받은 금액이에요." else "이번 달은 오늘까지 쓴 금액이에요.", fontSize = 12.sp, color = Palette.Muted)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 카테고리 예산: 카테고리마다 쓴 돈 / 예산 막대. 누르면 그 카테고리 내역 */
@Composable
private fun CategoryBudgetCard(rows: List<CatBudgetRow>, onOpen: (Long) -> Unit) {
    WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
        Text("카테고리 예산", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        rows.forEach { r ->
            val over = r.spent > r.budget
            val percent = if (r.budget > 0) (r.spent * 100 / r.budget).toInt() else 0
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpen(r.catId) }
                    .padding(vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.emoji, fontSize = 16.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(r.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(won(r.spent), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (over) Palette.Orange else Palette.Ink)
                    Text(" / ${won(r.budget)}", fontSize = 12.sp, color = Palette.Muted)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Palette.Track)) {
                    Box(
                        Modifier
                            .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(if (over) Palette.Orange else Palette.Teal)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (over) "${won(r.spent - r.budget)} 넘었어요" else "$percent% · ${won(r.budget - r.spent)} 남음",
                    fontSize = 12.sp,
                    color = if (over) Palette.Orange else Palette.Muted,
                )
            }
        }
        Text("예산은 더보기 → 카테고리 편집에서 바꿔요", fontSize = 12.sp, color = Palette.Muted)
    }
}

/** 카드별 지출: 어떤 카드를 많이 쓰는지. 예산이 있으면 예산 막대, 없으면 전체 지출 중 비율 */
@Composable
private fun CardSpendCard(rows: List<CardSpendRow>, total: Long, onOpen: (Long) -> Unit) {
    WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
        Text("카드별 지출", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        rows.forEach { r ->
            val hasBudget = r.budget > 0
            val over = hasBudget && r.spent > r.budget
            val base = if (hasBudget) r.budget else total
            val percent = if (base > 0) (r.spent * 100 / base).toInt() else 0
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = r.cardId != null) { r.cardId?.let(onOpen) }
                    .padding(vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (r.cardId == null) "▫️" else "💳", fontSize = 15.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        r.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (r.cardId == null) Palette.Muted else Palette.Ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(won(r.spent), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (over) Palette.Orange else Palette.Ink)
                    if (hasBudget) Text(" / ${won(r.budget)}", fontSize = 12.sp, color = Palette.Muted)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Palette.Track)) {
                    Box(
                        Modifier
                            .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(
                                when {
                                    over -> Palette.Orange
                                    r.cardId == null -> Palette.ChartOther
                                    hasBudget -> Palette.Teal
                                    else -> Palette.Blue
                                }
                            )
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        over -> "한도보다 ${won(r.spent - r.budget)} 넘었어요"
                        hasBudget -> "한도의 $percent% · ${won(r.budget - r.spent)} 남음"
                        else -> "전체 지출의 $percent%"
                    },
                    fontSize = 12.sp,
                    color = if (over) Palette.Orange else Palette.Muted,
                )
            }
        }
        Text("카드 이름·사용한도는 더보기 → 카드에서 바꿔요", fontSize = 12.sp, color = Palette.Muted)
    }
}

/** 그래프 모양 고르기: 도넛 / 원 / 막대 */
@Composable
private fun ChartStyleSelector(selected: String, onPick: (String) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(Palette.Track).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(ChartStyle.DONUT to "도넛", ChartStyle.PIE to "원", ChartStyle.BAR to "막대").forEach { (key, label) ->
            val on = key == selected
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = if (on) Palette.Ink else Palette.Sub,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) Palette.Card else Color.Transparent)
                    .clickable { onPick(key) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun PieChart(slices: List<Slice>, total: Long, donut: Boolean, centerLabel: String = "총 지출") {
    val desc = slices.joinToString(", ") { "${it.label} ${Math.round(it.fraction * 100)}%" }
    Box(Modifier.size(136.dp).semantics { contentDescription = "카테고리별 지출 비율: $desc" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(136.dp)) {
            if (donut) {
                val strokeW = 18.dp.toPx()
                val inset = strokeW / 2
                val arcSize = Size(size.width - strokeW, size.height - strokeW)
                var start = -90f
                val gap = if (slices.size > 1) 1.5f else 0f
                slices.forEach { sl ->
                    val sweep = 360f * sl.fraction
                    drawArc(
                        color = sl.color,
                        startAngle = start + gap / 2,
                        sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeW),
                    )
                    start += sweep
                }
            } else {
                var start = -90f
                slices.forEach { sl ->
                    val sweep = 360f * sl.fraction
                    drawArc(color = sl.color, startAngle = start, sweepAngle = sweep, useCenter = true)
                    start += sweep
                }
                // 조각 사이에 흰 선을 그어 구분한다.
                if (slices.size > 1) {
                    start = -90f
                    slices.forEach { sl ->
                        val sweep = 360f * sl.fraction
                        drawArc(
                            color = Palette.Card,
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = true,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                        start += sweep
                    }
                }
            }
        }
        if (donut) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerLabel, fontSize = 11.sp, color = Palette.Muted)
                Text(won(total), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Legend(slices: List<Slice>, modifier: Modifier = Modifier, onPick: (Long) -> Unit = {}) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        slices.forEach { sl ->
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = sl.catId != null) { sl.catId?.let(onPick) }
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(sl.color))
                Spacer(Modifier.width(6.dp))
                Text("${sl.emoji} ${sl.label}", fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                Text(num(sl.amount), fontSize = 12.sp, color = Palette.Muted)
                Text(
                    "${Math.round(sl.fraction * 100)}%",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.widthIn(min = 38.dp).padding(start = 6.dp),
                )
            }
        }
    }
}

/** 막대 모양: 카테고리마다 가로 막대. 가장 많이 쓴 카테고리가 꽉 찬 막대가 된다. */
@Composable
private fun CategoryBars(slices: List<Slice>, onPick: (Long) -> Unit = {}) {
    val maxFraction = slices.maxOf { it.fraction }.coerceAtLeast(0.0001f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        slices.forEach { sl ->
            Column(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = sl.catId != null) { sl.catId?.let(onPick) }
                    .padding(vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${sl.emoji} ${sl.label}", fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(won(sl.amount), fontSize = 12.sp, color = Palette.Muted)
                    Text(
                        "${Math.round(sl.fraction * 100)}%",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.widthIn(min = 40.dp).padding(start = 8.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Palette.Track)) {
                    Box(
                        Modifier
                            .fillMaxWidth((sl.fraction / maxFraction).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(sl.color)
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthBars(
    bars: List<Bar>,
    budget: Long,
    strong: Color = Palette.Teal,
    soft: Color = Palette.BarSoft,
    labelColor: Color = Palette.TealDark,
) {
    val maxValue = maxOf(budget, bars.maxOfOrNull { it.amount } ?: 0L, 1L)
    val chartHeight = 120.dp
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            bars.forEach { b ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (b.amount > 0) manwon(b.amount) else "",
                        modifier = Modifier.height(16.dp),
                        fontSize = 11.sp,
                        fontWeight = if (b.current) FontWeight.Bold else FontWeight.Normal,
                        color = if (b.current) labelColor else Palette.Muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.height(chartHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .widthIn(max = 30.dp)
                                .fillMaxWidth()
                                .height(chartHeight * (b.amount.coerceAtLeast(0).toFloat() / maxValue))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                .background(if (b.current) strong else soft)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        b.label,
                        fontSize = 12.sp,
                        fontWeight = if (b.current) FontWeight.Bold else FontWeight.Normal,
                        color = if (b.current) Palette.Ink else Palette.Muted,
                    )
                }
            }
        }
        if (budget > 0) {
            // 예산 높이에 점선. 금액 글자 줄(16dp)과 간격(4dp)만큼 내려 그린다.
            val lineY = 20.dp + chartHeight * (1f - budget.toFloat() / maxValue)
            Canvas(Modifier.fillMaxWidth().height(1.dp).offset(y = lineY)) {
                drawLine(
                    color = Palette.Orange,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                )
            }
        }
    }
}


/** 이 달의 수입 · 지출 · 남은 돈 */
@Composable
private fun MonthSummary(s: StatsState) {
    val left = s.monthIncome - s.monthExpense - s.monthSaved
    WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
        Row {
            SummaryCell("수입", "+" + won(s.monthIncome), Palette.Blue, Modifier.weight(1f))
            SummaryCell("지출", won(s.monthExpense), Palette.Ink, Modifier.weight(1f))
            SummaryCell("저축", won(s.monthSaved), Palette.TealDark, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("수입 − 지출 − 저축", fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
            Text(
                (if (left < 0) "−" else "") + won(kotlin.math.abs(left)),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (left < 0) Palette.Orange else Palette.Ink,
            )
        }
    }
}

@Composable
private fun SummaryCell(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, fontSize = 12.sp, color = Palette.Muted)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
    }
}
