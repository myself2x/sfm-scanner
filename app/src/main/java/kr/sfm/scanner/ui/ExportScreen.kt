package kr.sfm.scanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.sfm.scanner.AppState
import kr.sfm.scanner.Screen
import kr.sfm.scanner.domain.Compare
import kr.sfm.scanner.domain.LineStatus
import kr.sfm.scanner.io.ExportIo

@Composable
fun ExportScreen(app: AppState) {
    val ctx = LocalContext.current
    val s = app.session ?: return
    app.rev
    val exporter = ExportIo.exporters.first()
    BackHandler { app.screen = Screen.BOXES }

    Column(
        Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LightHeader("엑셀 내보내기", "${s.type.label} · ${s.worker} · ${s.place}", onBack = { app.screen = Screen.BOXES })

        if (s.expected.isNotEmpty()) {
            val lines = Compare.overall(s)
            val slipSums = if (Compare.hasSlips(s)) Compare.bySlip(s) else emptyList()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stat4(Modifier.weight(1f), if (slipSums.isNotEmpty()) "${slipSums.count { it.ok && it.slip.isNotEmpty() }}" else "${lines.count { it.status == LineStatus.MATCH }}",
                    if (slipSums.isNotEmpty()) "일치 전표" else "일치 코드", C.greenText)
                Stat4(Modifier.weight(1f), "${lines.filter { it.diff < 0 }.sumOf { -it.diff }}", "부족 개수", Color(0xFFB45309))
                Stat4(Modifier.weight(1f), "${lines.filter { it.diff > 0 && it.expected > 0 }.sumOf { it.diff }}", "초과 개수", C.ink)
                Stat4(Modifier.weight(1f), "${lines.filter { it.status == LineStatus.EXTRA }.sumOf { it.scanned }}", "목록 외", C.red)
            }
            Card {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (slipSums.isNotEmpty()) "전표별 대조" else "차이 있는 코드", color = C.text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (slipSums.isNotEmpty()) {
                        slipSums.forEach { sum ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(sum.slip.ifEmpty { "(전표 없음)" }, color = C.ink, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text("박스 ${sum.boxes.joinToString(",").ifEmpty { "—" }}  ", color = C.text2, fontSize = 12.sp)
                                Text("${sum.scanned}/${sum.expected}  ", color = C.ink, fontSize = 13.sp)
                                val (t, c) = when {
                                    sum.unscanned -> "미조사" to C.red
                                    sum.slip.isEmpty() -> "전표 미지정" to C.amberText
                                    sum.ok -> "일치" to C.greenText
                                    else -> "차이" to Color(0xFFB45309)
                                }
                                Text(t, color = c, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        val diff = lines.filter { it.status != LineStatus.MATCH }
                        if (diff.isEmpty()) Text("모두 일치합니다", color = C.greenText, fontWeight = FontWeight.Bold)
                        diff.take(20).forEach { l ->
                            Row {
                                Text(l.code, color = C.ink, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Text("${l.scanned}/${l.expected}  ", color = C.ink, fontSize = 13.sp)
                                Text(l.status.label, color = if (l.status == LineStatus.EXTRA || l.status == LineStatus.UNSCANNED) C.red else Color(0xFFB45309),
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (diff.size > 20) Text("외 ${diff.size - 20}건은 엑셀에서 확인", color = C.text2, fontSize = 12.sp)
                    }
                }
            }
        } else {
            Card {
                Column {
                    Text("${s.records.map { it.code }.distinct().size}종 · ${s.totalQty()}개", color = C.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("박스 ${s.boxes.count { s.boxQty(it.no) > 0 }}개 · 대조 목록 없음", color = C.text2, fontSize = 13.sp)
                }
            }
        }

        Card {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("시트 구성", color = C.text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                val sheets = mutableListOf("박스별 상세", "박스 요약", "전체 합계")
                if (s.expected.isNotEmpty()) sheets += if (Compare.hasSlips(s)) "전표별 대조" else "대조 결과"
                if (s.records.any { it.reason != null }) sheets += "재부착 필요"
                Text(sheets.joinToString("  ·  "), color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("모든 기록에 입력방식(카메라 / 블루투스 / 글자 읽기 / 직접 입력)과 수정 전 코드 포함", color = C.text2, fontSize = 12.sp)
            }
        }

        Row(
            Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("XLSX", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(C.greenText, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 12.dp))
            Text("  " + exporter.fileName(s), color = C.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("폰에 저장", Modifier.weight(1f), bg = Color.White, fg = C.ink, icon = Icons.Filled.FileDownload) {
                val name = runCatching { ExportIo.saveToDownloads(ctx, exporter, s) }.getOrNull()
                app.toast = if (name != null) "다운로드/SFM스캐너 폴더에 저장했어요" else "저장하지 못했어요. 공유로 보내 주세요."
            }
            BigButton("공유", Modifier.weight(1f), icon = Icons.Filled.Share) {
                runCatching { ctx.startActivity(ExportIo.shareIntent(ctx, exporter, s)) }
                    .onFailure { app.toast = "공유하지 못했어요: ${it.message}" }
            }
        }
        BigButton("작업 완료", Modifier.fillMaxWidth(), bg = C.green, icon = Icons.Filled.CheckCircle) { app.finishSession() }
        Text(
            "작업 완료를 누르면 첫 화면의 \"진행 중\"에서 빠지고, 최근 작업 목록에 \"완료\"로 남아요. 나중에 다시 열 수도 있습니다.",
            color = C.text2, fontSize = 12.sp,
        )
    }
}

@Composable
private fun Stat4(modifier: Modifier, value: String, label: String, color: Color) {
    Column(modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(10.dp)) {
        Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(label, color = C.text2, fontSize = 11.sp)
    }
}

@Suppress("unused")
private val unusedSize = Modifier.size(0.dp)
