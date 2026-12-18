package com.gagyebu.app.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagyebu.app.drive
import com.gagyebu.app.sync.DriveSync
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 더보기 맨 위: 구글 계정 연결 → 구글 드라이브 자동 백업.
 * 처음 연결할 때 드라이브에 백업이 있으면 불러올지, 이 폰 내용으로 덮어쓸지 묻는다.
 */
@Composable
fun GoogleBackupCard() {
    val context = LocalContext.current
    val drive = context.drive
    val s by drive.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var remote by remember { mutableStateOf<DriveSync.Remote?>(null) }
    var confirmRestore by remember { mutableStateOf<DriveSync.Remote?>(null) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    // 허락을 받은 뒤: 드라이브에 백업이 있는지 보고, 없으면 바로 첫 백업
    fun afterAuthorized(result: AuthorizationResult) {
        scope.launch {
            checking = true
            try {
                drive.onAuthorized(result)
                val token = result.accessToken
                val found = drive.peekRemote(token)
                if (found == null) {
                    drive.enableAuto()
                    val ok = drive.backupNow(token)
                    toast(if (ok) "구글 드라이브에 첫 백업을 했어요" else "연결은 됐는데 백업하지 못했어요")
                } else {
                    remote = found
                }
            } catch (e: Exception) {
                toast("구글 연결에 실패했어요: ${e.message ?: "알 수 없는 오류"}")
            } finally {
                checking = false
            }
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            runCatching { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(res.data) }
                .onSuccess { afterAuthorized(it) }
                .onFailure { toast("구글 연결에 실패했어요") }
        } else {
            toast("구글 연결을 취소했어요")
        }
    }

    fun connect() {
        Identity.getAuthorizationClient(context).authorize(DriveSync.request())
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    afterAuthorized(r)
                }
            }
            .addOnFailureListener { e -> toast("구글 연결에 실패했어요: ${e.message ?: ""}") }
    }

    WhiteCard(Modifier.padding(horizontal = 16.dp), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Palette.TealSoft),
                contentAlignment = Alignment.Center,
            ) { Text("☁️", fontSize = 20.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (s.connected) "구글 드라이브에 백업 중" else "구글 계정 연결",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    when {
                        !s.connected -> "폰을 바꾸거나 앱을 지워도 내역이 그대로 남아요"
                        else -> s.email ?: "연결됨"
                    },
                    fontSize = 12.sp,
                    color = Palette.Muted,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (!s.connected) {
            Button(
                onClick = { connect() },
                enabled = !checking,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (checking) "연결하는 중…" else "구글 계정으로 연결하기") }
            Spacer(Modifier.height(8.dp))
            Text(
                "내 구글 드라이브의 앱 전용 숨은 공간에 저장돼요. 다른 사람이나 다른 앱은 볼 수 없고, 저희 서버로 보내지 않아요.",
                fontSize = 12.sp,
                color = Palette.Muted,
            )
            return@WhiteCard
        }

        if (s.needsReconnect) {
            Text("구글 연결이 끊겼어요. 다시 연결하면 백업이 이어져요.", fontSize = 13.sp, color = Palette.Orange)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { connect() },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) { Text("다시 연결하기") }
            Spacer(Modifier.height(8.dp))
        }

        Text(
            when {
                s.busy -> "백업하는 중…"
                s.lastBackupAt > 0 -> "마지막 백업 ${backupTime(s.lastBackupAt)}"
                else -> "아직 백업 전이에요"
            } + if (s.auto) " · 내역이 바뀌면 자동으로 백업" else "",
            fontSize = 13.sp,
            color = Palette.Sub,
        )
        s.lastError?.let { Text(it, fontSize = 12.sp, color = Palette.Orange) }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SmallAction("지금 백업", Modifier.weight(1f), enabled = !s.busy) {
                scope.launch {
                    val ok = drive.backupNow()
                    if (ok) drive.enableAuto()
                    toast(if (ok) "구글 드라이브에 백업했어요" else "백업하지 못했어요")
                }
            }
            SmallAction("불러오기", Modifier.weight(1f), enabled = !s.busy && !checking) {
                scope.launch {
                    checking = true
                    val found = runCatching { drive.peekRemote() }.getOrNull()
                    checking = false
                    if (found == null) toast("드라이브에 백업이 없거나 읽지 못했어요") else confirmRestore = found
                }
            }
            SmallAction("연결 끊기", Modifier.weight(1f)) { confirmDisconnect = true }
        }
    }

    // 처음 연결했는데 드라이브에 백업이 이미 있을 때
    remote?.let { r ->
        AlertDialog(
            onDismissRequest = { remote = null },
            containerColor = Palette.Card,
            title = { Text("드라이브에 백업이 있어요") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${savedLabel(r.savedAt)}에 저장한 백업 · 내역 ${r.items}건", fontWeight = FontWeight.SemiBold)
                    Text("새 폰이면 '불러오기'를 누르세요. 이 폰 내용이 백업 내용으로 바뀌어요.", fontSize = 14.sp)
                    Text("이 폰 내용을 남기려면 '이 폰 내용으로 덮어쓰기'를 누르세요. 드라이브의 예전 백업은 지워져요.", fontSize = 13.sp, color = Palette.Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    remote = null
                    scope.launch {
                        val ok = runCatching { drive.restore(r) }.isSuccess
                        drive.enableAuto()
                        toast(if (ok) "드라이브 백업을 불러왔어요" else "백업을 불러오지 못했어요")
                    }
                }) { Text("불러오기", color = Palette.Teal) }
            },
            dismissButton = {
                TextButton(onClick = {
                    remote = null
                    scope.launch {
                        drive.enableAuto()
                        val ok = drive.backupNow()
                        toast(if (ok) "이 폰 내용으로 백업했어요" else "백업하지 못했어요")
                    }
                }) { Text("이 폰 내용으로 덮어쓰기", color = Palette.Sub) }
            },
        )
    }

    confirmRestore?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            containerColor = Palette.Card,
            title = { Text("드라이브 백업을 불러올까요?") },
            text = { Text("${savedLabel(r.savedAt)}에 저장한 백업(내역 ${r.items}건)으로 지금 폰의 내역·카테고리·설정이 모두 바뀌어요.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    scope.launch {
                        val ok = runCatching { drive.restore(r) }.isSuccess
                        toast(if (ok) "드라이브 백업을 불러왔어요" else "백업을 불러오지 못했어요")
                    }
                }) { Text("불러오기", color = Palette.Orange) }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("취소") } },
        )
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            containerColor = Palette.Card,
            title = { Text("구글 연결을 끊을까요?") },
            text = { Text("자동 백업이 멈춰요. 드라이브에 있는 백업은 그대로 남아서 다시 연결하면 불러올 수 있어요.") },
            confirmButton = {
                TextButton(onClick = { confirmDisconnect = false; drive.disconnect() }) { Text("연결 끊기", color = Palette.Orange) }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun SmallAction(label: String, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        modifier = modifier.height(40.dp),
    ) { Text(label, fontSize = 13.sp, color = if (enabled) Palette.Ink else Palette.Muted) }
}

private fun backupTime(ms: Long): String {
    val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    val hm = t.format(DateTimeFormatter.ofPattern("HH:mm"))
    return if (t.toLocalDate() == LocalDate.now()) "오늘 $hm" else "${t.monthValue}월 ${t.dayOfMonth}일 $hm"
}

/** 백업 안의 exportedAt("2026-12-17T22:10:03") 또는 드라이브 시각을 '12월 17일 22:10'으로 */
private fun savedLabel(raw: String): String = runCatching {
    val t = if (raw.endsWith("Z")) LocalDateTime.ofInstant(Instant.parse(raw), ZoneId.systemDefault()) else LocalDateTime.parse(raw)
    "${t.monthValue}월 ${t.dayOfMonth}일 ${t.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}.getOrDefault(raw.ifBlank { "예전" })
