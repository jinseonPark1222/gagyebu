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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.core.BudgetMath
import com.gagyebu.app.core.Periods
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.Time
import com.gagyebu.app.repo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class ItemRow(
    val id: Long,
    val emoji: String,
    val title: String,
    val subtitle: String,
    val amountText: String,
    val isIncome: Boolean,
    val date: LocalDate,
)

data class HomeState(
    val periodLabel: String = "",
    val daysLeft: Int = 1,
    val budget: Long = 0,
    val spent: Long = 0,
    val saved: Long = 0,
    val pendingCount: Int = 0,
    val recent: List<ItemRow> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo

    val state: StateFlow<HomeState> = repo.prefs.monthStartDay.flatMapLatest { sd ->
        val today = LocalDate.now()
        val ym = Periods.current(today, sd)
        combine(
            repo.monthItems(ym, sd), repo.recent(20), repo.categories, repo.pendingCount, repo.prefs.budget,
        ) { monthItems, recent, cats, pending, budget ->
            val lookup = CategoryLookup(cats)
            val saving = repo.savingIds(cats)
            val hhmm = DateTimeFormatter.ofPattern("HH:mm")
            HomeState(
                periodLabel = Periods.label(ym, sd),
                daysLeft = Periods.daysLeft(today, ym, sd),
                budget = budget,
                spent = monthItems.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }.sumOf { it.amount },
                saved = monthItems.filter { it.kind == Kind.EXPENSE && it.categoryId in saving }.sumOf { it.amount },
                pendingCount = pending,
                recent = recent.map { item ->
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
                        date = at.toLocalDate(),
                    )
                },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun setBudget(value: Long) = repo.setBudget(value)

    /** 고정지출 날짜가 됐으면 대기함에 올린다 */
    fun runFixed() = viewModelScope.launch { runCatching { repo.runFixedItems() } }
}

@Composable
fun HomeScreen(
    onOpenInbox: () -> Unit,
    onOpenItem: (Long) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCalendar: () -> Unit,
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
    val grouped = s.recent.groupBy { it.date }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s.periodLabel, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Row(
                    Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .border(1.dp, Palette.Border, RoundedCornerShape(50))
                        .clickable(onClick = onOpenCalendar)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AppIcons.Calendar, contentDescription = null, tint = Palette.Teal, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("달력", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                }
            }
        }
        item { ListenerPermissionCard() }
        item { BudgetCard(s, onSetBudget = { showBudget = true }) }
        if (s.pendingCount > 0) item { InboxBanner(s.pendingCount, onOpenInbox) }
        item {
            SectionHeader("최근 내역", action = "전체 보기", onAction = onOpenHistory)
        }
        if (s.recent.isEmpty()) {
            item {
                WhiteCard {
                    Text("아직 저장한 내역이 없어요", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("대기함에서 결제를 저장하거나 + 버튼으로 직접 입력해 보세요.", fontSize = 13.sp, color = Palette.Muted)
                }
            }
        }
        grouped.forEach { (date, rows) ->
            item(key = "d$date") {
                WhiteCard(padding = 16.dp) {
                    Text(dayLabel(date), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Sub, modifier = Modifier.padding(bottom = 4.dp))
                    rows.forEach { row -> ItemRowView(row) { onOpenItem(row.id) } }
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

@Composable
private fun BudgetCard(s: HomeState, onSetBudget: () -> Unit) {
    WhiteCard {
        if (s.budget <= 0) {
            Text("이번 달 쓴 돈", fontSize = 13.sp, color = Palette.Muted)
            Spacer(Modifier.height(4.dp))
            Text(won(s.spent), fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onSetBudget,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
            ) { Text("한 달 예산 정하기") }
            return@WhiteCard
        }
        val remaining = s.budget - s.spent
        val percent = BudgetMath.usedPercent(s.spent, s.budget)
        val over = remaining < 0
        val accent = if (over) Palette.Orange else Palette.Teal

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (over) "예산을 넘었어요" else "남은 생활비",
                fontSize = 13.sp,
                color = if (over) Palette.Orange else Palette.Muted,
                modifier = Modifier.weight(1f),
            )
            Text("$percent%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            if (over) "−" + won(-remaining) else won(remaining),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = if (over) Palette.Orange else Palette.Ink,
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(Palette.Track)) {
            Box(
                Modifier
                    .fillMaxWidth((percent.coerceIn(0, 100)) / 100f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(accent)
            )
        }
        Spacer(Modifier.height(14.dp))
        Row {
            StatCell("쓴 돈", won(s.spent), Modifier.weight(1f))
            StatCell("하루 권장", won(BudgetMath.dailyAllowance(remaining, s.daysLeft)), Modifier.weight(1f))
            StatCell("남은 날", "${s.daysLeft}일", Modifier.weight(0.7f))
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "예산 ${won(s.budget)}",
                fontSize = 12.sp,
                color = Palette.Muted,
                modifier = Modifier.weight(1f).clickable(onClick = onSetBudget),
            )
            if (s.saved > 0) Text("이번 달 저축 ${won(s.saved)}", fontSize = 12.sp, color = Palette.TealDark, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, fontSize = 12.sp, color = Palette.Muted)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
