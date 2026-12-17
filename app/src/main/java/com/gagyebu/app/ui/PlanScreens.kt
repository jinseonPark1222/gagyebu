package com.gagyebu.app.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.data.Category
import com.gagyebu.app.data.FixedItem
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.SavingsGoal
import com.gagyebu.app.data.Time
import com.gagyebu.app.repo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

// ======================= 고정 지출·수입 =======================

class FixedViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    val items: StateFlow<List<FixedItem>> = repo.prefs.fixedItems
    val categories: StateFlow<List<Category>> =
        repo.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(item: FixedItem) {
        repo.saveFixed(item)
        viewModelScope.launch { runCatching { repo.runFixedItems() } }
    }

    fun delete(id: Long) = repo.deleteFixed(id)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixedScreen(onBack: () -> Unit, vm: FixedViewModel = viewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val lookup = remember(cats) { CategoryLookup(cats) }
    var editing by remember { mutableStateOf<FixedItem?>(null) }
    val expenses = items.filter { it.kind == Kind.EXPENSE }.sortedBy { it.day }
    val incomes = items.filter { it.kind == Kind.INCOME }.sortedBy { it.day }

    Column(Modifier.fillMaxSize()) {
        BackTitle("고정 지출·수입", onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "월세·구독료·월급처럼 매달 같은 날 오가는 돈을 등록해 두면, 그날 대기함에 올려줘요. " +
                        "같은 금액의 결제 알림이 그 무렵 오면 그 알림으로 대신해요.",
                    fontSize = 13.sp,
                    color = Palette.Muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item {
                val total = expenses.filter { it.active }.sumOf { it.amount }
                WhiteCard(padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("매달 나가는 돈", fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                        Text(won(total), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    if (expenses.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("아직 없어요", fontSize = 14.sp, color = Palette.Muted)
                    }
                    expenses.forEach { f -> FixedRow(f, lookup) { editing = f } }
                }
            }
            if (incomes.isNotEmpty()) {
                item {
                    WhiteCard(padding = 16.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("매달 들어오는 돈", fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                            Text("+" + won(incomes.filter { it.active }.sumOf { it.amount }), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Palette.Blue)
                        }
                        incomes.forEach { f -> FixedRow(f, lookup) { editing = f } }
                    }
                }
            }
            item {
                AddButton("+ 고정 항목 추가") {
                    editing = FixedItem(id = 0, name = "", amount = 0, kind = Kind.EXPENSE, categoryId = null, day = 25)
                }
            }
        }
    }

    editing?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = sheetState, containerColor = Palette.Card) {
            FixedEditor(
                target = target,
                categories = cats.filter { !it.archived },
                onSave = { vm.save(it); editing = null },
                onDelete = { vm.delete(target.id); editing = null },
            )
        }
    }
}

@Composable
private fun FixedRow(f: FixedItem, lookup: CategoryLookup, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryIcon(
            if (f.categoryId != null) lookup.emoji(f.categoryId) else if (f.kind == Kind.INCOME) "💵" else "📌",
            size = 38.dp,
            background = if (f.kind == Kind.INCOME) Palette.BlueSoft else Palette.Chip,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                f.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (f.active) Palette.Ink else Palette.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "매달 ${f.day}일 · ${lookup.label(f.categoryId)}" + if (!f.active) " · 꺼짐" else "",
                fontSize = 12.sp,
                color = Palette.Muted,
                maxLines = 1,
            )
        }
        Text(
            (if (f.kind == Kind.INCOME) "+" else "") + won(f.amount),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !f.active -> Palette.Muted
                f.kind == Kind.INCOME -> Palette.Blue
                else -> Palette.Ink
            },
        )
    }
}

@Composable
private fun FixedEditor(
    target: FixedItem,
    categories: List<Category>,
    onSave: (FixedItem) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(target.name) }
    var amountText by remember { mutableStateOf(if (target.amount > 0) target.amount.toString() else "") }
    var kind by remember { mutableStateOf(target.kind) }
    var catId by remember { mutableStateOf(target.categoryId) }
    var day by remember { mutableStateOf(target.day) }
    var active by remember { mutableStateOf(target.active) }
    val amount = amountText.toLongOrNull() ?: 0L
    val lookup = remember(categories) { CategoryLookup(categories) }
    val parents = categories.filter { it.kind == kind && it.parentId == null }
    val top = lookup.top(catId)
    val subs = top?.let { t -> categories.filter { it.parentId == t.id } }.orEmpty()

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (target.id == 0L) "고정 항목 추가" else "고정 항목 고치기", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        TwoWayToggle(
            left = "나가는 돈",
            right = "들어오는 돈",
            leftSelected = kind == Kind.EXPENSE,
            onLeft = { if (kind != Kind.EXPENSE) { kind = Kind.EXPENSE; catId = null } },
            onRight = { if (kind != Kind.INCOME) { kind = Kind.INCOME; catId = null } },
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(30) },
            label = { Text("이름 (예: 월세, 넷플릭스)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = amountText,
            onValueChange = { s -> amountText = s.filter { it.isDigit() }.take(11) },
            label = { Text("금액") },
            suffix = { Text("원") },
            supportingText = { if (amount > 0) Text(won(amount)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Column {
            Text("매달 며칠", fontSize = 13.sp, color = Palette.Muted)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton("−") { day = if (day <= 1) 31 else day - 1 }
                Text(
                    "${day}일",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(72.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                StepButton("+") { day = if (day >= 31) 1 else day + 1 }
                Spacer(Modifier.width(12.dp))
                if (day >= 29) Text("없는 달은 말일에", fontSize = 12.sp, color = Palette.Muted)
            }
        }
        Column {
            Text("카테고리", fontSize = 13.sp, color = Palette.Muted)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(parents, key = { it.id }) { c ->
                    PickChip("${c.emoji} ${c.name}", selected = top?.id == c.id, onClick = { catId = if (top?.id == c.id && catId == c.id) null else c.id })
                }
            }
            if (subs.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(subs, key = { it.id }) { c ->
                        FilterChipSmall(c.name, catId == c.id) { catId = if (catId == c.id) c.parentId else c.id }
                    }
                }
            }
        }
        if (target.id != 0L) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("사용", fontSize = 15.sp, modifier = Modifier.weight(1f))
                Switch(checked = active, onCheckedChange = { active = it }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (target.id != 0L) TextButton(onClick = onDelete) { Text("삭제", color = Palette.Orange) }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    onSave(target.copy(name = name.trim(), amount = amount, kind = kind, categoryId = catId, day = day, active = active))
                },
                enabled = name.isNotBlank() && amount > 0,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
            ) { Text("저장") }
        }
    }
}

@Composable
fun StepButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Chip).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 20.sp, color = Palette.Sub) }
}

@Composable
fun AddButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Palette.ChartOther, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 15.sp, color = Palette.Sub) }
}

// ======================= 저축 =======================

data class GoalView(val goal: SavingsGoal, val saved: Long, val months: Int)

data class SavingsState(
    val goals: List<GoalView> = emptyList(),
    /** '저축' 전체로 모은 돈 (목표 없이 저축에 바로 넣은 것 포함) */
    val totalSaved: Long = 0,
    val thisPeriod: Long = 0,
)

class SavingsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo

    val state: StateFlow<SavingsState> =
        combine(repo.savingItems(), repo.categories, repo.prefs.savingsGoals) { items, cats, goals ->
            val saving = repo.savingIds(cats)
            val savingItems = items.filter { it.kind == Kind.EXPENSE && it.categoryId in saving }
            val today = LocalDate.now()
            val periodStart = repo.periodStartMillis(repo.currentPeriod())
            SavingsState(
                goals = goals.map { g ->
                    val from = Time.dayStart(g.startDate)
                    GoalView(
                        goal = g,
                        saved = savingItems.filter { it.categoryId == g.categoryId && it.occurredAt >= from }.sumOf { it.amount },
                        months = (ChronoUnit.MONTHS.between(g.startDate.withDayOfMonth(1), today.withDayOfMonth(1)).toInt() + 1).coerceAtLeast(1),
                    )
                },
                totalSaved = savingItems.sumOf { it.amount },
                thisPeriod = savingItems.filter { it.occurredAt >= periodStart }.sumOf { it.amount },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavingsState())

    fun add(name: String, emoji: String, start: LocalDate, target: Long) =
        viewModelScope.launch { repo.addSavingsGoal(name, emoji, start, target) }

    fun update(g: SavingsGoal) = viewModelScope.launch { repo.updateSavingsGoal(g) }
    fun delete(g: SavingsGoal) = viewModelScope.launch { repo.deleteSavingsGoal(g) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsScreen(onBack: () -> Unit, vm: SavingsViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SavingsGoal?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackTitle("저축", onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                WhiteCard {
                    Text("지금까지 모은 돈", fontSize = 13.sp, color = Palette.Muted)
                    Spacer(Modifier.height(2.dp))
                    Text(won(s.totalSaved), fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("이번 달 ${won(s.thisPeriod)}", fontSize = 13.sp, color = Palette.TealDark, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "적금·저축으로 보낸 돈을 '🐷 저축' 카테고리로 저장하면 여기에 모여요. 저축은 지출 합계와 예산에서 빠져요.",
                        fontSize = 12.sp,
                        color = Palette.Muted,
                    )
                }
            }
            if (s.goals.isNotEmpty()) item { SectionHeader("목표") }
            items(s.goals, key = { it.goal.id }) { gv -> GoalCard(gv) { editing = gv.goal } }
            item {
                AddButton("+ 저축 목표 추가") {
                    editing = SavingsGoal(id = 0, name = "", emoji = "🐷", startDate = LocalDate.now(), target = 0, categoryId = 0)
                }
            }
        }
    }

    editing?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = sheetState, containerColor = Palette.Card) {
            GoalEditor(
                target = target,
                onSave = { g ->
                    if (g.id == 0L) vm.add(g.name, g.emoji, g.startDate, g.target) else vm.update(g)
                    editing = null
                },
                onDelete = { vm.delete(target); editing = null },
            )
        }
    }
}

@Composable
private fun GoalCard(gv: GoalView, onClick: () -> Unit) {
    val g = gv.goal
    val percent = if (g.target > 0) (gv.saved * 100 / g.target).toInt() else 0
    WhiteCard(Modifier.clickable(onClick = onClick), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryIcon(g.emoji, size = 40.dp, background = Palette.TealSoft)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${g.startDate.year % 100}.${g.startDate.monthValue}.${g.startDate.dayOfMonth}부터 · ${gv.months}개월째",
                    fontSize = 12.sp,
                    color = Palette.Muted,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(won(gv.saved), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (g.target > 0) Text("/ ${won(g.target)}", fontSize = 12.sp, color = Palette.Muted)
            }
        }
        if (g.target > 0) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(Palette.Track)) {
                Box(
                    Modifier
                        .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(Palette.Teal)
                )
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Text(
                    if (gv.saved >= g.target) "목표 달성!" else "앞으로 ${won(g.target - gv.saved)}",
                    fontSize = 12.sp,
                    color = if (gv.saved >= g.target) Palette.Teal else Palette.Muted,
                    fontWeight = if (gv.saved >= g.target) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                )
                Text("$percent% · 한 달 평균 ${won(gv.saved / gv.months)}", fontSize = 12.sp, color = Palette.Muted)
            }
        } else {
            Spacer(Modifier.height(6.dp))
            Text("한 달 평균 ${won(gv.saved / gv.months)}", fontSize = 12.sp, color = Palette.Muted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GoalEditor(target: SavingsGoal, onSave: (SavingsGoal) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(target.name) }
    var emoji by remember { mutableStateOf(target.emoji) }
    var start by remember { mutableStateOf(target.startDate) }
    var targetText by remember { mutableStateOf(if (target.target > 0) target.target.toString() else "") }
    var showDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val goalAmount = targetText.toLongOrNull() ?: 0L

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (target.id == 0L) "저축 목표 추가" else "저축 목표 고치기", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryIcon(emoji, size = 48.dp, background = Palette.TealSoft)
            Spacer(Modifier.width(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(20) },
                label = { Text("이름 (예: 여행 자금, 비상금)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("🐷", "💰", "🏦", "📈", "✈️", "🏠", "🚗", "💍", "🎓", "🎁", "🛟", "❤️").forEach { e ->
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (e == emoji) Palette.TealSoft else Color.Transparent)
                        .clickable { emoji = e },
                    contentAlignment = Alignment.Center,
                ) { Text(e, fontSize = 20.sp) }
            }
        }
        OutlinedTextField(
            value = targetText,
            onValueChange = { s -> targetText = s.filter { it.isDigit() }.take(12) },
            label = { Text("목표 금액 (비워 두면 목표 없이 모으기)") },
            suffix = { Text("원") },
            supportingText = { if (goalAmount > 0) Text(won(goalAmount)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showDate = true }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("시작일", fontSize = 15.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
            Text("${start.year}년 ${start.monthValue}월 ${start.dayOfMonth}일", fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        Text("시작일부터 이 목표로 저장한 돈을 모아서 보여줘요.", fontSize = 12.sp, color = Palette.Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (target.id != 0L) TextButton(onClick = { confirmDelete = true }) { Text("목표 삭제", color = Palette.Orange) }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { onSave(target.copy(name = name.trim(), emoji = emoji, startDate = start, target = goalAmount)) },
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
            ) { Text("저장") }
        }
    }

    if (showDate) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = start.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let {
                        start = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDate = false
                }) { Text("확인") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("취소") } },
        ) { DatePicker(state = dateState) }
    }

    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("목표를 지울까요?") },
            text = { Text("목표만 지워져요. 그동안 저장한 저축 내역은 그대로 남아요.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("삭제", color = Palette.Orange) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
        )
    }
}
