package com.gagyebu.app.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

    fun save(p: PendingPayment, categoryId: Long?) = viewModelScope.launch { repo.savePending(p, categoryId) }
    fun discard(p: PendingPayment) = viewModelScope.launch { repo.discardPending(p) }
    fun restore(p: PendingPayment) = viewModelScope.launch { repo.restorePending(p) }
    fun saveAll(choices: Map<Long, Long>) = viewModelScope.launch { repo.saveAllPending(choices) }
}

@Composable
fun InboxScreen(onGoHome: () -> Unit, vm: InboxViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var showDiscarded by remember { mutableStateOf(false) }
    val choices = remember { mutableStateMapOf<Long, Long>() }
    val lookup = remember(s.categories) { CategoryLookup(s.categories) }
    val transferPairs = remember(s.pending) { findSelfTransfers(s.pending) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("대기함") {
            if (!showDiscarded && s.pending.isNotEmpty()) {
                OutlinedButton(onClick = { vm.saveAll(choices.toMap()) }) { Text("전체 저장") }
            }
        }
        TwoWayToggle(
            left = "대기 ${s.pending.size}",
            right = "버린 알림 ${s.discarded.size}",
            leftSelected = !showDiscarded,
            onLeft = { showDiscarded = false },
            onRight = { showDiscarded = true },
            rightAccent = Palette.Ink,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!showDiscarded) {
                if (s.pending.isEmpty()) {
                    item {
                        WhiteCard {
                            Text("모두 정리했어요", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("새 결제 알림이 오면 여기에 쌓여요.", fontSize = 13.sp, color = Palette.Muted)
                            TextButton(onClick = onGoHome) { Text("홈으로") }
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
                        onSave = { vm.save(p, choices[p.id] ?: p.suggestedCategoryId); choices.remove(p.id) },
                        onDiscard = { vm.discard(p); choices.remove(p.id) },
                        transferPartner = transferPairs[p.id],
                        onDiscardBoth = { partner ->
                            vm.discard(p)
                            vm.discard(partner)
                            choices.remove(p.id)
                            choices.remove(partner.id)
                        },
                    )
                }
            } else {
                if (s.discarded.isEmpty()) {
                    item { WhiteCard { Text("버린 알림이 없어요", color = Palette.Muted) } }
                }
                items(s.discarded, key = { it.id }) { p ->
                    WhiteCard(padding = 16.dp) {
                        PaymentHeader(p)
                        TextButton(onClick = { vm.restore(p) }) { Text("대기함으로 되돌리기") }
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

@Composable
private fun PaymentHeader(p: PendingPayment) {
    val isCancel = p.txType == TxType.CANCEL.name
    val isIncome = p.txType == TxType.INCOME.name
    val source = listOfNotNull(p.issuer, p.sourceLabel).distinct().joinToString(" · ")
    Row {
        Text(source, fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(whenLabel(p.occurredAt), fontSize = 12.sp, color = Palette.Muted)
    }
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            p.merchant.ifBlank { "가맹점 확인 필요" },
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (p.merchant.isBlank()) Palette.Muted else Palette.Ink,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            when {
                isCancel -> "취소 " + won(p.amount)
                isIncome -> "+" + won(p.amount)
                else -> won(p.amount)
            },
            fontSize = 20.sp,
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
    transferPartner: PendingPayment? = null,
    onDiscardBoth: (PendingPayment) -> Unit = {},
) {
    val kind = if (p.txType == TxType.INCOME.name) Kind.INCOME else Kind.EXPENSE
    val current = chosen ?: p.suggestedCategoryId
    var picking by remember(p.id) { mutableStateOf(current == null) }
    val options = categories.filter { it.kind == kind && it.parentId == null && !it.archived }

    WhiteCard(padding = 16.dp) {
        PaymentHeader(p)
        if (transferPartner != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Palette.BlueSoft)
                    .padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "같은 금액의 입금·출금이 같이 들어왔어요. 내 계좌끼리 옮긴 돈이면 가계부에 넣지 않아도 돼요.",
                    fontSize = 12.sp,
                    color = Palette.Sub,
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                )
                TextButton(onClick = { onDiscardBoth(transferPartner) }) {
                    Text("둘 다 버리기", color = Palette.Blue, fontSize = 13.sp)
                }
            }
        }
        if (p.mergedCount > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "같은 결제 알림 ${p.mergedCount}건을 하나로 합쳤어요 (${p.mergedLabels.replace(",", "·")})",
                fontSize = 12.sp,
                color = Palette.Sub,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Palette.Chip)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        if (!picking && current != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${lookup.emoji(current)} ${lookup.label(current)}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.TealDark,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Palette.TealSoft)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (chosen == null) "지난번 분류대로 채웠어요" else "",
                    fontSize = 12.sp,
                    color = Palette.Muted,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { picking = true }) { Text("변경", color = Palette.Sub) }
            }
        } else {
            Text(
                if (current == null) "처음 보는 가맹점이에요. 카테고리를 골라주세요" else "카테고리를 골라주세요",
                fontSize = 12.sp,
                color = Palette.Muted,
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(options, key = { it.id }) { c ->
                    PickChip("${c.emoji} ${c.name}", selected = current == c.id, onClick = {
                        onChoose(c.id)
                        picking = false
                    })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onDiscard,
                modifier = Modifier.weight(1f).height(44.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text("버리기", color = Palette.Sub) }
            Button(
                onClick = onSave,
                modifier = Modifier.weight(2f).height(44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
            ) { Text(if (current == null) "미분류로 저장" else "저장") }
        }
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
