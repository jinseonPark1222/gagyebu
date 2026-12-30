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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.core.Periods
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.PayCard
import com.gagyebu.app.repo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/** 직접 추가할 때 고르는 카드사 (웹 체험판과 같음) */
val CARD_PRESETS = listOf(
    "신한카드", "삼성카드", "현대카드", "KB국민카드", "롯데카드", "하나카드", "우리카드", "BC카드",
    "NH농협카드", "IBK기업은행", "카카오뱅크", "토스뱅크", "카카오페이", "네이버페이", "현금",
)

/** 카드 한 줄: 카드 + 이번 기간 쓴 돈 */
data class CardRow(val card: PayCard, val spent: Long)

data class CardsState(
    val periodLabel: String = "",
    val rows: List<CardRow> = emptyList(),
    /** 카드를 고르지 않은 지출 */
    val noCard: Long = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CardsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo

    val state: StateFlow<CardsState> = repo.prefs.monthStartDay.flatMapLatest { sd ->
        val ym = repo.currentPeriod()
        combine(repo.prefs.cards, repo.monthItems(ym, sd), repo.categories) { cards, items, cats ->
            val saving = repo.savingIds(cats)
            val spend = items.filter { it.kind == Kind.EXPENSE && it.categoryId !in saving }
            val byCard = spend.groupBy { it.cardId }.mapValues { (_, v) -> v.sumOf { it.amount } }
            CardsState(
                periodLabel = Periods.label(ym, sd),
                rows = cards.filter { !it.archived }
                    .map { CardRow(it, byCard[it.id] ?: 0L) }
                    .sortedByDescending { it.spent },
                noCard = byCard[null] ?: 0L,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardsState())

    fun save(card: PayCard) = repo.saveCard(card)
    fun archive(card: PayCard) = repo.archiveCard(card.id)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardsScreen(onBack: () -> Unit, vm: CardsViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<PayCard?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackTitle("카드", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(
                    "결제 알림의 카드사·끝자리로 카드가 자동으로 생겨요. 이름을 바꾸거나 한 달 사용한도를 정할 수 있어요. 입력할 때 카드를 먼저 고르면 어떤 카드를 많이 쓰는지 보여요.",
                    fontSize = 13.sp,
                    color = Palette.Muted,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
                )
            }
            item {
                Text("${s.periodLabel} 쓴 돈", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Sub, modifier = Modifier.padding(start = 4.dp))
            }
            items(s.rows, key = { it.card.id }) { r -> CardRowView(r) { editing = r.card } }
            if (s.noCard > 0) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text("카드 안 고른 지출", fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                        Text(won(s.noCard), fontSize = 13.sp, color = Palette.Muted)
                    }
                }
            }
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Palette.ChartOther, RoundedCornerShape(16.dp))
                        .clickable { editing = PayCard(id = 0, name = "") },
                    contentAlignment = Alignment.Center,
                ) { Text("+ 카드 추가", fontSize = 15.sp, color = Palette.Sub) }
            }
        }
    }

    editing?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = sheetState, containerColor = Palette.Card) {
            CardEditor(
                target = target,
                onSave = { vm.save(it); editing = null },
                onArchive = { vm.archive(target); editing = null },
            )
        }
    }
}

@Composable
private fun CardRowView(r: CardRow, onClick: () -> Unit) {
    val c = r.card
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryIcon("💳", size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                val sub = listOfNotNull(c.last4?.let { "끝자리 $it" }, c.issuer?.takeIf { it != c.name })
                if (sub.isNotEmpty()) Text(sub.joinToString(" · "), fontSize = 12.sp, color = Palette.Muted)
            }
            Text(won(r.spent), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (c.budget > 0 && r.spent > c.budget) Palette.Orange else Palette.Ink)
            Icon(AppIcons.Right, contentDescription = null, tint = Palette.ChartOther, modifier = Modifier.size(18.dp))
        }
        if (c.budget > 0) {
            val over = r.spent > c.budget
            val percent = (r.spent * 100 / c.budget).toInt()
            Spacer(Modifier.height(8.dp))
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
                if (over) "한도 ${won(c.budget)} · ${won(r.spent - c.budget)} 넘었어요" else "한도 ${won(c.budget)} 중 $percent% · ${won(c.budget - r.spent)} 남음",
                fontSize = 12.sp,
                color = if (over) Palette.Orange else Palette.Muted,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardEditor(target: PayCard, onSave: (PayCard) -> Unit, onArchive: () -> Unit) {
    var name by remember(target.id) { mutableStateOf(target.name) }
    var last4 by remember(target.id) { mutableStateOf(target.last4 ?: "") }
    var budgetText by remember(target.id) { mutableStateOf(target.budget.takeIf { it > 0 }?.toString() ?: "") }
    var confirmArchive by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
            .navigationBarsPadding()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (target.id == 0L) "새 카드" else "카드 수정", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("카드사 (누르면 이름이 채워져요)", fontSize = 12.sp, color = Palette.Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CARD_PRESETS.forEach { preset ->
                FilterChipSmall(preset, selected = name == preset) { name = preset }
            }
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(16) },
            label = { Text("이름 (예: 신한체크, 현대카드)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = last4,
            onValueChange = { v -> last4 = v.filter { it.isDigit() }.take(4) },
            label = { Text("카드 끝자리 4개 (선택)") },
            supportingText = { Text("결제 알림의 끝자리와 같으면 자동으로 이 카드로 저장돼요") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = budgetText,
            onValueChange = { v -> budgetText = v.filter { it.isDigit() }.take(10) },
            label = { Text("이 카드 한 달 사용한도 (선택)") },
            suffix = { Text("원") },
            supportingText = {
                val v = budgetText.toLongOrNull() ?: 0L
                Text(if (v > 0) won(v) + " · 홈·통계와 한도 알림에 쓰여요" else "비워 두면 정하지 않아요")
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (target.id != 0L) {
                OutlinedButton(onClick = { confirmArchive = true }, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text("지우기", color = Palette.Orange)
                }
            }
            Button(
                onClick = {
                    onSave(
                        target.copy(
                            name = name.trim(),
                            last4 = last4.takeIf { it.length == 4 },
                            budget = budgetText.toLongOrNull() ?: 0L,
                        )
                    )
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.weight(2f).height(52.dp),
            ) { Text(if (target.id == 0L) "추가하기" else "저장") }
        }
    }

    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            containerColor = Palette.Card,
            title = { Text("'${target.name}' 카드를 지울까요?") },
            text = { Text("이미 저장한 내역은 그대로 남고, 입력할 때 고르는 목록에서만 빠져요.") },
            confirmButton = { TextButton(onClick = { confirmArchive = false; onArchive() }) { Text("지우기", color = Palette.Orange) } },
            dismissButton = { TextButton(onClick = { confirmArchive = false }) { Text("취소") } },
        )
    }
}
