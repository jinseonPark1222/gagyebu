package com.gagyebu.app.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagyebu.app.core.Calculator
import com.gagyebu.app.core.TxType
import com.gagyebu.app.data.Category
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.LedgerItem
import com.gagyebu.app.data.PayCard
import com.gagyebu.app.data.Time
import com.gagyebu.app.repo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

data class EntryState(
    val loaded: Boolean = false,
    val editingId: Long? = null,
    val pendingId: Long? = null,
    val kind: String = Kind.EXPENSE,
    /** 승인 취소처럼 음수로 저장된 내역을 고칠 때 부호를 유지한다. */
    val negative: Boolean = false,
    val expr: String = "",
    val parentId: Long? = null,
    val subId: Long? = null,
    val merchant: String = "",
    val memo: String = "",
    val date: LocalDate = LocalDate.now(),
    val time: LocalTime = LocalTime.now().withSecond(0).withNano(0),
    val createdAt: Long? = null,
    val error: String? = null,
    /** 대기함의 결제를 고쳐서 저장하는 중이면 그 결제 id */
    val fromPendingId: Long? = null,
    /** 낸 카드 (지출만) */
    val cardId: Long? = null,
    /** 할부 개월 (1 = 일시불). 새로 넣는 지출만 */
    val months: Int = 1,
)

class EntryViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = app.repo
    private val id: Long = handle.get<Long>("id") ?: -1L
    private val pendingArg: Long = handle.get<Long>("pendingId") ?: -1L
    /** 홈 달력에서 '+ 입력'으로 들어오면 그 날짜 */
    private val dateArg: LocalDate? = handle.get<String>("date")
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** + 버튼으로 새로 입력하는지 (저장된 내역이나 대기함 결제를 연 게 아닌지) */
    val isNew: Boolean = id <= 0 && pendingArg <= 0

    private val _state = MutableStateFlow(EntryState(loaded = isNew, date = dateArg ?: LocalDate.now()))
    val state: StateFlow<EntryState> = _state

    val categories: StateFlow<List<Category>> =
        repo.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cards: StateFlow<List<PayCard>> = repo.prefs.cards

    init {
        if (pendingArg > 0) viewModelScope.launch {
            val p = repo.getPending(pendingArg)
            if (p == null) {
                _state.update { it.copy(loaded = true) }
                return@launch
            }
            val cat = p.suggestedCategoryId?.let { repo.getCategory(it) }
            val t = Time.toLocal(p.occurredAt)
            val card = runCatching { repo.cardFor(p) }.getOrNull()
            _state.value = EntryState(
                cardId = card,
                loaded = true,
                kind = if (p.txType == TxType.INCOME.name) Kind.INCOME else Kind.EXPENSE,
                negative = p.txType == TxType.CANCEL.name,
                expr = p.amount.toString(),
                parentId = cat?.parentId ?: cat?.id,
                subId = if (cat?.parentId != null) cat.id else null,
                merchant = p.merchant,
                memo = if (p.txType == TxType.CANCEL.name) "승인 취소" else "",
                date = t.toLocalDate(),
                time = t.toLocalTime().withSecond(0).withNano(0),
                fromPendingId = p.id,
                months = if (p.txType == TxType.EXPENSE.name) com.gagyebu.app.core.Installments.monthsIn(p.rawText) else 1,
            )
        }
        if (id > 0) viewModelScope.launch {
            val item = repo.getItem(id)
            if (item == null) {
                _state.update { it.copy(loaded = true) }
                return@launch
            }
            val cat = item.categoryId?.let { repo.getCategory(it) }
            val t = Time.toLocal(item.occurredAt)
            _state.value = EntryState(
                loaded = true,
                editingId = item.id,
                pendingId = item.pendingId,
                kind = item.kind,
                negative = item.amount < 0,
                expr = abs(item.amount).toString(),
                parentId = cat?.parentId ?: cat?.id,
                subId = if (cat?.parentId != null) cat.id else null,
                merchant = item.merchant,
                memo = item.memo,
                date = t.toLocalDate(),
                time = t.toLocalTime(),
                createdAt = item.createdAt,
                cardId = item.cardId,
            )
        }
    }

    fun press(key: String) = _state.update { it.copy(expr = Calculator.press(it.expr, key), error = null) }
    fun setKind(kind: String) = _state.update { if (it.kind == kind) it else it.copy(kind = kind, parentId = null, subId = null) }
    fun pickParent(id: Long) = _state.update { it.copy(parentId = id, subId = null) }
    fun pickSub(id: Long) = _state.update { it.copy(subId = if (it.subId == id) null else id) }
    fun pickCard(id: Long?) = _state.update { it.copy(cardId = id) }
    fun setMonths(n: Int) = _state.update { it.copy(months = n) }
    fun setMerchant(v: String) = _state.update { it.copy(merchant = v) }
    fun setMemo(v: String) = _state.update { it.copy(memo = v) }
    fun setDate(d: LocalDate) = _state.update { it.copy(date = d) }
    fun setTime(t: LocalTime) = _state.update { it.copy(time = t) }

    fun save(onDone: () -> Unit) {
        val st = _state.value
        val amount = maxOf(0L, Calculator.evaluate(st.expr))
        if (amount == 0L) {
            _state.update { it.copy(error = "금액을 입력해 주세요") }
            return
        }
        val categoryId = st.subId ?: st.parentId
        viewModelScope.launch {
            val item = LedgerItem(
                id = st.editingId ?: 0L,
                kind = st.kind,
                amount = if (st.negative) -amount else amount,
                categoryId = categoryId,
                merchant = st.merchant.trim(),
                memo = st.memo.trim(),
                occurredAt = Time.toMillis(LocalDateTime.of(st.date, st.time)),
                pendingId = st.pendingId,
                createdAt = st.createdAt ?: System.currentTimeMillis(),
                cardId = if (st.kind == Kind.EXPENSE) st.cardId else null,
            )
            val fromPending = st.fromPendingId
            // 할부: 새로 넣는 지출이고 2개월 이상이면 매달 나눠 넣는다
            val months = if (st.editingId == null && st.kind == Kind.EXPENSE && !st.negative) st.months else 1
            if (fromPending != null) {
                repo.savePendingAs(fromPending, item, months)
            } else if (months >= 2) {
                repo.insertSplit(item, months)
                if (categoryId != null && item.merchant.isNotBlank()) repo.rememberMerchant(item.merchant, categoryId)
            } else {
                repo.upsertItem(item)
                if (categoryId != null && item.merchant.isNotBlank()) repo.rememberMerchant(item.merchant, categoryId)
            }
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val st = _state.value
        val target = st.editingId ?: return
        viewModelScope.launch {
            val undo = repo.deleteItem(target)
            val name = st.merchant.ifBlank { "내역" }
            repo.offerUndo("$name 내역을 지웠어요", undo)
            onDone()
        }
    }
}

private fun prettyExpr(expr: String): String =
    Regex("""\d+""").replace(expr) { num(it.value.toLong()) }
        .replace("*", " × ")
        .replace("/", " ÷ ")
        .replace("+", " + ")
        .replace("-", " − ")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryScreen(
    onClose: () -> Unit,
    onEditCategories: () -> Unit,
    onEditCards: () -> Unit,
    vm: EntryViewModel = viewModel(),
) {
    val st by vm.state.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val allCards by vm.cards.collectAsStateWithLifecycle()
    // 지운 카드는 고르는 목록에서 빼되, 이 내역에 이미 붙은 카드는 보여준다
    val cards = allCards.filter { !it.archived || it.id == st.cardId }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // 계산기는 금액을 눌렀을 때만 띄운다. 처음에는 화면 전체가 보이게.
    var keypadOpen by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    fun openKeypad() {
        focusManager.clearFocus()
        keypadOpen = true
    }
    BackHandler(enabled = keypadOpen) { keypadOpen = false }

    val parents = cats.filter { it.kind == st.kind && it.parentId == null && !it.archived }
    val subs = st.parentId?.let { pid -> cats.filter { it.parentId == pid && !it.archived } }.orEmpty()
    val result = maxOf(0L, Calculator.evaluate(st.expr))
    val isIncome = st.kind == Kind.INCOME

    // 사용처·메모를 쓰느라 키보드가 올라와 있으면 화면을 키보드 위로 줄이고 큰 금액·아래 저장 버튼을 줄인다
    // (위쪽 '저장' 버튼은 그대로 있다)
    val typing = WindowInsets.isImeVisible

    Column(Modifier.fillMaxSize().imePadding()) {
        // 상단 줄
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(AppIcons.Left, contentDescription = "뒤로", tint = Palette.Sub) }
            Text(
                when {
                    st.fromPendingId != null -> "결제 고쳐서 저장"
                    st.editingId != null -> "내역 수정"
                    else -> "내역 입력"
                },
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            if (st.editingId != null) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(AppIcons.Trash, contentDescription = "삭제", tint = Palette.Sub)
                }
            }
            TextButton(onClick = { vm.save(onClose) }) {
                Text("저장", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Palette.Teal)
            }
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TwoWayToggle(
                left = "지출 −",
                right = "수입 +",
                leftSelected = !isIncome,
                onLeft = { vm.setKind(Kind.EXPENSE) },
                onRight = { vm.setKind(Kind.INCOME) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (keypadOpen) Palette.TealSoft.copy(alpha = 0.5f) else Color.Transparent)
                    .clickable { openKeypad() }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    if (Calculator.hasOperator(st.expr)) prettyExpr(st.expr) else " ",
                    fontSize = 15.sp,
                    color = Palette.Muted,
                )
                Text(
                    (if (isIncome) "+" else if (st.negative) "취소 " else "") + won(result),
                    fontSize = if (typing) 26.sp else 38.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isIncome) Palette.Blue else Palette.Ink,
                )
                if (!keypadOpen && !typing) {
                    Text(
                        if (result == 0L) "여기를 눌러 금액을 입력해요" else "금액을 누르면 계산기가 열려요",
                        fontSize = 12.sp,
                        color = if (result == 0L) Palette.Teal else Palette.Muted,
                        fontWeight = if (result == 0L) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
                st.error?.let { Text(it, fontSize = 13.sp, color = Palette.Orange) }
            }

            // 카드 먼저 고르고 카테고리 고르기 (지출만)
            if (!isIncome) {
                Text("카드", fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.padding(horizontal = 20.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                ) {
                    item { PickChip("선택 안 함", selected = st.cardId == null, onClick = { vm.pickCard(null) }) }
                    items(cards, key = { "card${it.id}" }) { c ->
                        PickChip("💳 ${c.name}", selected = st.cardId == c.id, onClick = { vm.pickCard(c.id) })
                    }
                    item {
                        Box(
                            Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .border(1.dp, Palette.ChartOther, RoundedCornerShape(50))
                                .clickable(onClick = onEditCards)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("+ 카드", fontSize = 14.sp, color = Palette.Sub) }
                    }
                }
                // 할부 (새로 넣는 지출만)
                if (st.editingId == null && !st.negative) {
                    Text("할부", fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.padding(horizontal = 20.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    ) {
                        items(listOf(1, 2, 3, 4, 5, 6, 10, 12, 24), key = { "m$it" }) { n ->
                            PickChip(if (n == 1) "일시불" else "${n}개월", selected = st.months == n, onClick = { vm.setMonths(n) })
                        }
                    }
                    if (st.months >= 2) {
                        val total = maxOf(0L, Calculator.evaluate(st.expr))
                        Text(
                            if (total > 0) "매달 ${won(com.gagyebu.app.core.Installments.monthly(total, st.months))}씩 ${st.months}달에 나눠 넣어요 (메모에 '할부 1/${st.months}')"
                            else "금액을 넣으면 매달 나눠 넣을 금액이 보여요",
                            fontSize = 12.sp,
                            color = Palette.TealDark,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }
                }
                Text("카테고리", fontSize = 12.sp, color = Palette.Muted, modifier = Modifier.padding(horizontal = 20.dp))
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            ) {
                items(parents, key = { it.id }) { c ->
                    PickChip("${c.emoji} ${c.name}", selected = st.parentId == c.id, onClick = { vm.pickParent(c.id) })
                }
                item {
                    Box(
                        Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, Palette.ChartOther, RoundedCornerShape(50))
                            .clickable(onClick = onEditCategories)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("+ 추가", fontSize = 14.sp, color = Palette.Sub) }
                }
            }

            if (subs.isNotEmpty()) {
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("소분류 (선택)", fontSize = 12.sp, color = Palette.Muted)
                    subs.forEach { c ->
                        val on = st.subId == c.id
                        Text(
                            c.name,
                            fontSize = 13.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) Color.White else Palette.Sub,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (on) Palette.Teal else Palette.Track)
                                .clickable { vm.pickSub(c.id) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("날짜", fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                    val dow = st.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)
                    Text(
                        "${st.date.monthValue}월 ${st.date.dayOfMonth}일 ($dow)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showDate = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                    Text(
                        "%02d:%02d".format(st.time.hour, st.time.minute),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Palette.Bg)
                            .clickable { showTime = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = st.merchant,
                    onValueChange = vm::setMerchant,
                    label = { Text(if (isIncome) "받은 곳" else "사용처") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) keypadOpen = false },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = st.memo,
                    onValueChange = vm::setMemo,
                    label = { Text("메모 (선택)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) keypadOpen = false },
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        if (keypadOpen) {
            // '완료'는 계산기만 닫는다. 카테고리·메모를 고른 뒤 저장한다.
            Keypad(onKey = vm::press, onDone = { keypadOpen = false })
        } else if (!typing) {
            Button(
                onClick = { vm.save(onClose) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
            ) { Text("저장", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
    }

    if (showDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = st.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        vm.setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    showDate = false
                }) { Text("확인") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("취소") } },
        ) { DatePicker(state = pickerState) }
    }

    if (showTime) {
        val timeState = rememberTimePickerState(initialHour = st.time.hour, initialMinute = st.time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text("시간") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    vm.setTime(LocalTime.of(timeState.hour, timeState.minute))
                    showTime = false
                }) { Text("확인") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("취소") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("이 내역을 지울까요?") },
            text = { Text("지운 뒤 5초 동안 화면 아래 '되돌리기'로 살릴 수 있어요.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(onClose) }) { Text("지우기", color = Palette.Orange) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
        )
    }
}

private enum class KeyStyle { NUM, OP, FN, MAIN }

private data class KeyDef(val label: String, val key: String, val style: KeyStyle, val description: String? = null)

private val KEYS = listOf(
    KeyDef("C", "C", KeyStyle.FN, "모두 지우기"), KeyDef("÷", "/", KeyStyle.OP, "나누기"),
    KeyDef("×", "*", KeyStyle.OP, "곱하기"), KeyDef("⌫", "back", KeyStyle.FN, "한 글자 지우기"),
    KeyDef("7", "7", KeyStyle.NUM), KeyDef("8", "8", KeyStyle.NUM), KeyDef("9", "9", KeyStyle.NUM),
    KeyDef("−", "-", KeyStyle.OP, "빼기"),
    KeyDef("4", "4", KeyStyle.NUM), KeyDef("5", "5", KeyStyle.NUM), KeyDef("6", "6", KeyStyle.NUM),
    KeyDef("+", "+", KeyStyle.OP, "더하기"),
    KeyDef("1", "1", KeyStyle.NUM), KeyDef("2", "2", KeyStyle.NUM), KeyDef("3", "3", KeyStyle.NUM),
    KeyDef("=", "=", KeyStyle.OP, "계산"),
    KeyDef("00", "00", KeyStyle.NUM), KeyDef("0", "0", KeyStyle.NUM), KeyDef("000", "000", KeyStyle.NUM),
    KeyDef("완료", "done", KeyStyle.MAIN),
)

@Composable
private fun Keypad(onKey: (String) -> Unit, onDone: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(Palette.Card)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KEYS.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    val (bg, fg) = when (k.style) {
                        KeyStyle.NUM -> Palette.Bg to Palette.Ink
                        KeyStyle.OP -> Palette.TealSoft to Palette.TealDark
                        KeyStyle.FN -> Palette.Track to Palette.Sub
                        KeyStyle.MAIN -> Palette.Teal to Color.White
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .clickable { if (k.style == KeyStyle.MAIN) onDone() else onKey(k.key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            k.label,
                            color = fg,
                            fontSize = when (k.style) {
                                KeyStyle.MAIN -> 16.sp
                                KeyStyle.FN -> 18.sp
                                else -> 22.sp
                            },
                            fontWeight = if (k.style == KeyStyle.NUM) FontWeight.Medium else FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
