package com.gagyebu.app.ui

import android.app.Application
import android.widget.Toast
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.gagyebu.app.core.DuplicateChecker
import com.gagyebu.app.core.TxType
import com.gagyebu.app.data.Category
import com.gagyebu.app.data.DISCARD_KEEP_DAYS
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.PendingPayment
import com.gagyebu.app.data.Time
import com.gagyebu.app.repo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class InboxState(
    val pending: List<PendingPayment> = emptyList(),
    val discarded: List<PendingPayment> = emptyList(),
    val categories: List<Category> = emptyList(),
)

class InboxViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo

    val state: StateFlow<InboxState> = combine(repo.pendingList, repo.discardedList, repo.categories) { p, d, c ->
        InboxState(p, d, c)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxState())

    // 저장·버리기 뒤 5초 동안 '되돌리기'를 띄운다 (실수로 누른 경우)
    fun save(p: PendingPayment, categoryId: Long?, label: String, split: Boolean = true) = viewModelScope.launch {
        val undo = repo.savePending(p, categoryId, split)
        repo.offerUndo("${p.merchant.ifBlank { "결제" }}${if (categoryId != null) " → $label" else ""} 저장했어요", undo)
    }

    fun discard(p: PendingPayment) = viewModelScope.launch {
        val undo = repo.discardPending(p)
        repo.offerUndo("${p.merchant.ifBlank { "결제" }} 알림을 버렸어요", undo)
    }

    fun discardBoth(a: PendingPayment, b: PendingPayment) = viewModelScope.launch {
        val u1 = repo.discardPending(a)
        val u2 = repo.discardPending(b)
        repo.offerUndo("내 계좌 이체 2건을 버렸어요") { u2(); u1() }
    }

    fun restore(p: PendingPayment) = viewModelScope.launch { repo.restorePending(p) }
    fun emptyDiscarded() = viewModelScope.launch { repo.emptyDiscarded() }

    fun saveAll(choices: Map<Long, Long>, skip: Set<Long>, noSplit: Set<Long> = emptySet()) = viewModelScope.launch {
        val (n, undo) = repo.saveAllPending(choices, skip, noSplit)
        if (n > 0) repo.offerUndo("${n}건 저장했어요", undo)
    }
}

@Composable
fun InboxScreen(onGoHome: () -> Unit, onEditPending: (Long) -> Unit, vm: InboxViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var showDiscarded by remember { mutableStateOf(false) }
    val choices = remember { mutableStateMapOf<Long, Long>() }
    // 버린 알림 비우기 확인 창
    var confirmEmpty by remember { mutableStateOf(false) }
    if (confirmEmpty) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("버린 알림 ${s.discarded.size}개를 지울까요?") },
            text = { Text("지운 알림은 되돌릴 수 없어요. 이미 저장한 가계부 내역에는 영향이 없어요.", fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { vm.emptyDiscarded(); confirmEmpty = false }) { Text("모두 지우기", color = Palette.Orange) }
            },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("취소") } },
        )
    }
    // 할부 결제를 '한 번에' 넣기로 고른 결제
    val noSplit = remember { mutableStateMapOf<Long, Boolean>() }
    val lookup = remember(s.categories) { CategoryLookup(s.categories) }
    val transferPairs = remember(s.pending) { findSelfTransfers(s.pending) }
    // '분류된 것 저장'으로 저장될 건수: 카테고리가 정해졌고 내 계좌 이체가 아닌 것
    val readyCount = s.pending.count { (choices[it.id] ?: it.suggestedCategoryId) != null && it.id !in transferPairs }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("대기함") {
            if (!showDiscarded && readyCount > 0) {
                TextButton(onClick = {
                    vm.saveAll(choices.toMap(), transferPairs.keys, noSplit.keys.toSet())
                    noSplit.clear()
                    choices.clear()
                }) { Text("분류된 ${readyCount}건 저장", color = Palette.Teal, fontWeight = FontWeight.SemiBold) }
            }
        }
        SmallSegment(
            options = listOf("대기 ${s.pending.size}", "버린 알림 ${s.discarded.size}"),
            selected = if (showDiscarded) 1 else 0,
            onSelect = { showDiscarded = it == 1 },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!showDiscarded) {
                if (s.pending.isEmpty()) {
                    item {
                        WhiteCard {
                            Text("모두 정리했어요", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("새 결제 알림이 오면 여기에 쌓여요.", fontSize = 13.sp, color = Palette.Muted)
                            TextButton(onClick = onGoHome) { Text("홈으로", color = Palette.Teal) }
                        }
                    }
                }
                items(s.pending, key = { it.id }) { p ->
                    PendingCard(
                        p = p,
                        lookup = lookup,
                        categories = s.categories,
                        chosen = choices[p.id],
                        onChoose = { choices[p.id] = it },
                        onSave = {
                            val cat = choices[p.id] ?: p.suggestedCategoryId
                            vm.save(p, cat, lookup.label(cat), split = noSplit[p.id] != true)
                            choices.remove(p.id)
                            noSplit.remove(p.id)
                        },
                        split = noSplit[p.id] != true,
                        onSplit = { if (it) noSplit.remove(p.id) else noSplit[p.id] = true },
                        onDiscard = { vm.discard(p); choices.remove(p.id) },
                        onEdit = { onEditPending(p.id) },
                        transferPartner = transferPairs[p.id],
                        onDiscardBoth = { partner ->
                            vm.discardBoth(p, partner)
                            choices.remove(p.id)
                            choices.remove(partner.id)
                        },
                    )
                }
            } else {
                if (s.discarded.isEmpty()) {
                    item { WhiteCard { Text("버린 알림이 없어요", color = Palette.Muted, fontSize = 14.sp) } }
                } else {
                    item(key = "discard-head") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "버린 지 ${DISCARD_KEEP_DAYS}일 지나면 저절로 지워져요",
                                fontSize = 12.sp,
                                color = Palette.Muted,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { confirmEmpty = true }) { Text("버린 알림 비우기", color = Palette.Orange) }
                        }
                    }
                }
                items(s.discarded, key = { it.id }) { p ->
                    WhiteCard(padding = 16.dp) {
                        PaymentLine(p, emoji = "🗑️")
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val since = (System.currentTimeMillis() - (p.discardedAt ?: p.receivedAt)) / 86_400_000L
                            val left = (DISCARD_KEEP_DAYS - since).coerceAtLeast(0L)
                            Text(
                                if (left <= 1) "곧 삭제" else "${left}일 뒤 삭제",
                                fontSize = 12.sp,
                                color = Palette.Muted,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { vm.restore(p) }) { Text("대기함으로 되돌리기", color = Palette.Teal) }
                        }
                    }
                }
            }
        }
    }
}

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

private fun whenLabel(millis: Long): String {
    val t = Time.toLocal(millis)
    val today = LocalDate.now()
    val day = when (t.toLocalDate()) {
        today -> "오늘"
        today.minusDays(1) -> "어제"
        else -> "${t.monthValue}/${t.dayOfMonth}"
    }
    return "$day ${t.format(timeFmt)}"
}

/** 결제 한 줄: 아이콘 · 가게(출처·시간) · 금액 */
@Composable
private fun PaymentLine(p: PendingPayment, emoji: String) {
    val isCancel = p.txType == TxType.CANCEL.name
    val isIncome = p.txType == TxType.INCOME.name
    val source = listOfNotNull(p.issuer, p.sourceLabel).distinct().joinToString(" · ")
    Row(verticalAlignment = Alignment.CenterVertically) {
        CategoryIcon(emoji, size = 40.dp, background = if (isIncome || isCancel) Palette.BlueSoft else Palette.Chip)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                p.merchant.ifBlank { "가게 이름 확인 필요" },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (p.merchant.isBlank()) Palette.Muted else Palette.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$source · ${whenLabel(p.occurredAt)}",
                fontSize = 12.sp,
                color = Palette.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                isCancel -> "취소 " + won(p.amount)
                isIncome -> "+" + won(p.amount)
                else -> won(p.amount)
            },
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = if (isCancel || isIncome) Palette.Blue else Palette.Ink,
        )
    }
}

@Composable
private fun PendingCard(
    p: PendingPayment,
    lookup: CategoryLookup,
    categories: List<Category>,
    chosen: Long?,
    onChoose: (Long) -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onEdit: () -> Unit,
    transferPartner: PendingPayment? = null,
    onDiscardBoth: (PendingPayment) -> Unit = {},
    split: Boolean = true,
    onSplit: (Boolean) -> Unit = {},
) {
    val months = remember(p.id) {
        if (p.txType == TxType.EXPENSE.name) com.gagyebu.app.core.Installments.monthsIn(p.rawText) else 1
    }
    val kind = if (p.txType == TxType.INCOME.name) Kind.INCOME else Kind.EXPENSE
    val current = chosen ?: p.suggestedCategoryId
    val currentTop = lookup.top(current)
    val parents = categories.filter { it.kind == kind && it.parentId == null && !it.archived }
    val subs = currentTop?.let { top -> categories.filter { it.parentId == top.id && !it.archived } }.orEmpty()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = parents.indexOfFirst { it.id == currentTop?.id }.coerceAtLeast(0)
    )

    WhiteCard(padding = 16.dp) {
        PaymentLine(p, emoji = if (current != null) lookup.emoji(current) else if (kind == Kind.INCOME) "💰" else "💳")

        if (transferPartner != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.BlueSoft).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("내 계좌끼리 옮긴 돈 같아요", fontSize = 13.sp, color = Palette.Sub, modifier = Modifier.weight(1f))
                TextButton(onClick = { onDiscardBoth(transferPartner) }) {
                    Text("둘 다 버리기", color = Palette.Blue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        } else if (p.mergedCount > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "같은 결제 알림 ${p.mergedCount}건을 합쳤어요 (${p.mergedLabels.replace(",", "·")})",
                fontSize = 12.sp,
                color = Palette.Muted,
            )
        }

        if (months >= 2) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Chip).padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text("💳 ${months}개월 할부 결제예요", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallPick("매달 ${won(com.gagyebu.app.core.Installments.monthly(p.amount, months))} × $months", selected = split) { onSplit(true) }
                    SmallPick("한 번에 ${won(p.amount)}", selected = !split) { onSplit(false) }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(parents, key = { it.id }) { c ->
                SmallPick("${c.emoji} ${c.name}", selected = currentTop?.id == c.id) { onChoose(c.id) }
            }
        }
        if (subs.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(subs, key = { it.id }) { c ->
                    SmallPick(c.name, selected = current == c.id, light = true) {
                        // 같은 소분류를 다시 누르면 대분류만 고른 상태로 돌아간다
                        onChoose(if (current == c.id) c.parentId ?: c.id else c.id)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDiscard) { Text("버리기", color = Palette.Muted) }
            TextButton(onClick = onEdit) { Text("고쳐서 저장", color = Palette.Sub) }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onSave,
                modifier = Modifier.height(40.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) { Text(if (current == null) "미분류로 저장" else "저장", fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** 대기함 카드 안의 작은 카테고리 칩 */
@Composable
fun SmallPick(label: String, selected: Boolean, light: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .height(if (light) 30.dp else 34.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Palette.TealSoft else if (light) Palette.Bg else Palette.Card)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Palette.Teal else if (light) Color.Transparent else Palette.Line,
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = if (light) 12.sp else 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Palette.TealDark else Palette.Sub,
            maxLines = 1,
        )
    }
}

/**
 * 내 계좌끼리 옮긴 돈 찾기: 같은 금액의 입금과 출금이 몇 분 안에 함께 들어온 경우.
 * 돌려주는 값: 결제 id -> 짝이 되는 결제
 */
private fun findSelfTransfers(pending: List<PendingPayment>): Map<Long, PendingPayment> {
    val window = DuplicateChecker.WINDOW_MINUTES * 60_000
    val result = mutableMapOf<Long, PendingPayment>()
    val incomes = pending.filter { it.txType == TxType.INCOME.name }
    val expenses = pending.filter { it.txType == TxType.EXPENSE.name }
    for (inc in incomes) {
        val out = expenses.firstOrNull {
            it.amount == inc.amount && it.id !in result && kotlin.math.abs(it.occurredAt - inc.occurredAt) <= window
        } ?: continue
        result[inc.id] = out
        result[out.id] = inc
    }
    return result
}
