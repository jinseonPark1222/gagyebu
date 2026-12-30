package com.gagyebu.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gagyebu.app.R
import com.gagyebu.app.data.Category
import com.gagyebu.app.repo
import com.gagyebu.app.notify.PaymentListenerService
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

// ---------------- 색과 테마 ----------------

/**
 * 앱 색. 밝게/어둡게(다크 모드)에 따라 바뀐다.
 * [dark]는 MainActivity가 설정('화면 모드')과 폰 설정을 보고 정한다. Compose 상태라서 바꾸면 화면이 다시 그려진다.
 */
object Palette {
    var dark by mutableStateOf(false)

    private fun pick(light: Long, darkColor: Long) = Color(if (dark) darkColor else light)

    val Teal: Color get() = pick(0xFF0B7A64, 0xFF1E9C7D)
    val TealDark: Color get() = pick(0xFF0B5B4B, 0xFF7FD9BF)
    val TealSoft: Color get() = pick(0xFFE3F2EE, 0xFF15342D)
    val Bg: Color get() = pick(0xFFF4F6F8, 0xFF101316)
    /** 카드·시트·아래 탭 바탕 (밝게는 흰색) */
    val Card: Color get() = pick(0xFFFFFFFF, 0xFF1B1F24)
    val Ink: Color get() = pick(0xFF15181D, 0xFFE8EBEE)
    /** Ink 바탕 위 글자 */
    val OnInk: Color get() = pick(0xFFFFFFFF, 0xFF15181D)
    val Muted: Color get() = pick(0xFF5B6470, 0xFF9AA3AD)
    val Sub: Color get() = pick(0xFF3F4A55, 0xFFBAC2CA)
    val Line: Color get() = pick(0xFFE3E7EC, 0xFF2B3138)
    val Border: Color get() = pick(0xFFD5DBE1, 0xFF3A424B)
    val Chip: Color get() = pick(0xFFF1F3F5, 0xFF262B31)
    val Track: Color get() = pick(0xFFE8ECEF, 0xFF2A3037)
    val Blue: Color get() = pick(0xFF2F62C9, 0xFF7EA6F2)
    val BlueSoft: Color get() = pick(0xFFEAF0FB, 0xFF1C2840)
    val Orange: Color get() = pick(0xFFC2540A, 0xFFF29A5E)
    val OrangeSoft: Color get() = pick(0xFFFBEDE3, 0xFF3B2618)
    val BarSoft: Color get() = pick(0xFFB9DDD4, 0xFF2B5A4F)
    val BlueSoft2: Color get() = pick(0xFFC3D3F3, 0xFF2E4470)
    /** 되돌리기 알림 바탕 */
    val Snack: Color get() = pick(0xFF22282E, 0xFF323941)

    /** 원 그래프 조각 색. 순서대로 쓴다. 마지막은 '기타'용 회색. */
    val Chart: List<Color>
        get() = listOf(Teal, Blue, Color(0xFFE08A2E), Color(0xFF8A5CD1), Color(0xFFD6577A), Color(0xFF3AA6B9))
    val ChartOther: Color get() = pick(0xFFA3ACB6, 0xFF6B7580)

    /** 달력에서 많이 쓴 날 칠하는 색 (설정에서 고름) */
    val Tints: List<Pair<String, Color>> = listOf(
        "orange" to Color(0xFFF28C28),
        "red" to Color(0xFFE5484D),
        "purple" to Color(0xFF8E4EC6),
        "blue" to Color(0xFF3E63DD),
        "pink" to Color(0xFFD6409F),
    )
    val TintNames = mapOf("orange" to "주황", "red" to "빨강", "purple" to "보라", "blue" to "파랑", "pink" to "분홍")
    fun tint(key: String): Color = Tints.firstOrNull { it.first == key }?.second ?: Tints[0].second
}

/** 한글 화면용 글꼴 Pretendard (SIL OFL 1.1, assets/licenses/pretendard-OFL.txt) */
val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
    Font(R.font.pretendard_bold, FontWeight.Bold),
)

/**
 * 기본 글자 스타일은 영어 기준이라 한글에는 자간이 넓고 줄 간격이 고정돼 있다.
 * 자간을 살짝 좁히고, 줄 간격은 글자 크기에 비례(1.4배)하게 바꾼다.
 */
private fun TextStyle.korean() = copy(fontFamily = Pretendard, letterSpacing = (-0.01).em, lineHeight = 1.4.em)

private val AppTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.korean(),
        displayMedium = t.displayMedium.korean(),
        displaySmall = t.displaySmall.korean(),
        headlineLarge = t.headlineLarge.korean(),
        headlineMedium = t.headlineMedium.korean(),
        headlineSmall = t.headlineSmall.korean(),
        titleLarge = t.titleLarge.korean(),
        titleMedium = t.titleMedium.korean(),
        titleSmall = t.titleSmall.korean(),
        bodyLarge = t.bodyLarge.korean(),
        bodyMedium = t.bodyMedium.korean(),
        bodySmall = t.bodySmall.korean(),
        labelLarge = t.labelLarge.korean(),
        labelMedium = t.labelMedium.korean(),
        labelSmall = t.labelSmall.korean(),
    )
}

@Composable
fun GagyebuTheme(content: @Composable () -> Unit) {
    val dark = Palette.dark
    val scheme = if (dark) {
        darkColorScheme(
            primary = Palette.Teal,
            onPrimary = Color.White,
            primaryContainer = Palette.TealSoft,
            onPrimaryContainer = Palette.TealDark,
            secondary = Palette.Blue,
            background = Palette.Bg,
            onBackground = Palette.Ink,
            surface = Palette.Card,
            onSurface = Palette.Ink,
            surfaceVariant = Palette.Chip,
            onSurfaceVariant = Palette.Muted,
            surfaceContainerLowest = Palette.Card,
            surfaceContainerLow = Palette.Card,
            surfaceContainer = Palette.Card,
            surfaceContainerHigh = Palette.Card,
            surfaceContainerHighest = Palette.Chip,
            outline = Palette.Border,
            outlineVariant = Palette.Line,
            error = Palette.Orange,
        )
    } else {
        lightColorScheme(
            primary = Palette.Teal,
            onPrimary = Color.White,
            primaryContainer = Palette.TealSoft,
            onPrimaryContainer = Palette.TealDark,
            secondary = Palette.Blue,
            background = Palette.Bg,
            onBackground = Palette.Ink,
            surface = Palette.Card,
            onSurface = Palette.Ink,
            surfaceVariant = Palette.Chip,
            onSurfaceVariant = Palette.Muted,
            surfaceContainerLowest = Palette.Card,
            surfaceContainerLow = Palette.Card,
            surfaceContainer = Palette.Card,
            surfaceContainerHigh = Palette.Card,
            surfaceContainerHighest = Palette.Chip,
            outline = Palette.Border,
            outlineVariant = Palette.Line,
            error = Palette.Orange,
        )
    }
    MaterialTheme(typography = AppTypography, colorScheme = scheme, content = content)
}

// ---------------- 아이콘 (선 아이콘을 직접 그린다) ----------------

private fun strokeIcon(name: String, vararg paths: String, width: Float = 1.8f): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach {
            addPath(
                pathData = addPathNodes(it),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

object AppIcons {
    val Home by lazy { strokeIcon("home", "M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z") }
    val Inbox by lazy {
        strokeIcon("inbox", "M3 13h5l1.5 3h5l1.5-3h5", "M5.5 5h13l2.5 8v6a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-6z")
    }
    val Plus by lazy { strokeIcon("plus", "M12 5v14M5 12h14", width = 2.2f) }
    val Pie by lazy { strokeIcon("pie", "M11 3.5a8.5 8.5 0 1 0 9.5 9.5H11z", "M14.5 3.2a8.5 8.5 0 0 1 6.3 6.3h-6.3z") }
    val More by lazy { strokeIcon("more", circle(5f, 12f, 0.9f), circle(12f, 12f, 0.9f), circle(19f, 12f, 0.9f), width = 2.4f) }
    val Left by lazy { strokeIcon("left", "m15 6-6 6 6 6", width = 2f) }
    val Right by lazy { strokeIcon("right", "m9 6 6 6-6 6", width = 2f) }
    val Down by lazy { strokeIcon("down", "m6 9 6 6 6-6", width = 2f) }
    val Close by lazy { strokeIcon("close", "M6 6l12 12M18 6 6 18", width = 2f) }
    val Check by lazy { strokeIcon("check", "m5 12.5 4.5 4.5L19 7.5", width = 2f) }
    val Trash by lazy { strokeIcon("trash", "M4 7h16", "M9 7V4.5h6V7", "M6.5 7l1 13h9l1-13") }
    val Calendar by lazy {
        strokeIcon("calendar", "M5.5 5h13A1.5 1.5 0 0 1 20 6.5V19a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 19V6.5A1.5 1.5 0 0 1 5.5 5z", "M4 10h16", "M8 3v4M16 3v4")
    }
    val Search by lazy { strokeIcon("search", circle(11f, 11f, 6.5f), "m16 16 4.5 4.5", width = 2f) }
    val Swap by lazy { strokeIcon("swap", "M4 8h15", "m15.5 4.5 3.5 3.5-3.5 3.5", "M20 16H5", "m8.5 12.5-3.5 3.5 3.5 3.5", width = 2f) }
    val Bell by lazy { strokeIcon("bell", "M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0") }
}

// ---------------- 숫자·날짜 표시 ----------------

private val numberFormat = NumberFormat.getNumberInstance(Locale.KOREA)

fun won(n: Long): String = numberFormat.format(n) + "원"
fun num(n: Long): String = numberFormat.format(n)

/** 막대 그래프 위 짧은 금액: 787,700 -> "79만" */
/** 알림 글자용 금액: 8,500원 / 8.2만 원 / 120만 원 */
fun manwonShort(n: Long): String = when {
    n < 10_000 -> num(n) + "원"
    n < 1_000_000 -> {
        val t = (n + 500) / 1_000
        if (t % 10 == 0L) "${t / 10}만 원" else "${t / 10}.${t % 10}만 원"
    }
    else -> "${(n + 5_000) / 10_000}만 원"
}

fun manwon(n: Long): String = if (n < 10_000) num(n) else "${(n + 5_000) / 10_000}만"

/** 기간 이름: 지금 기간이면 '이번 달', 아니면 '11월' (시작일이 1일이 아니어도 시작하는 달 이름) */
fun monthName(ym: java.time.YearMonth, isCurrent: Boolean): String =
    if (isCurrent) "이번 달" else if (ym.year != java.time.LocalDate.now().year) "${ym.year}년 ${ym.monthValue}월" else "${ym.monthValue}월"

/** 달력 칸에 들어갈 짧은 금액: 8,500 / 1.2만 / 120만 */
fun shortWon(n: Long): String = when {
    n < 10_000 -> num(n)
    n < 1_000_000 -> {
        val v = n / 1_000L / 10.0
        if (v == Math.floor(v)) "${v.toLong()}만" else "${"%.1f".format(v)}만"
    }
    else -> "${n / 10_000}만"
}

fun dayLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String {
    // 올해가 아니면 연도도 붙인다 (목록·검색의 '전체 기간')
    val md = (if (date.year != today.year) "${date.year}년 " else "") + "${date.monthValue}월 ${date.dayOfMonth}일"
    return when (date) {
        today -> "오늘 · $md"
        today.minusDays(1) -> "어제 · $md"
        else -> "$md (${date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.KOREAN)})"
    }
}

/** 카테고리 id로 찾기. 소분류면 대분류도 찾아 준다. */
class CategoryLookup(all: List<Category>) {
    private val byId = all.associateBy { it.id }
    operator fun get(id: Long?): Category? = id?.let { byId[it] }
    fun top(id: Long?): Category? {
        val c = get(id) ?: return null
        return c.parentId?.let { byId[it] } ?: c
    }
    fun label(id: Long?): String {
        val c = get(id) ?: return "미분류"
        val parent = c.parentId?.let { byId[it] }
        return if (parent != null) "${parent.name} · ${c.name}" else c.name
    }
    fun emoji(id: Long?): String = get(id)?.emoji ?: top(id)?.emoji ?: "❔"
}

// ---------------- 공통 화면 조각 ----------------

@Composable
fun WhiteCard(
    modifier: Modifier = Modifier,
    padding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Card)
            .padding(padding),
        content = content,
    )
}

@Composable
fun CategoryIcon(emoji: String, size: Dp = 40.dp, background: Color = Palette.Chip) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = (size.value * 0.48f).sp)
    }
}

/** 지출/수입처럼 둘 중 하나 고르는 토글. */
@Composable
fun TwoWayToggle(
    left: String,
    right: String,
    leftSelected: Boolean,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    modifier: Modifier = Modifier,
    rightAccent: Color = Palette.Blue,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Palette.Track)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToggleHalf(left, leftSelected, Palette.Ink, onLeft, Modifier.weight(1f))
        ToggleHalf(right, !leftSelected, rightAccent, onRight, Modifier.weight(1f))
    }
}

@Composable
private fun ToggleHalf(text: String, selected: Boolean, accent: Color, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) Palette.Card else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else Palette.Sub,
        )
    }
}

/** 카테고리 고르기 칩. */
@Composable
fun PickChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Palette.TealSoft else Palette.Card)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Palette.Teal else Palette.Border,
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Palette.TealDark else Palette.Ink,
            maxLines = 1,
        )
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** 한 달 예산 입력 창. */
@Composable
fun BudgetDialog(
    current: Long,
    onSave: (Long) -> Unit,
    onDismiss: () -> Unit,
    title: String = "한 달 생활비 예산",
    note: String? = null,
) {
    var text by remember { mutableStateOf(if (current > 0) current.toString() else "") }
    val value = text.filter { it.isDigit() }.take(12).toLongOrNull() ?: 0L
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { s -> text = s.filter { it.isDigit() }.take(12) },
                    singleLine = true,
                    suffix = { Text("원") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(if (value > 0) won(value) else "예: 1200000", color = Palette.Muted, fontSize = 13.sp)
                if (note != null) Text(note, color = Palette.Muted, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

/** 알림 접근 권한이 꺼져 있으면 안내 카드를 보여주고, 누르면 설명 후 설정 화면을 연다. */
@Composable
fun ListenerPermissionCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(PaymentListenerService.isEnabled(context)) }
    var showInfo by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        enabled = PaymentListenerService.isEnabled(context)
        onPauseOrDispose { }
    }
    if (enabled) return

    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.OrangeSoft)
            .clickable { showInfo = true }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Bell, contentDescription = null, tint = Palette.Orange)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("결제 알림 자동 수집이 꺼져 있어요", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text("눌러서 알림 접근을 허용해 주세요", fontSize = 13.sp, color = Palette.Sub)
        }
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("알림 접근 허용") },
            text = {
                Text(
                    "문자, 카톡 알림톡, 카드·은행 앱, 토스에서 오는 결제 알림을 읽어 대기함에 모아요.\n\n" +
                        "결제로 보이는 알림만 이 폰 안에 저장하고, 그 밖의 알림 내용은 저장하거나 밖으로 보내지 않아요.\n\n" +
                        "다음 화면에서 '가계부'를 찾아 켜 주세요."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showInfo = false
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text("설정 열기") }
            },
            dismissButton = { TextButton(onClick = { showInfo = false }) { Text("나중에") } },
        )
    }
}

/**
 * 예산 알림이나 새 결제 알림이 켜져 있는데 폰 알림 권한(안드로이드 13 이상)이 없으면 권한을 요청하는 함수를 돌려준다.
 * onResult: 허용했는지 여부.
 */
@Composable
fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) context.repo.requestBudgetCheck()
        onResult(granted)
    }
    return remember(launcher) {
        {
            val needed = Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            val prefs = context.repo.prefs
            if (needed && (prefs.alertEnabled.value || prefs.inboxNotify.value)) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
