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
        "0.8.0", "12/30",
        listOf(
            "더보기를 '가계부·설정·정보'로 묶어 짧게 정리했어요. 알림·화면·앱 잠금·백업은 눌러서 들어가요",
            "앱 잠금: PIN 말고 패턴으로도 잠글 수 있어요. 지문은 잠금을 켜면 바로 보이고, 지문이 없는 폰은 등록 방법을 알려줘요",
            "홈 화면 위젯이 앱 홈 예산 카드처럼 바뀌었어요: 하루 권장, 큰 바 안 '% 사용', 오늘선, 저축, 대기함, + 입력",
        ),
    ),
    PatchNote(
        "0.7.2", "12/24",
        listOf(
            "신한 슈퍼SOL처럼 이름에 '은행·카드'가 없는 금융 앱 알림도 읽어요 (SOL·원큐·농협·새마을금고·신협·우체국 등)",
            "'12.24 12:51' 같은 날짜와 '100원 박진선 입출금(4326)' 같은 한 줄 입출금 알림에서 보낸 사람 이름을 읽어요",
            "수입 카테고리도 소분류를 만들 수 있어요 (예: 월급 › 기본급·상여금)",
        ),
    ),
    PatchNote(
        "0.7.1", "12/23",
        listOf(
            "버린 알림: 버린 지 30일 지나면 저절로 지워져요. '버린 알림 비우기'로 한 번에 지울 수도 있어요",
            "카카오페이·네이버페이 결제가 '카카오페이머니'처럼 따로 나뉘지 않고 카드별 보기에서 한 줄로 모여요 (직접 만든 '카카오페이' 카드에도 자동으로 들어가요)",
        ),
    ),
    PatchNote(
        "0.7.0", "12/21",
        listOf(
            "할부: 'N개월' 결제 알림은 매달 나눠 넣어요 (대기함에서 '한 번에'도 고를 수 있어요). 직접 입력에도 할부 개월 선택",
            "앱 잠금: 더보기에서 PIN 4자리(+지문)로 잠가요. 앱을 열거나 30초 넘게 나갔다 오면 물어요",
            "무지출 데이 🌱: 하나도 안 쓴 날을 달력에 새싹으로, '무지출 N일 · M일 연속'도 보여요",
            "달마다 결산 알림: 새 달이 시작되면 지난달을 정리해서 알려줘요 (예산 대비·늘어난 카테고리·무지출·저축)",
            "매달 나가는 돈 찾기: 같은 가게·같은 금액이 여러 달 이어지면 '고정 지출에 넣을까요?' 하고 물어봐요 (식비·카페는 빼고 찾아요)",
        ),
    ),
    PatchNote(
        "0.6.2", "12/21",
        listOf(
            "홈 위 '2026년 12월'을 누르면 달 고르기 창: 연도를 넘기고 달을 눌러 바로 이동해요",
            "카드별 보기: 카드 이름을 누르면 사용한도, 막대를 누르면 그 카드의 그 달 내역",
            "카드가 5장 넘으면 '더 보기'로 전부 펼쳐 볼 수 있어요",
            "카드의 '예산'을 '사용한도'로 이름을 맞췄어요 (카드 화면·통계·알림)",
            "앱을 켜 둔 채 날짜나 달이 바뀌어도, 다시 열면 오늘·새 달로 맞춰져요",
        ),
    ),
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
