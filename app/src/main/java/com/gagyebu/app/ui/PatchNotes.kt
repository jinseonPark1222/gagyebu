package com.gagyebu.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagyebu.app.BuildConfig

/** 업데이트 내역 한 버전 */
data class PatchNote(val version: String, val date: String, val items: List<String>)

/**
 * 업데이트 내역. 새 버전을 낼 때마다 맨 위에 추가한다 (웹 체험판 PATCH와 같은 내용).
 */
val PATCH_NOTES = listOf(
    PatchNote(
        "0.6.1", "12/21",
        listOf(
            "홈 예산 카드 새 디자인: 큰 바 안에 '% 사용', 오늘선(오늘까지 지난 날짜 비율)과 비교해 아껴 쓰는지 바로 보여요",
            "예산 카드 오른쪽 위 '카드별' 버튼(누를 때마다 전체 ↔ 카드): 카드별 사용률을 막대로 볼 수 있어요",
            "카드 사용한도와 연동: 한도 있는 카드는 '쓴 돈 / 한도'와 한도 대비 %, 없으면 지출 비중 %",
            "카드 줄을 누르면 그 자리에서 한도를 정하거나 고칠 수 있어요 (카드 화면과 같은 값)",
        ),
    ),
    PatchNote(
        "0.6.0", "12/18",
        listOf(
            "구글 계정 연결: 내 구글 드라이브에 자동 백업 (폰을 바꾸거나 앱을 지워도 그대로)",
            "새 폰에서 연결하면 드라이브 백업을 불러올지 물어봐요",
            "백업은 드라이브의 앱 전용 숨은 공간에만 저장돼요",
        ),
    ),
    PatchNote(
        "0.5.2", "12/17",
        listOf(
            "통계에서 카테고리를 누르면 그 안의 소분류별 도넛으로 나눠 보여요 (내역은 '내역 전체'로)",
            "'이 기간' → '이번 달' (지난달을 보면 '11월'처럼)",
            "달력에서 많이 쓴 날 색을 더 진하게",
        ),
    ),
    PatchNote(
        "0.5.1", "12/17",
        listOf(
            "카드별 지출·예산: 결제 알림의 카드 끝자리로 카드가 자동으로 생겨요",
            "입력할 때 카드를 먼저 고르고 카테고리를 골라요",
            "통계에 '카드별 지출' — 어떤 카드를 많이 쓰는지 보여요",
            "더보기 → 카드: 이름·끝자리·한 달 예산, 카드사 골라서 추가",
            "카드 예산 알림 (기준%·초과 때 한 번씩)",
            "더보기에 업데이트 내역과 버전 표시",
            "화면 모드는 밝게/어둡게 두 가지로",
        ),
    ),
    PatchNote(
        "0.5.0", "12/17",
        listOf(
            "홈이 달력 중심으로 바뀌었어요 (날짜 누르면 그날 내역, '+ 입력'은 그 날짜로)",
            "'내역' → '목록·검색', 전체 기간에서도 찾기",
            "폴드 펼친 화면: 왼쪽 달력·오른쪽 목록, ⇄로 자리 바꾸기",
            "저장·버리기·지우기 뒤 5초 동안 '되돌리기'",
            "카테고리별 한 달 예산",
            "다크 모드 (시스템/밝게/어둡게)",
            "달력에서 많이 쓴 날 색칠 (설정에서 켜기)",
            "홈 화면 위젯 (원할 때만)",
            "소분류 추가: 미용·쇼핑·편의점·여행·교육 등",
            "카테고리 편집에서 키보드가 칸을 가리던 문제 고침",
        ),
    ),
    PatchNote("0.4.2", "12/17", listOf("입력 화면에서 사용처·메모를 누르면 키보드가 칸을 가리던 문제 고침")),
    PatchNote(
        "0.4.1", "12/5",
        listOf(
            "코스트코·스타벅스처럼 자주 가는 곳은 카테고리가 미리 골라져요 (약 430곳)",
            "화면이 밀리지 않고 부드럽게 바뀌어요",
            "계산기는 금액을 눌러야 열려요",
            "한 달 시작일을 달력에서 골라요",
        ),
    ),
    PatchNote(
        "0.4.0", "12/2",
        listOf("내역 화면(검색·카테고리 거르기·달력)", "한 달 시작일(월급날 기준)", "고정 지출·수입", "저축 목표", "백업·되돌리기·엑셀 내보내기", "대기함에서 고쳐서 저장"),
    ),
    PatchNote("0.2.0", "12/2", listOf("예산 알림", "은행 앱 알림 읽기", "새 결제 알림", "업데이트를 지우지 않고 덮어 설치")),
    PatchNote("0.1.0", "12/1", listOf("첫 버전: 결제 알림 → 대기함 → 저장/버리기, 직접 입력, 그래프, 한 달 예산")),
)

/** "0.5.1" > "0.5.0" 비교 */
fun versionNewer(a: String, b: String?): Boolean {
    if (b == null) return true
    val x = a.split(".").map { it.toIntOrNull() ?: 0 }
    val y = b.split(".").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
        if (d != 0) return d > 0
    }
    return false
}

@Composable
private fun PatchBlock(n: PatchNote) {
    Column {
        Row {
            Text("버전 ${n.version}", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(n.date, fontSize = 12.sp, color = Palette.Muted)
        }
        Spacer(Modifier.height(6.dp))
        n.items.forEach { Text("•  $it", fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp)) }
    }
}

/** 더보기 → 업데이트 내역 */
@Composable
fun PatchNotesScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BackTitle("업데이트 내역", onBack)
        Text(
            "지금 버전 ${BuildConfig.VERSION_NAME}",
            fontSize = 13.sp,
            color = Palette.Muted,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(PATCH_NOTES, key = { it.version }) { n ->
                WhiteCard(padding = 16.dp) { PatchBlock(n) }
            }
        }
    }
}

/** 업데이트 뒤 처음 열었을 때 한 번: 그동안 바뀐 점 */
@Composable
fun WhatsNewDialog(sinceVersion: String?, onAll: () -> Unit, onDismiss: () -> Unit) {
    val notes = PATCH_NOTES.filter { versionNewer(it.version, sinceVersion) }.ifEmpty { PATCH_NOTES.take(1) }
        .let { if (sinceVersion == null) it.take(1) else it }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Card,
        title = { Text("${BuildConfig.VERSION_NAME} 업데이트") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) { notes.forEach { PatchBlock(it) } }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("확인") } },
        dismissButton = { TextButton(onClick = onAll) { Text("전체 내역") } },
    )
}
