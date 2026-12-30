package com.gagyebu.app.ui

import android.app.Application
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.saveable.rememberSaveable
import com.gagyebu.app.appLock
import com.gagyebu.app.drive
import com.gagyebu.app.BuildConfig
import com.gagyebu.app.core.PaymentParser
import com.gagyebu.app.data.Category
import com.gagyebu.app.data.Kind
import com.gagyebu.app.data.SourceApp
import com.gagyebu.app.notify.BudgetAlerter
import com.gagyebu.app.notify.PaymentListenerService
import com.gagyebu.app.core.Periods
import com.gagyebu.app.repo
import com.gagyebu.app.widget.BudgetWidget
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// ======================= 더보기 =======================

@Composable
fun MoreScreen(
    onCategories: () -> Unit,
    onSources: () -> Unit,
    onParserTest: () -> Unit,
    onFixed: () -> Unit,
    onSavings: () -> Unit,
    onCards: () -> Unit,
    onPatchNotes: () -> Unit,
) {
    val context = LocalContext.current
    val repo = context.repo
    val scope = rememberCoroutineScope()
    val budget by repo.prefs.budget.collectAsStateWithLifecycle()
    val startDay by repo.prefs.monthStartDay.collectAsStateWithLifecycle()
    val fixedItems by repo.prefs.fixedItems.collectAsStateWithLifecycle()
    val goals by repo.prefs.savingsGoals.collectAsStateWithLifecycle()
    var showStartDay by remember { mutableStateOf(false) }
    // 되돌리기 전에 확인받을 백업 내용
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                val json = repo.exportBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("파일을 열 수 없어요")
                }
            }.isSuccess
            toast(if (ok) "백업 파일을 만들었어요" else "백업 파일을 만들지 못했어요")
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val ok = runCatching {
                val csv = repo.exportCsv()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                        ?: error("파일을 열 수 없어요")
                }
            }.isSuccess
            toast(if (ok) "엑셀용 파일을 만들었어요" else "파일을 만들지 못했어요")
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }
            }.getOrNull()
            if (text != null && text.contains("\"gagyebu\"")) pendingRestore = text
            else toast("가계부 백업 파일이 아니에요")
        }
    }
    val inboxNotifyOn by repo.prefs.inboxNotify.collectAsStateWithLifecycle()
    val alertOn by repo.prefs.alertEnabled.collectAsStateWithLifecycle()
    val threshold by repo.prefs.alertThreshold.collectAsStateWithLifecycle()
    var sliderValue by remember(threshold) { mutableIntStateOf(threshold) }
    var listenerOn by remember { mutableStateOf(PaymentListenerService.isEnabled(context)) }
    var canNotify by remember { mutableStateOf(BudgetAlerter.canNotify(context)) }
    var showBudget by remember { mutableStateOf(false) }
    val askNotify = rememberNotificationPermissionRequest(onResult = { canNotify = it })
    LifecycleResumeEffect(Unit) {
        listenerOn = PaymentListenerService.isEnabled(context)
        val nowCan = BudgetAlerter.canNotify(context)
        if (nowCan && !canNotify) repo.requestBudgetCheck()
        canNotify = nowCan
        onPauseOrDispose { }
    }

    // 더보기 안의 하위 화면: null(목록) / notify / display / lock / backup  (0.8.0)
    // 탭을 옮겼다 오면 목록부터 (remember라서 화면을 떠나면 닫힌다)
    var page by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = page != null) { page = null }
    val lockOn by context.appLock.enabled.collectAsStateWithLifecycle()
    val lockType by context.appLock.type.collectAsStateWithLifecycle()
    val driveState by context.drive.state.collectAsStateWithLifecycle()
    val driveEmail = driveState.email.takeIf { driveState.connected }
    val themeMode by repo.prefs.theme.collectAsStateWithLifecycle()
    val reportOn by repo.prefs.monthlyReportOn.collectAsStateWithLifecycle()
    val cards by repo.prefs.cards.collectAsStateWithLifecycle()

    when (page) {
        "notify" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            BackTitle("알림", onBack = { page = null })
        if ((alertOn || inboxNotifyOn) && !canNotify) {
            Text(
                "휴대폰 알림이 꺼져 있어서 알림을 띄울 수 없어요. 눌러서 켜기",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Palette.Orange,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Palette.OrangeSoft)
                    .clickable {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    .padding(12.dp),
            )
        }
        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("새 결제 알림", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("대기함에 결제가 들어오면 폰 알림으로 알려줘요", fontSize = 12.sp, color = Palette.Muted)
                }
                Switch(
                    checked = inboxNotifyOn,
                    onCheckedChange = { on ->
                        repo.prefs.setInboxNotify(on)
                        if (on) askNotify()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        MonthlyReportCard(askNotify)
        Spacer(Modifier.height(12.dp))
        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("예산 알림", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("목표 금액에 가까워지면 폰 알림으로 알려줘요", fontSize = 12.sp, color = Palette.Muted)
                }
                Switch(
                    checked = alertOn,
                    onCheckedChange = { on ->
                        repo.setAlertEnabled(on)
                        if (on) askNotify()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
                )
            }
            if (alertOn) {
                Spacer(Modifier.height(16.dp))
                Text("예산의 ${sliderValue}%를 쓰면 알려드려요", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = sliderValue.toFloat(),
                    onValueChange = { sliderValue = ((it / 5f).roundToInt() * 5).coerceIn(50, 100) },
                    onValueChangeFinished = { repo.setAlertThreshold(sliderValue) },
                    valueRange = 50f..100f,
                    steps = 9,
                    colors = SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal),
                )
                Row {
                    Text("50%", fontSize = 11.sp, color = Palette.Muted, modifier = Modifier.weight(1f))
                    Text("100%", fontSize = 11.sp, color = Palette.Muted)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "예산을 넘으면 한 번 더 알려드려요. 알림은 단계마다 한 달에 한 번만 와요.",
                    fontSize = 12.sp,
                    color = Palette.Muted,
                )
                if (budget <= 0) {
                    Spacer(Modifier.height(8.dp))
                    Text("먼저 위에서 한 달 예산을 정해 주세요.", fontSize = 13.sp, color = Palette.Orange)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
            SectionLabel("결제 알림 읽기")
        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 4.dp) {
            MenuRow("알림 접근", if (listenerOn) "허용됨" else "꺼짐", valueColor = if (listenerOn) Palette.Teal else Palette.Orange) {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            MenuRow("알림 읽을 앱", "앱별로 끄기", onClick = onSources)
            MenuRow("알림 인식 테스트", "문구 붙여넣어 확인", onClick = onParserTest)
        }
        Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(24.dp))
        }
        "display" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            BackTitle("화면", onBack = { page = null })
            DisplaySettingsCard(budget)
            Spacer(Modifier.height(24.dp))
        }
        "lock" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            BackTitle("앱 잠금", onBack = { page = null })
            AppLockSettings()
            Spacer(Modifier.height(24.dp))
        }
        "backup" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            BackTitle("백업·내보내기", onBack = { page = null })
            GoogleBackupCard()
            Spacer(Modifier.height(12.dp))
            SectionLabel("파일로 직접")
        WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 4.dp) {
            MenuRow("백업 파일 만들기", "파일로 직접 보관") { backupLauncher.launch("가계부_백업_$stamp.json") }
            MenuRow("백업에서 되돌리기", "파일 고르기") { restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
            MenuRow("엑셀로 내보내기", "CSV 파일") { csvLauncher.launch("가계부_$stamp.csv") }
        }
        Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(24.dp))
        }
        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ScreenTitle("더보기")
            SectionLabel("가계부")
            WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 4.dp) {
                IconMenuRow("💰", "한 달 예산", if (budget > 0) won(budget) else "정하지 않음") { showBudget = true }
                IconMenuRow("📅", "한 달 시작일", if (startDay == 1) "매달 1일" else "매달 ${startDay}일") { showStartDay = true }
                IconMenuRow("📌", "고정 지출·수입", if (fixedItems.isEmpty()) "월세·구독료" else "${fixedItems.count { it.active }}개", onClick = onFixed)
                IconMenuRow("🐷", "저축", if (goals.isEmpty()) "모은 돈 보기" else "목표 ${goals.size}개", onClick = onSavings)
                IconMenuRow("🏷️", "카테고리", "이모지·소분류·예산", onClick = onCategories)
                IconMenuRow("💳", "카드", cards.count { !it.archived }.let { if (it > 0) "${it}장" else "카드별 지출·한도" }, onClick = onCards)
            }
            SectionLabel("설정")
            WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 4.dp) {
                val onCount = listOf(inboxNotifyOn, alertOn, reportOn).count { it }
                IconMenuRow(
                    "🔔", "알림",
                    if (!listenerOn) "결제 알림 읽기 꺼짐" else if ((alertOn || inboxNotifyOn) && !canNotify) "폰 알림 꺼짐" else "${onCount}개 켜짐",
                    valueColor = if (!listenerOn || ((alertOn || inboxNotifyOn) && !canNotify)) Palette.Orange else Palette.Muted,
                ) { page = "notify" }
                IconMenuRow("🎨", "화면", when (themeMode) { "dark" -> "어둡게"; "light" -> "밝게"; else -> if (Palette.dark) "어둡게" else "밝게" } + " · 달력·위젯") { page = "display" }
                IconMenuRow(
                    "🔒", "앱 잠금",
                    if (!lockOn) "꺼짐" else if (lockType == com.gagyebu.app.security.AppLock.TYPE_PATTERN) "패턴" else "PIN",
                    valueColor = if (lockOn) Palette.Teal else Palette.Muted,
                ) { page = "lock" }
                IconMenuRow(
                    "☁️", "백업·내보내기",
                    if (driveEmail != null) "구글 드라이브 연결됨" else "구글 연결·파일·엑셀",
                    valueColor = if (driveEmail != null) Palette.Teal else Palette.Muted,
                ) { page = "backup" }
            }
            SectionLabel("정보")
            WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 4.dp) {
                IconMenuRow("📝", "업데이트 내역", "버전 ${BuildConfig.VERSION_NAME}", onClick = onPatchNotes)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "버전 ${BuildConfig.VERSION_NAME} · 내역은 이 폰에 저장되고, 구글 계정을 연결하면 내 구글 드라이브에도 백업돼요.",
                fontSize = 12.sp,
                color = Palette.Muted,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showBudget) {
        BudgetDialog(budget, onSave = { repo.setBudget(it); showBudget = false; askNotify() }, onDismiss = { showBudget = false })
    }
    if (showStartDay) {
        StartDayDialog(startDay, onSave = { repo.setMonthStartDay(it); showStartDay = false }, onDismiss = { showStartDay = false })
    }
    pendingRestore?.let { json ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("백업에서 되돌릴까요?") },
            text = { Text("지금 폰에 있는 내역·카테고리·설정이 모두 백업 파일 내용으로 바뀌어요. 되돌린 뒤에는 취소할 수 없어요.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        val ok = runCatching { repo.importBackupJson(json) }.isSuccess
                        toast(if (ok) "백업에서 되돌렸어요" else "백업 파일을 읽지 못했어요")
                    }
                }) { Text("되돌리기", color = Palette.Orange) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("취소") } },
        )
    }
}

/** 화면 모드 · 많이 쓴 날 색칠 · 홈 화면 위젯 */
@Composable
private fun DisplaySettingsCard(budget: Long) {
    val context = LocalContext.current
    val prefs = context.repo.prefs
    val theme by prefs.theme.collectAsStateWithLifecycle()
    val tintOn by prefs.dayTintOn.collectAsStateWithLifecycle()
    val tintColor by prefs.dayTintColor.collectAsStateWithLifecycle()
    val startDay by prefs.monthStartDay.collectAsStateWithLifecycle()
    var showWidget by remember { mutableStateOf(false) }
    val days = remember(startDay) {
        val ym = context.repo.currentPeriod()
        java.time.temporal.ChronoUnit.DAYS.between(Periods.start(ym, startDay), Periods.lastDay(ym, startDay)) + 1
    }
    val perDay = if (budget > 0) budget / days / 100 * 100 else 0L

    WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("화면 모드", fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            // 밝게/어둡게 두 가지만. 처음엔 폰 설정을 따르고, 고르면 그걸로 고정
            SmallSegment(
                options = listOf("밝게", "어둡게"),
                selected = when (theme) {
                    "dark" -> 1
                    "light" -> 0
                    else -> if (Palette.dark) 1 else 0
                },
                onSelect = { prefs.setTheme(if (it == 1) "dark" else "light") },
            )
        }
        Spacer(Modifier.height(18.dp))
        val noSpendOn by prefs.noSpendOn.collectAsStateWithLifecycle()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("무지출 데이 🌱", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("하나도 안 쓴 날을 달력에 새싹으로 표시해요", fontSize = 12.sp, color = Palette.Muted)
            }
            Switch(
                checked = noSpendOn,
                onCheckedChange = { prefs.setNoSpendOn(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("달력에서 많이 쓴 날 색칠", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (budget > 0) "하루 예산(${won(perDay)})보다 많이 쓴 날을 칠해요" else "한 달 예산을 정하면 쓸 수 있어요",
                    fontSize = 12.sp,
                    color = Palette.Muted,
                )
            }
            Switch(
                checked = tintOn && budget > 0,
                enabled = budget > 0,
                onCheckedChange = { prefs.setDayTint(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        if (tintOn && budget > 0) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Palette.Tints.forEach { (key, color) ->
                    val on = key == tintColor
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(color)
                            .border(if (on) 3.dp else 0.dp, if (on) Palette.Ink else Color.Transparent, RoundedCornerShape(50))
                            .clickable { prefs.setDayTint(true, key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Icon(AppIcons.Check, contentDescription = Palette.TintNames[key], tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("하루 예산보다 많으면 연하게, 2배 넘으면 진하게 칠해요", fontSize = 12.sp, color = Palette.Muted)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { showWidget = true }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("홈 화면 위젯", fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(if (BudgetWidget.isAdded(context)) "추가됨" else "쓰고 싶을 때만", fontSize = 13.sp, color = Palette.Muted)
            Spacer(Modifier.width(4.dp))
            Icon(AppIcons.Right, contentDescription = null, tint = Palette.ChartOther, modifier = Modifier.size(18.dp))
        }
    }

    if (showWidget) {
        AlertDialog(
            onDismissRequest = { showWidget = false },
            containerColor = Palette.Card,
            title = { Text("홈 화면 위젯") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("폰 홈 화면에 이번 달 남은 생활비, 쓴 돈, 대기함 결제 수를 띄워요. '+ 입력'을 누르면 바로 입력 화면이 열려요.", fontSize = 14.sp)
                    Text("원할 때만 추가하고, 필요 없으면 홈 화면에서 위젯을 길게 눌러 지우면 돼요.", fontSize = 13.sp, color = Palette.Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showWidget = false
                    if (!BudgetWidget.requestPin(context)) {
                        Toast.makeText(context, "홈 화면 빈 곳을 길게 누르고 '위젯' → '가계부'를 골라 주세요", Toast.LENGTH_LONG).show()
                    }
                }) { Text("홈 화면에 추가") }
            },
            dismissButton = { TextButton(onClick = { showWidget = false }) { Text("닫기") } },
        )
    }
}

/** 한 달 시작일 고르기 (월급날 등). 1~28일을 달력처럼 놓고 누른다. */
@Composable
private fun StartDayDialog(current: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var day by remember { mutableIntStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Card,
        title = { Text("한 달 시작일") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("월급날에 맞춰 한 달을 나눌 수 있어요. 예산·통계·내역이 이 날을 기준으로 바뀌어요.", fontSize = 13.sp, color = Palette.Muted)
                (1..28).chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { d ->
                            val selected = d == day
                            Box(
                                Modifier.weight(1f).height(40.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) Palette.Teal else Color.Transparent)
                                        .clickable { day = d },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "$d",
                                        fontSize = 15.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selected) Color.White else Palette.Ink,
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    if (day == 1) "매달 1일 ~ 말일이 한 달이에요"
                    else "매달 ${day}일 ~ 다음 달 ${day - 1}일이 한 달이에요",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.TealDark,
                )
                Text("29~31일은 없는 달이 있어서 고를 수 없어요.", fontSize = 12.sp, color = Palette.Muted)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(day) }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

/** 더보기 묶음 제목 (가계부·설정·정보) */
@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = Palette.Muted,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 8.dp),
    )
}

/** 왼쪽에 이모지 아이콘이 있는 메뉴 줄 */
@Composable
fun IconMenuRow(icon: String, title: String, value: String, valueColor: Color = Palette.Muted, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Chip),
            contentAlignment = Alignment.Center,
        ) { Text(icon, fontSize = 17.sp) }
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
        Spacer(Modifier.width(4.dp))
        Text("›", fontSize = 18.sp, color = Palette.Muted)
    }
}

@Composable
fun MenuRow(title: String, value: String, valueColor: Color = Palette.Muted, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, color = valueColor)
        Spacer(Modifier.width(4.dp))
        Icon(AppIcons.Right, contentDescription = null, tint = Palette.ChartOther, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun BackTitle(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(AppIcons.Left, contentDescription = "뒤로", tint = Palette.Sub) }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

// ======================= 카테고리 편집 =======================

class CategoriesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    val categories: StateFlow<List<Category>> =
        repo.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, emoji: String, kind: String, parentId: Long? = null) =
        viewModelScope.launch { repo.addCategory(name, emoji, kind, parentId) }

    fun update(c: Category) = viewModelScope.launch { repo.updateCategory(c) }
    fun archive(c: Category) = viewModelScope.launch {
        repo.archiveCategory(c)
        if (c.id in repo.prefs.catBudgets.value) repo.setCatBudget(c.id, 0)
    }

    val catBudgets: StateFlow<Map<Long, Long>> = repo.prefs.catBudgets
    fun setBudget(categoryId: Long, amount: Long) = repo.setCatBudget(categoryId, amount)

    /** 카테고리 예산을 정할 수 있는지: 지출 대분류이고 저축이 아닌 것 */
    fun canBudget(c: Category): Boolean =
        c.kind == Kind.EXPENSE && c.parentId == null && c.id != repo.prefs.savingsParentId
}

val EMOJIS = listOf(
    "🍜", "🍚", "🍔", "🍕", "🍣", "🥗", "🍰", "☕", "🍺", "🛵", "🥬", "🛒",
    "🚌", "🚕", "🚇", "⛽", "🏠", "💡", "📱", "📺", "🎮", "🎬", "📚", "✈️",
    "💊", "🏥", "💇", "👕", "🎁", "🐶", "👶", "💪", "📦", "💳", "💵", "💰",
    "💼", "🏦", "🐷", "📈", "🧧", "🙏", "✨", "❤️",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(onBack: () -> Unit, vm: CategoriesViewModel = viewModel()) {
    val all by vm.categories.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf(Kind.EXPENSE) }
    // 편집 중인 카테고리. id 0 = 새로 만들기
    var editing by remember { mutableStateOf<Category?>(null) }

    val budgets by vm.catBudgets.collectAsStateWithLifecycle()
    val live = all.filter { !it.archived }
    val parents = live.filter { it.kind == kind && it.parentId == null }

    Column(Modifier.fillMaxSize()) {
        BackTitle("카테고리 편집", onBack)
        TwoWayToggle(
            left = "지출",
            right = "수입",
            leftSelected = kind == Kind.EXPENSE,
            onLeft = { kind = Kind.EXPENSE },
            onRight = { kind = Kind.INCOME },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(parents, key = { it.id }) { c ->
                val subs = live.filter { it.parentId == c.id }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Palette.Card)
                        .clickable { editing = c }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryIcon(c.emoji, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        budgets[c.id]?.let { Text("예산 ${won(it)}", fontSize = 12.sp, color = Palette.TealDark) }
                    }
                    if (subs.isNotEmpty()) {
                        Text(
                            subs.joinToString(" · ") { it.name },
                            fontSize = 12.sp,
                            color = Palette.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(start = 8.dp),
                        )
                    }
                    Icon(AppIcons.Right, contentDescription = null, tint = Palette.ChartOther, modifier = Modifier.size(18.dp))
                }
            }
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Palette.ChartOther, RoundedCornerShape(16.dp))
                        .clickable { editing = Category(id = 0, name = "", emoji = if (kind == Kind.INCOME) "💵" else "📦", kind = kind) },
                    contentAlignment = Alignment.Center,
                ) { Text("+ 카테고리 추가", fontSize = 15.sp, color = Palette.Sub) }
            }
        }
    }

    editing?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = sheetState, containerColor = Palette.Card) {
            CategoryEditor(
                target = target,
                subs = live.filter { it.parentId == target.id && target.id != 0L },
                budget = if (target.id != 0L && vm.canBudget(target)) budgets[target.id] ?: 0L else null,
                onSave = { name, emoji, budget ->
                    if (target.id == 0L) vm.add(name, emoji, target.kind) else vm.update(target.copy(name = name, emoji = emoji))
                    if (budget != null && target.id != 0L) vm.setBudget(target.id, budget)
                    editing = null
                },
                onArchive = { vm.archive(target); editing = null },
                onAddSub = { name -> vm.add(name, target.emoji, target.kind, target.id) },
                onRemoveSub = { vm.archive(it) },
            )
        }
    }
}

@Composable
private fun CategoryEditor(
    target: Category,
    subs: List<Category>,
    /** 카테고리 예산 (null이면 정할 수 없는 카테고리) */
    budget: Long?,
    onSave: (String, String, Long?) -> Unit,
    onArchive: () -> Unit,
    onAddSub: (String) -> Unit,
    onRemoveSub: (Category) -> Unit,
) {
    var name by remember(target.id) { mutableStateOf(target.name) }
    var emoji by remember(target.id) { mutableStateOf(target.emoji) }
    var subName by remember { mutableStateOf("") }
    var customEmoji by remember(target.id) { mutableStateOf("") }
    var budgetText by remember(target.id) { mutableStateOf(budget?.takeIf { it > 0 }?.toString() ?: "") }
    var confirmArchive by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
            .navigationBarsPadding()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(if (target.id == 0L) "새 카테고리" else "카테고리 수정", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryIcon(emoji, size = 60.dp, background = if (target.kind == Kind.INCOME) Palette.BlueSoft else Palette.Chip)
            Spacer(Modifier.width(14.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(10) },
                label = { Text("이름") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        Text("아이콘 고르기", fontSize = 12.sp, color = Palette.Muted)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EMOJIS.chunked(8).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { e ->
                        val on = e == emoji
                        Box(
                            Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Palette.TealSoft else Palette.Bg)
                                .border(if (on) 2.dp else 0.dp, if (on) Palette.Teal else Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable { emoji = e },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 20.sp) }
                    }
                    repeat(8 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        OutlinedTextField(
            value = customEmoji,
            onValueChange = { typed ->
                customEmoji = typed.take(8)
                firstGrapheme(typed.trim())?.let { emoji = it }
            },
            label = { Text("목록에 없으면 키보드 이모지로 입력") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // 소분류: 지출·수입 모두 (수입도 '월급 > 기본급·상여' 처럼 나눌 수 있게, 0.7.2)
        if (target.id != 0L && target.parentId == null) {
            Text("소분류 (선택)", fontSize = 12.sp, color = Palette.Muted)
            subs.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onRemoveSub(s) }) { Text("빼기", color = Palette.Sub) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = subName,
                    onValueChange = { subName = it.take(10) },
                    label = { Text(if (target.kind == Kind.INCOME) "소분류 이름 (예: 상여금)" else "소분류 이름 (예: 배달)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (subName.isNotBlank()) { onAddSub(subName.trim()); subName = "" }
                    }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    if (subName.isNotBlank()) { onAddSub(subName.trim()); subName = "" }
                }) { Text("추가") }
            }
        }

        if (budget != null) {
            Text("이 카테고리 한 달 예산 (선택)", fontSize = 12.sp, color = Palette.Muted)
            OutlinedTextField(
                value = budgetText,
                onValueChange = { v -> budgetText = v.filter { it.isDigit() }.take(10) },
                placeholder = { Text("예: 300000") },
                suffix = { Text("원") },
                singleLine = true,
                supportingText = {
                    val v = budgetText.toLongOrNull() ?: 0L
                    Text(if (v > 0) won(v) + " · 통계와 예산 알림에 쓰여요" else "비워 두면 정하지 않아요")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (target.id != 0L) {
                OutlinedButton(onClick = { confirmArchive = true }, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text("지우기", color = Palette.Orange)
                }
            }
            Button(
                onClick = {
                    if (name.isNotBlank()) onSave(name.trim(), emoji, if (budget != null) budgetText.toLongOrNull() ?: 0L else null)
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.weight(2f).height(52.dp),
            ) { Text(if (target.id == 0L) "추가하기" else "저장") }
        }
    }

    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("'${target.name}' 카테고리를 지울까요?") },
            text = { Text("이미 저장한 내역은 그대로 남고, 새로 고를 때만 목록에서 빠져요.") },
            confirmButton = { TextButton(onClick = { confirmArchive = false; onArchive() }) { Text("지우기", color = Palette.Orange) } },
            dismissButton = { TextButton(onClick = { confirmArchive = false }) { Text("취소") } },
        )
    }
}

/** 글자 하나(이모지는 여러 코드로 된 것도 한 덩어리)만 꺼낸다 */
private fun firstGrapheme(s: String): String? {
    if (s.isEmpty()) return null
    val it = java.text.BreakIterator.getCharacterInstance()
    it.setText(s)
    val end = it.next()
    return if (end == java.text.BreakIterator.DONE) s else s.substring(0, end)
}

// ======================= 알림 읽을 앱 =======================

class SourcesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.repo
    val sources: StateFlow<List<SourceApp>> =
        repo.sources.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val blocked = repo.prefs.blockedSources
    fun setBlocked(pkg: String, blocked: Boolean) = repo.prefs.setSourceBlocked(pkg, blocked)
}

@Composable
fun SourcesScreen(onBack: () -> Unit, vm: SourcesViewModel = viewModel()) {
    val sources by vm.sources.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        BackTitle("알림 읽을 앱", onBack)
        Text(
            "결제 알림을 보낸 적 있는 앱이에요. 끄면 그 앱 알림은 더 읽지 않아요.",
            fontSize = 13.sp,
            color = Palette.Muted,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sources.isEmpty()) {
                item {
                    WhiteCard {
                        Text("아직 결제 알림이 들어오지 않았어요.", color = Palette.Muted)
                    }
                }
            }
            items(sources, key = { it.sourcePackage }) { s ->
                val on = s.sourcePackage !in blocked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Palette.Card)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.sourceLabel, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("결제 알림 ${s.count}건", fontSize = 12.sp, color = Palette.Muted)
                    }
                    Switch(
                        checked = on,
                        onCheckedChange = { vm.setBlocked(s.sourcePackage, !it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
                    )
                }
            }
        }
    }
}

// ======================= 알림 인식 테스트 =======================

private const val SAMPLE = "[신한체크승인] 홍*동(1234)\n- 승인일시: 11/30 12:13\n- 승인금액: 16,500원\n- 가맹점명: 삼동소바 오산갈곶점\n\n[신한카드 1544-7000]"

@Composable
fun ParserTestScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(SAMPLE) }
    var message by remember { mutableStateOf<String?>(null) }
    var fromBankApp by remember { mutableStateOf(true) }
    val trusted = if (fromBankApp) "은행 앱" else null
    val parsed = remember(text, trusted) { PaymentParser.parse(text, LocalDateTime.now(), trusted) }
    val fmt = DateTimeFormatter.ofPattern("M/d HH:mm")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackTitle("알림 인식 테스트", onBack)
        Text(
            "받은 결제 알림 문구를 그대로 붙여넣어 보세요. 제대로 읽히는지 바로 확인할 수 있어요.",
            fontSize = 13.sp,
            color = Palette.Muted,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; message = null },
            minLines = 6,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("은행·카드·페이 앱에서 온 알림", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("끄면 카톡·문자로 온 알림처럼 더 엄격하게 읽어요", fontSize = 12.sp, color = Palette.Muted)
            }
            Switch(
                checked = fromBankApp,
                onCheckedChange = { fromBankApp = it; message = null },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        WhiteCard(Modifier.padding(horizontal = 16.dp)) {
            if (parsed == null) {
                Text("결제 알림으로 인식하지 못했어요", fontWeight = FontWeight.SemiBold, color = Palette.Orange)
                Spacer(Modifier.height(4.dp))
                Text("이 문구를 Claude에게 보내주시면 인식 규칙에 추가할게요.", fontSize = 13.sp, color = Palette.Muted)
            } else {
                ResultLine("금액", won(parsed.amount))
                ResultLine("가맹점", parsed.merchant.ifBlank { "(찾지 못함)" })
                ResultLine("일시", parsed.occurredAt.format(fmt))
                ResultLine("카드·은행", parsed.issuer ?: "-")
                ResultLine("카드 끝자리", parsed.cardLast4 ?: "-")
                ResultLine(
                    "종류",
                    when (parsed.type.name) {
                        "CANCEL" -> "승인 취소"
                        "INCOME" -> "입금"
                        else -> "지출"
                    },
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    scope.launch {
                        val added = context.repo.onNotification(
                            "manual.test", "인식 테스트", text, System.currentTimeMillis(), trusted,
                        )
                        message = if (added != null) "대기함에 넣었어요" else "이미 같은 결제가 대기함에 있어요"
                    }
                }) { Text("대기함에 넣어보기") }
                message?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, fontSize = 13.sp, color = Palette.Teal)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ResultLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.width(88.dp))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** 달마다 결산 알림 켜기/끄기 + 지금 한 번 받아보기 */
@Composable
private fun MonthlyReportCard(askNotify: () -> Unit) {
    val context = LocalContext.current
    val repo = context.repo
    val on by repo.prefs.monthlyReportOn.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("달마다 결산 알림", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("새 달이 시작되면 지난달을 정리해서 알려줘요 (예산 대비·늘어난 카테고리·무지출 데이)", fontSize = 12.sp, color = Palette.Muted)
            }
            Switch(
                checked = on,
                onCheckedChange = { repo.prefs.setMonthlyReportOn(it); if (it) askNotify() },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        if (on) {
            Text(
                "지난달 결산 지금 받아보기",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Palette.TealDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        if (!BudgetAlerter.canNotify(context)) { askNotify(); return@clickable }
                        scope.launch {
                            val ok = com.gagyebu.app.notify.MonthlyReport.sendNow(context, repo)
                            result = if (ok) "알림을 보냈어요. 폰 알림을 확인해 보세요." else "지난달에 기록한 내역이 없어서 보낼 결산이 없어요."
                        }
                    }
                    .padding(vertical = 8.dp),
            )
            result?.let { Text(it, fontSize = 12.sp, color = Palette.Muted) }
        }
    }
}
