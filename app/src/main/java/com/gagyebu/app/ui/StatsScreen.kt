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
import androidx.compose.runtime.getValue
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

data class Slice(val label: String, val emoji: String, val amount: Long, val fraction: Float, val color: Color)
data class Bar(val label: String, val amount: Long, val current: Boolean)

data class StatsState(
    val month: YearMonth = YearMonth.now(),
    val total: Long = 0,
    val slices: List<Slice> = emptyList(),
    val bars: List<Bar> = emptyList(),
    val budget: Long = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    private val month = MutableStateFlow(YearMonth.now())

    val state: StateFlow<StatsState> = month.flatMapLatest { ym ->
        combine(repo.itemsBetween(ym.minusMonths(5), ym), repo.categories, repo.prefs.budget) { items, cats, budget ->
            val lookup = CategoryLookup(cats)
            val expenses = items.filter { it.kind == Kind.EXPENSE }
            val start = Time.monthStart(ym)
            val end = Time.monthStart(ym.plusMonths(1))
            val thisMonth = expenses.filter { it.occurredAt in start until end }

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
                Slice(c?.name ?: "미분류", c?.emoji ?: "❔", sum, sum.toFloat() / total, Palette.Chart[i % Palette.Chart.size])
            } + if (restSum > 0) listOf(Slice("그 밖", "📦", restSum, restSum.toFloat() / total, Palette.ChartOther)) else emptyList()

            val bars = (5 downTo 0).map { back ->
                val m = ym.minusMonths(back.toLong())
                val s = Time.monthStart(m)
                val e = Time.monthStart(m.plusMonths(1))
                Bar("${m.monthValue}월", expenses.filter { it.occurredAt in s until e }.sumOf { it.amount }, back == 0)
            }
            StatsState(ym, total, slices, bars, budget)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsState())

    val chartStyle: StateFlow<String> = repo.prefs.chartStyle
    fun setChartStyle(style: String) = repo.prefs.setChartStyle(style)

    fun prev() = month.update { it.minusMonths(1) }
    fun next() = month.update { if (it < YearMonth.now()) it.plusMonths(1) else it }
}

@Composable
fun StatsScreen(vm: StatsViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val style by vm.chartStyle.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("통계") {
            IconButton(onClick = vm::prev) { Icon(AppIcons.Left, contentDescription = "이전 달", tint = Palette.Muted) }
            Text("${s.month.year % 100}년 ${s.month.monthValue}월", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = vm::next, enabled = s.month < YearMonth.now()) {
                Icon(AppIcons.Right, contentDescription = "다음 달", tint = Palette.Muted)
            }
        }

        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("카테고리별 지출", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                ChartStyleSelector(style, vm::setChartStyle)
            }
            if (s.total > 0 && style != ChartStyle.DONUT) {
                Spacer(Modifier.height(4.dp))
                Text("총 지출 ${won(s.total)}", fontSize = 13.sp, color = Palette.Muted)
            }
            Spacer(Modifier.height(12.dp))
            if (s.total <= 0) {
                Text("이 달에 저장한 지출이 아직 없어요.", fontSize = 13.sp, color = Palette.Muted)
            } else if (style == ChartStyle.BAR) {
                CategoryBars(s.slices)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PieChart(s.slices, s.total, donut = style != ChartStyle.PIE)
                    Spacer(Modifier.width(14.dp))
                    Legend(s.slices, Modifier.weight(1f))
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("월별 지출", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (s.budget > 0) Text("- - 예산 ${manwon(s.budget)} 원", fontSize = 12.sp, color = Palette.Orange)
            }
            Spacer(Modifier.height(12.dp))
            MonthBars(s.bars, s.budget)
            if (s.month == YearMonth.now()) {
                Spacer(Modifier.height(8.dp))
                Text("이번 달은 오늘까지 쓴 금액이에요.", fontSize = 12.sp, color = Palette.Muted)
            }
        }
        Spacer(Modifier.height(24.dp))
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
                    .background(if (on) Color.White else Color.Transparent)
                    .clickable { onPick(key) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun PieChart(slices: List<Slice>, total: Long, donut: Boolean) {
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
                            color = Color.White,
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
                Text("총 지출", fontSize = 11.sp, color = Palette.Muted)
                Text(won(total), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Legend(slices: List<Slice>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        slices.forEach { sl ->
            Row(verticalAlignment = Alignment.CenterVertically) {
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
private fun CategoryBars(slices: List<Slice>) {
    val maxFraction = slices.maxOf { it.fraction }.coerceAtLeast(0.0001f)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        slices.forEach { sl ->
            Column {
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
private fun MonthBars(bars: List<Bar>, budget: Long) {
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
                        color = if (b.current) Palette.TealDark else Palette.Muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.height(chartHeight).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .widthIn(max = 30.dp)
                                .fillMaxWidth()
                                .height(chartHeight * (b.amount.coerceAtLeast(0).toFloat() / maxValue))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                .background(if (b.current) Palette.Teal else Palette.BarSoft)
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

