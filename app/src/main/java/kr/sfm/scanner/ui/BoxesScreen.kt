package kr.sfm.scanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.sfm.scanner.AppState
import kr.sfm.scanner.Screen
import kr.sfm.scanner.data.Box as WorkBox
import kr.sfm.scanner.data.SlipSource
import kr.sfm.scanner.domain.Compare

@Composable
fun BoxesScreen(app: AppState) {
    val s = app.session ?: return
    app.rev
    var picked by remember { mutableStateOf<WorkBox?>(null) }
    BackHandler { app.screen = Screen.SCAN }

    val used = s.boxes.filter { s.boxQty(it.no) > 0 || it.no == s.currentBox }
    val slipSummaries = if (Compare.hasSlips(s)) Compare.bySlip(s) else emptyList()
    val unscanned = slipSummaries.filter { it.unscanned }

    Column(Modifier.fillMaxSize().background(C.ground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LightHeader(
            if (s.boxMode) "박스 ${used.size}개 · ${s.totalQty()}개" else "기록 ${s.totalQty()}개",
            "${s.type.label} · ${s.place}",
            onBack = { app.screen = Screen.SCAN },
        )

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.ink).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (s.expected.isEmpty()) Icons.Filled.ContentPaste else Icons.Filled.Check, null,
                tint = if (s.expected.isEmpty()) C.muted else Color(0xFF19C37D))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (s.expected.isEmpty()) {
                    Text("대조 목록 없음", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("EPMA 내역을 넣으면 전표와 자동 매칭", color = C.muted, fontSize = 12.sp)
                } else {
                    val slips = s.expected.map { it.slip }.filter { it.isNotEmpty() }.distinct().size
                    Text("대조 목록 · ${s.expectedSource}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        (if (slips > 0) "전표 ${slips}개 · " else "") + "${s.expected.map { it.code }.distinct().size}종 · ${s.expected.sumOf { it.qty }}개",
                        color = C.muted, fontSize = 12.sp,
                    )
                }
            }
            Text(
                if (s.expected.isEmpty()) "넣기" else "다시 넣기", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.ctrl).clickable { app.screen = Screen.IMPORT }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(used, key = { it.no }) { b -> BoxRow(app, b) { picked = b } }
            if (unscanned.isNotEmpty()) {
                items(unscanned, key = { "u" + it.slip }) { u ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("미조사 전표", color = C.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(u.slip, color = C.red, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text("짝이 맞는 박스 없음\n예정 ${u.expected}개", color = C.text2, fontSize = 12.sp)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.boxMode) {
                val next = s.boxes.maxOf { it.no } + 1
                BigButton("${next}번 박스 시작", Modifier.weight(1f), bg = Color.White, fg = C.ink, icon = Icons.Filled.Inventory2) {
                    app.finishBox(); app.screen = Screen.SCAN
                }
            }
            BigButton("엑셀 내보내기", Modifier.weight(1f), bg = C.blue, icon = Icons.Filled.FileDownload) { app.screen = Screen.EXPORT }
        }
    }

    picked?.let { b -> BoxDialog(app, b) { picked = null } }
}

@Composable
private fun BoxRow(app: AppState, b: WorkBox, onClick: () -> Unit) {
    val s = app.session ?: return
    val recs = s.boxRecords(b.no)
    val (chipBg, chipFg, chip) = when {
        b.no == s.currentBox && !b.done -> Triple(C.ground, Color(0xFF3A414A), "작업 중")
        b.slipSource == SlipSource.MANUAL -> Triple(C.greenSoft, C.greenText, "확정")
        b.slipSource == SlipSource.AUTO -> Triple(C.blueSoft, C.blue, "자동 매칭")
        b.slipSource == SlipSource.CHECK -> Triple(C.amberSoft, C.amberText, "확인 필요")
        else -> Triple(C.ground, Color(0xFF3A414A), "완료")
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .then(if (b.slipSource == SlipSource.CHECK) Modifier.background(Color.White) else Modifier)
            .clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.ink), contentAlignment = Alignment.Center) {
                Text("${b.no}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("${recs.sumOf { it.qty }}개 · ${recs.map { it.code }.distinct().size}종", color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Chip(chip, chipBg, chipFg)
            }
            if (b.slip.isNotEmpty()) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(b.slip + if (b.slipSource == SlipSource.CHECK) " ?" else "", color = C.ink, fontFamily = Mono, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (b.slipSource != SlipSource.MANUAL) Text("일치 ${b.matchPct}%", color = C.text2, fontSize = 12.sp)
                }
            } else Text("—", color = C.text2)
        }
        if (b.slipSource == SlipSource.CHECK && b.candidates.size > 1) {
            Text(
                "후보가 비슷해요 — " + b.candidates.joinToString(", ") { "${it.first}(${it.second}%)" } + ". 눌러서 직접 고르기",
                color = C.amberText, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().background(C.amberSoft, RoundedCornerShape(10.dp)).padding(8.dp),
            )
        }
    }
}

@Composable
private fun BoxDialog(app: AppState, b: WorkBox, onClose: () -> Unit) {
    val s = app.session ?: return
    var manual by remember { mutableStateOf(b.slip) }
    val slips = s.expected.map { it.slip }.filter { it.isNotEmpty() }.distinct()
    val recs = s.boxRecords(b.no).groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${b.no}번 박스") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.boxMode) {
                    Text("전표 지정", fontWeight = FontWeight.Bold)
                    val ordered = b.candidates.map { it.first } + slips.filter { sl -> b.candidates.none { it.first == sl } }
                    ordered.take(8).forEach { sl ->
                        val pct = b.candidates.firstOrNull { it.first == sl }?.second
                        Text(
                            sl + (pct?.let { "  ($it%)" } ?: ""), fontFamily = Mono,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(if (sl == b.slip) C.blueSoft else C.ground)
                                .clickable { app.setBoxSlip(b.no, sl); onClose() }.padding(10.dp),
                            color = C.ink,
                        )
                    }
                    OutlinedTextField(manual, { manual = it.trim() }, label = { Text("전표번호 직접 입력") }, singleLine = true)
                }
                Text(
                    "이 박스 기록 보기 (찍은 순서 · 수정·삭제) ›", color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.ink)
                        .clickable { app.recordsBox = b.no; onClose(); app.screen = Screen.RECORDS }.padding(12.dp),
                )
                Text("코드별 합계 (${recs.values.sum()}개)", fontWeight = FontWeight.Bold)
                recs.toSortedMap().forEach { (code, q) ->
                    Row { Text(code, fontFamily = Mono, modifier = Modifier.weight(1f)); Text("$q") }
                }
            }
        },
        confirmButton = {
            Row {
                if (s.boxMode && manual != b.slip) TextButton(onClick = { app.setBoxSlip(b.no, manual); onClose() }) { Text("전표 저장") }
                TextButton(onClick = { app.selectBox(b.no); onClose(); app.screen = Screen.SCAN }) { Text("이 박스 이어서 찍기") }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("닫기") } },
    )
}
