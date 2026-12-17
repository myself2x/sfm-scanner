package kr.sfm.scanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.sfm.scanner.AppState
import kr.sfm.scanner.domain.EpmaCode
import kr.sfm.scanner.domain.Handwriting

private val RedCell = Color(0xFFFFD6D9)
private val RedInk = Color(0xFFB3261E)

/**
 * 손글씨 결과: 늘 한 줄(15칸) 고정. 후보 목록을 펼치지 않음.
 * 확신이 낮은 글자만 연한 빨강, 누르면 그 자리에 올 수 있는 글자만 있는 작은 자판.
 */
@Composable
fun HandPanel(app: AppState, result: Handwriting.Result) {
    var chars by remember(result) { mutableStateOf(result.chars.copyOf()) }
    var red by remember(result) { mutableStateOf(result.red.copyOf()) }
    var sel by remember(result) { mutableStateOf(red.indexOfFirst { it }.takeIf { it >= 0 }) }
    var allKeys by remember(result) { mutableStateOf(false) }

    fun put(c: Char) {
        val i = sel ?: return
        chars = chars.copyOf().also { it[i] = c }
        red = red.copyOf().also { it[i] = false }
        allKeys = false
        // 다음 빨간 글자로 이동
        sel = (i + 1 until chars.size).firstOrNull { red[it] } ?: red.indexOfFirst { it }.takeIf { it >= 0 }
    }

    val code = String(chars)
    val redLeft = red.count { it }

    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(C.panel).border(2.dp, if (redLeft > 0) C.amber else C.green, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("손글씨 결과", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(
                when (result.basis) {
                    "규칙" -> "목록 없이 규칙만"
                    else -> "${result.basis}와 대조"
                },
                color = C.muted, fontSize = 11.sp,
                modifier = Modifier.background(C.ctrl, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (redLeft > 0) "빨간 글자 ${redLeft}개 · 눌러서 고치기" else "확인 완료",
                color = if (redLeft > 0) Color(0xFFFFB3B8) else C.green, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            )
        }

        // 15칸 한 줄 (BX · E2M · 30003 · A14 · 34 구간 사이를 조금 띄움)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in chars.indices) {
                if (i == 2 || i == 5 || i == 10 || i == 13) Spacer(Modifier.width(3.dp))
                val isRed = red[i]
                val isSel = sel == i
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(6.dp))
                        .background(if (isRed) RedCell else Color.White)
                        .border(if (isSel) 2.5.dp else 0.dp, if (isSel) C.blue else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable { sel = i; allKeys = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        chars[i].toString(), color = if (isRed) RedInk else C.ink,
                        fontFamily = Mono, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        val desc = if ('?' !in code) EpmaCode.describe(code) else emptyList()
        if (desc.isNotEmpty()) Text(desc.joinToString("  ·  "), color = C.muted, fontSize = 11.sp, maxLines = 1)
        if (result.ties > 1) Text("목록에서 비슷한 코드가 ${result.ties}개 — 빨간 자리를 확인해 주세요", color = C.amber, fontSize = 11.sp)

        // 자리별 자판
        sel?.let { i ->
            val keys = if (allKeys) "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ" else Handwriting.keysFor(i)
            Text("${i + 1}번째 자리에 올 수 있는 글자", color = C.muted2, fontSize = 11.sp)
            val perRow = if (keys.length <= 10) keys.length.coerceAtLeast(3) else 9
            keys.chunked(perRow).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { k ->
                        Text(
                            k.toString(), color = if (k == chars[i]) Color.White else Color.White,
                            fontFamily = Mono, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (k == chars[i]) C.blue else C.ctrl).clickable { put(k) }.padding(top = 8.dp),
                        )
                    }
                    repeat(perRow - row.length) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (!allKeys && keys.length < 36) {
                Text(
                    "다른 글자도 보기", color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { allKeys = true }.padding(vertical = 4.dp),
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("다시 찍기", Modifier.weight(1f), bg = C.ctrl, height = 48.dp) { app.handResult = null }
            BigButton("확정", Modifier.weight(1.4f), bg = C.blue, height = 48.dp, enabled = '?' !in code) {
                app.confirmHandwriting(code)
            }
        }
    }
}
