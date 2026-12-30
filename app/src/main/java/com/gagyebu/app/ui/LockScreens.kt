package com.gagyebu.app.ui

import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagyebu.app.appLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 지문 등 생체 인증을 쓸 수 있는 폰인지 */
fun canUseBiometric(context: android.content.Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

/** 지문 창 띄우기. 성공하면 onOk */
fun showBiometric(activity: FragmentActivity, onOk: () -> Unit) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("가계부 열기")
        .setSubtitle("지문으로 잠금을 풀어요")
        .setNegativeButtonText("PIN으로 열기")
        .setAllowedAuthenticators(BIOMETRIC_WEAK)
        .build()
    prompt.authenticate(info)
}

/**
 * PIN 4자리 입력판: 위에 제목·안내, 점 4개, 아래 숫자 키패드.
 * 4자리를 다 누르면 onComplete(pin). 돌려준 값이 false면 점을 비우고 다시 받는다.
 */
@Composable
fun PinPad(
    title: String,
    message: String?,
    messageIsError: Boolean = false,
    onComplete: (String) -> Boolean,
    extraKey: (@Composable () -> Unit)? = null,
    onExtra: () -> Unit = {},
    bottom: (@Composable () -> Unit)? = null,
) {
    var pin by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text("🔒", fontSize = 34.sp)
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            message ?: " ",
            fontSize = 14.sp,
            color = if (messageIsError) Palette.Orange else Palette.Muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(4) { i ->
                Box(
                    Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(if (i < pin.length) Palette.Teal else Palette.Track)
                )
            }
        }
        Spacer(Modifier.weight(1f))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "<")
        keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { k ->
                    Box(
                        Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .clickable(enabled = k != "*" || extraKey != null) {
                                when (k) {
                                    "<" -> pin = pin.dropLast(1)
                                    "*" -> onExtra()
                                    else -> if (pin.length < 4) {
                                        pin += k
                                        if (pin.length == 4) {
                                            val ok = onComplete(pin)
                                            if (!ok) pin = ""
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (k) {
                            "<" -> Text("⌫", fontSize = 24.sp, color = Palette.Sub)
                            "*" -> extraKey?.invoke()
                            else -> Text(k, fontSize = 28.sp, fontWeight = FontWeight.Medium, color = Palette.Ink)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        bottom?.invoke() ?: Spacer(Modifier.height(40.dp))
    }
}

private val BioKey: @Composable () -> Unit = { Text("👆", fontSize = 26.sp) }

/**
 * 패턴 그리기판: 3×3 점을 이어 그린다. 손을 떼면 onComplete("0125" 같은 점 순서).
 * 돌려준 값이 false면 빨갛게 잠깐 보여 주고 지운다. 점 4개보다 적으면 onTooShort.
 */
@Composable
fun PatternGrid(onComplete: (String) -> Boolean, onTooShort: () -> Unit, size: Dp = 270.dp) {
    val picked = remember { mutableStateListOf<Int>() }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var wrong by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lineColor = if (wrong) Palette.Orange else Palette.Teal
    val dotOff = Palette.Track
    Canvas(
        Modifier
            .size(size)
            .pointerInput(Unit) {
                val cell = this.size.width / 3f
                val hit = cell * 0.32f
                fun centerOf(i: Int) = Offset(cell * (i % 3) + cell / 2, cell * (i / 3) + cell / 2)
                fun touch(o: Offset) {
                    finger = o
                    for (i in 0 until 9) {
                        if (i !in picked && (centerOf(i) - o).getDistance() < hit) {
                            // 건너뛴 가운데 점도 같이 잇는다 (예: 0 → 2 면 1도)
                            picked.lastOrNull()?.let { last ->
                                val mid = (last + i) / 2
                                val between = (last + i) % 2 == 0 && mid !in picked &&
                                    ((last / 3 + i / 3) % 2 == 0) && ((last % 3 + i % 3) % 2 == 0)
                                if (between) picked += mid
                            }
                            picked += i
                        }
                    }
                }
                detectDragGestures(
                    onDragStart = { o -> wrong = false; picked.clear(); touch(o) },
                    onDrag = { change, _ -> touch(change.position) },
                    onDragEnd = {
                        finger = null
                        val code = picked.joinToString("")
                        if (picked.size < 4) {
                            onTooShort(); wrong = true
                            scope.launch { delay(600); picked.clear(); wrong = false }
                        } else if (!onComplete(code)) {
                            wrong = true
                            scope.launch { delay(600); picked.clear(); wrong = false }
                        }
                    },
                    onDragCancel = { finger = null; picked.clear() },
                )
            }
    ) {
        val cell = this.size.width / 3f
        fun centerOf(i: Int) = Offset(cell * (i % 3) + cell / 2, cell * (i / 3) + cell / 2)
        for (k in 1 until picked.size) {
            drawLine(lineColor, centerOf(picked[k - 1]), centerOf(picked[k]), strokeWidth = 10f, cap = StrokeCap.Round)
        }
        val f = finger
        if (f != null && picked.isNotEmpty()) {
            drawLine(lineColor.copy(alpha = 0.5f), centerOf(picked.last()), f, strokeWidth = 10f, cap = StrokeCap.Round)
        }
        for (i in 0 until 9) {
            val on = i in picked
            drawCircle(if (on) lineColor else dotOff, radius = if (on) 22f else 16f, center = centerOf(i))
        }
    }
}

/** 패턴 화면: 제목·안내 + 패턴판 + 아래 버튼들 */
@Composable
fun PatternPad(
    title: String,
    message: String?,
    messageIsError: Boolean = false,
    onComplete: (String) -> Boolean,
    onTooShort: () -> Unit,
    bio: (() -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text("🔒", fontSize = 34.sp)
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message ?: " ", fontSize = 14.sp, color = if (messageIsError) Palette.Orange else Palette.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        PatternGrid(onComplete, onTooShort)
        Spacer(Modifier.height(12.dp))
        if (bio != null) TextButton(onClick = bio) { Text("👆 지문으로 열기", color = Palette.TealDark, fontWeight = FontWeight.SemiBold) }
        bottom?.invoke() ?: Spacer(Modifier.height(40.dp))
    }
}

/** PIN이든 패턴이든 잠금 방식에 맞는 입력판 */
@Composable
private fun SecretPad(
    type: String,
    title: String,
    message: String?,
    isError: Boolean,
    onComplete: (String) -> Boolean,
    onTooShort: () -> Unit = {},
    bio: (() -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
) {
    if (type == com.gagyebu.app.security.AppLock.TYPE_PATTERN) {
        PatternPad(title, message, isError, onComplete, onTooShort, bio, bottom)
    } else {
        PinPad(title, message, isError, onComplete, extraKey = if (bio != null) BioKey else null, onExtra = { bio?.invoke() }, bottom = bottom)
    }
}

private fun askText(type: String) =
    if (type == com.gagyebu.app.security.AppLock.TYPE_PATTERN) "패턴을 그려 주세요" else "PIN 4자리를 눌러 주세요"
private fun secretName(type: String) =
    if (type == com.gagyebu.app.security.AppLock.TYPE_PATTERN) "패턴" else "PIN"

/** 앱 위에 덮는 잠금 화면 */
@Composable
fun LockScreen() {
    val context = LocalContext.current
    val lock = context.appLock
    val bio by lock.bio.collectAsStateWithLifecycle()
    val type by lock.type.collectAsStateWithLifecycle()
    var message by remember(type) { mutableStateOf<String?>(askText(type)) }
    var isError by remember { mutableStateOf(false) }
    var wait by remember { mutableIntStateOf(lock.waitSeconds()) }
    var forgot by remember { mutableStateOf(false) }
    val activity = context as? FragmentActivity
    val bioReady = bio && activity != null && canUseBiometric(context)

    // 잠긴 동안 뒤로 가기는 앱을 내린다
    BackHandler { activity?.moveTaskToBack(true) }
    // 지문을 켜 뒀으면 바로 지문 창을 띄운다
    LaunchedEffect(Unit) { if (bioReady) showBiometric(activity!!) { lock.unlock() } }
    LaunchedEffect(wait) {
        if (wait > 0) {
            message = "잠시 뒤에 다시 해 주세요 (${wait}초)"
            isError = true
            delay(1000)
            wait = lock.waitSeconds()
            if (wait == 0) { message = askText(type); isError = false }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Bg)
            // 뒤에 있는 화면이 눌리지 않게 막는다
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        SecretPad(
            type = type,
            title = "가계부 잠금",
            message = message,
            isError = isError,
            onComplete = { code ->
                if (lock.waitSeconds() > 0) { wait = lock.waitSeconds(); false }
                else if (lock.check(code)) { lock.unlock(); true }
                else {
                    wait = lock.waitSeconds()
                    if (wait == 0) {
                        message = "${secretName(type)}이 달라요 (${lock.fails()}/${com.gagyebu.app.security.AppLock.MAX_FAILS})"
                        isError = true
                    }
                    false
                }
            },
            onTooShort = { message = "점 4개 이상 이어 주세요"; isError = true },
            bio = if (bioReady) ({ showBiometric(activity!!) { lock.unlock() } }) else null,
            bottom = {
                TextButton(onClick = { forgot = true }) { Text("${secretName(type)}을 잊었어요", color = Palette.Muted) }
            },
        )
    }
    if (forgot) {
        AlertDialog(
            onDismissRequest = { forgot = false },
            title = { Text("${secretName(type)}을 잊었을 때") },
            text = {
                Text(
                    "보안 때문에 ${secretName(type)}은 찾을 수 없어요.\n\n" +
                        "폰 설정 → 애플리케이션 → 가계부 → 저장공간 → '데이터 삭제'를 하면 잠금이 풀려요. " +
                        "구글 계정 백업을 켜 두었다면, 다시 연결할 때 '불러오기'로 내역을 그대로 되살릴 수 있어요.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = { TextButton(onClick = { forgot = false }) { Text("알겠어요") } },
        )
    }
}

/** 새 PIN/패턴 정하기: 두 번 해서 확인. 끝나면 onDone(code) */
@Composable
fun SecretSetupDialog(type: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val pattern = type == com.gagyebu.app.security.AppLock.TYPE_PATTERN
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SecretPad(
            type = type,
            title = when {
                first != null -> if (pattern) "한 번 더 그려 주세요" else "한 번 더 눌러 주세요"
                pattern -> "새 패턴 그리기"
                else -> "새 PIN 4자리"
            },
            message = error ?: when {
                first != null -> "확인을 위해 같은 ${secretName(type)}을 한 번 더 해요"
                pattern -> "점 4개 이상을 이어서 그려요"
                else -> "앱을 열 때 쓸 숫자예요"
            },
            isError = error != null,
            onComplete = { code ->
                val f = first
                // 첫 번째: PIN은 점을 비우고(false), 패턴은 빨간 표시 없이 다음 그리기를 기다린다(true)
                if (f == null) { first = code; error = null; pattern }
                else if (f == code) { onDone(code); true }
                else { first = null; error = "두 ${secretName(type)}이 달라요. 처음부터 다시 해 주세요"; false }
            },
            onTooShort = { error = "점 4개 이상 이어 주세요" },
            bottom = { TextButton(onClick = onDismiss) { Text("취소", color = Palette.Muted) } },
        )
    }
}

/** 지금 PIN/패턴 확인 (잠금 끄기·바꾸기 전에) */
@Composable
fun SecretCheckDialog(title: String, onOk: () -> Unit, onDismiss: () -> Unit) {
    val lock = LocalContext.current.appLock
    val type by lock.type.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SecretPad(
            type = type,
            title = title,
            message = error ?: "지금 쓰는 ${secretName(type)}을 ${if (type == com.gagyebu.app.security.AppLock.TYPE_PATTERN) "그려" else "눌러"} 주세요",
            isError = error != null,
            onComplete = { code ->
                val wait = lock.waitSeconds()
                if (wait > 0) { error = "잠시 뒤에 다시 해 주세요 (${wait}초)"; false }
                else if (lock.check(code)) { onOk(); true }
                else { error = "${secretName(type)}이 달라요"; false }
            },
            onTooShort = { error = "점 4개 이상 이어 주세요" },
            bottom = { TextButton(onClick = onDismiss) { Text("취소", color = Palette.Muted) } },
        )
    }
}

/** 앱 잠금 설정 (더보기 → 앱 잠금) */
@Composable
fun AppLockSettings() {
    val context = LocalContext.current
    val lock = context.appLock
    val enabled by lock.enabled.collectAsStateWithLifecycle()
    val bio by lock.bio.collectAsStateWithLifecycle()
    val type by lock.type.collectAsStateWithLifecycle()
    // 새로 정할 방식 (null이면 창 닫힘)
    var setupType by remember { mutableStateOf<String?>(null) }
    var choose by remember { mutableStateOf(false) }
    var checkToOff by remember { mutableStateOf(false) }
    // 확인한 뒤 바꿀 방식
    var checkToChange by remember { mutableStateOf<String?>(null) }
    val bioAvailable = remember { canUseBiometric(context) }
    val P = com.gagyebu.app.security.AppLock.TYPE_PATTERN
    val N = com.gagyebu.app.security.AppLock.TYPE_PIN

    WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("앱 잠금", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (enabled) "앱을 열거나 30초 넘게 나갔다 오면 ${secretName(type)}을 물어요" else "PIN·패턴·지문으로 가계부를 잠가요",
                    fontSize = 12.sp,
                    color = Palette.Muted,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { on -> if (on) choose = true else checkToOff = true },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
            )
        }
        if (enabled) {
            Spacer(Modifier.height(16.dp))
            Text("잠금 방식", fontSize = 12.sp, color = Palette.Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(N to "PIN 4자리", P to "패턴").forEach { (t, label) ->
                    SmallPick(label, selected = type == t) { if (type != t) checkToChange = t }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("지문으로 열기", fontSize = 14.sp)
                    Text(
                        if (bioAvailable) "PIN·패턴 대신 지문으로도 열 수 있어요"
                        else "이 폰에 등록된 지문이 없어요. 폰 설정 → 생체 인식에서 지문을 먼저 등록해 주세요",
                        fontSize = 12.sp,
                        color = Palette.Muted,
                    )
                }
                Switch(
                    checked = bio && bioAvailable,
                    enabled = bioAvailable,
                    onCheckedChange = { lock.setBio(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Teal),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${secretName(type)} 바꾸기",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Palette.TealDark,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { checkToChange = type }.padding(vertical = 8.dp),
            )
        }
    }
    if (choose) {
        AlertDialog(
            onDismissRequest = { choose = false },
            title = { Text("어떻게 잠글까요?") },
            text = { Text("지문은 잠금을 켠 뒤 따로 켤 수 있어요.", fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { choose = false; setupType = P }) { Text("패턴") } },
            dismissButton = { TextButton(onClick = { choose = false; setupType = N }) { Text("PIN 4자리") } },
        )
    }
    setupType?.let { t ->
        SecretSetupDialog(
            type = t,
            onDone = { code -> if (t == P) lock.setPattern(code) else lock.setPin(code); setupType = null },
            onDismiss = { setupType = null },
        )
    }
    if (checkToOff) {
        SecretCheckDialog("잠금 끄기", onOk = { lock.disable(); checkToOff = false }, onDismiss = { checkToOff = false })
    }
    checkToChange?.let { t ->
        SecretCheckDialog(
            if (t == type) "${secretName(type)} 바꾸기" else "${secretName(t)}으로 바꾸기",
            onOk = { checkToChange = null; setupType = t },
            onDismiss = { checkToChange = null },
        )
    }
}
