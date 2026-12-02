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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.core.BudgetMath
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.Time
import com.gagyebu.app.repo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth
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
    val month: YearMonth = YearMonth.now(),
    val budget: Long = 0,
    val spent: Long = 0,
    val income: Long = 0,
    val pendingCount: Int = 0,
    val recent: List<ItemRow> = emptyList(),
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    private val month = YearMonth.now()

    val state: StateFlow<HomeState> = combine(
        repo.monthItems(month), repo.recent(30), repo.categories, repo.pendingCount, repo.prefs.budget,
    ) { monthItems, recent, cats, pending, budget ->
        val lookup = CategoryLookup(cats)
        val hhmm = DateTimeFormatter.ofPattern("HH:mm")
        HomeState(
            month = month,
            budget = budget,
            spent = monthItems.filter { it.kind == Kind.EXPENSE }.sumOf { it.amount },
            income = monthItems.filter { it.kind == Kind.INCOME }.sumOf { it.amount },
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
                    amountText = (if (isIncome) "+" else if (item.amount < 0) "+" else "−") + won(kotlin.math.abs(item.amount)),
                    isIncome = isIncome || item.amount < 0,
                    date = at.toLocalDate(),
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun setBudget(value: Long) = repo.setBudget(value)
}

@Composable
fun HomeScreen(
    onOpenInbox: () -> Unit,
    onOpenItem: (Long) -> Unit,
    onOpenStats: () -> Unit,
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
    val grouped = s.recent.groupBy { it.date }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "${s.month.year}년 ${s.month.monthValue}월",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp),
            )
        }
        item { ListenerPermissionCard() }
        item { BudgetCard(s, onSetBudget = { showBudget = true }) }
        if (s.pendingCount > 0) item { InboxBanner(s.pendingCount, onOpenInbox) }
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text("최근 내역", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("통계 보기", fontSize = 13.sp, color = Palette.Teal, modifier = Modifier.clickable(onClick = onOpenStats))
            }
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
                    Text(dayLabel(date), fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.padding(bottom = 4.dp))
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
            Text("이번 달 쓴 돈", fontSize = 14.sp, color = Palette.Muted)
            Text(won(s.spent), fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text("한 달 생활비 예산을 정하면 남은 돈과 하루 권장 지출을 알려드려요.", fontSize = 13.sp, color = Palette.Sub)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onSetBudget) { Text("예산 정하기") }
            return@WhiteCard
        }
        val remaining = s.budget - s.spent
        val percent = BudgetMath.usedPercent(s.spent, s.budget)
        val today = LocalDate.now()
        val over = remaining < 0
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (over) "예산을 넘었어요" else "이번 달 남은 생활비",
                fontSize = 14.sp,
                color = if (over) Palette.Orange else Palette.Muted,
                modifier = Modifier.weight(1f),
            )
            Text(
                "$percent% 사용",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (over) Palette.Orange else Palette.Teal,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (over) Palette.OrangeSoft else Palette.TealSoft)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (over) "−" + won(-remaining) else won(remaining),
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = if (over) Palette.Orange else Palette.Ink,
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Palette.Track)) {
            Box(
                Modifier
                    .fillMaxWidth((percent.coerceIn(0, 100)) / 100f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(if (over) Palette.Orange else Palette.Teal)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row {
            Text("${won(s.spent)} 사용", fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
            Text(
                "예산 ${won(s.budget)}",
                fontSize = 13.sp,
                color = Palette.Muted,
                modifier = Modifier.clickable(onClick = onSetBudget),
            )
        }
        if (s.month == YearMonth.now()) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("하루 권장 지출", fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                Text(won(BudgetMath.dailyAllowance(remaining, today)), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(" · ${BudgetMath.daysLeft(today)}일 남음", fontSize = 13.sp, color = Palette.Muted)
            }
        }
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
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Teal),
            contentAlignment = Alignment.Center,
        ) { Icon(AppIcons.Inbox, contentDescription = null, tint = Color.White) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("대기함에 새 결제 ${count}건", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("저장할지 골라주세요", fontSize = 13.sp, color = Palette.Sub)
        }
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
        CategoryIcon(row.emoji, background = if (row.isIncome) Palette.BlueSoft else Palette.Chip)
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
