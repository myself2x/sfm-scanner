package kr.sfm.scanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import kr.sfm.scanner.EntryDraft
import kr.sfm.scanner.Screen
import kr.sfm.scanner.domain.EpmaCode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 기록 보기: 찍은 순서대로 한 줄씩 (박스별 필터, 코드별 합계 전환, 검색, 줄마다 수정·삭제) */
@Composable
fun RecordsScreen(app: AppState) {
    val s = app.session ?: return
    app.rev
    var byCode by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.KOREA) }
    BackHandler { app.screen = Screen.SCAN }

    val box = app.recordsBox
    val inScope = s.records.filter { box == null || it.boxNo == box }
    val q = EpmaCode.normalize(query)
    val shown = inScope.filter { q.isEmpty() || it.code.contains(q) }

    Column(Modifier.fillMaxSize().background(C.ground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LightHeader(
            if (box == null) "전체 기록" else "${box}번 박스 기록",
            "${inScope.size}건 · ${inScope.sumOf { it.qty }}개 · ${inScope.map { it.code }.distinct().size}종",
            onBack = { app.screen = Screen.SCAN },
        )

        if (s.boxMode) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip("전체", box == null) { app.recordsBox = null }
                s.boxes.filter { s.boxQty(it.no) > 0 || it.no == s.currentBox }.forEach { b ->
                    FilterChip("${b.no}번", box == b.no) { app.recordsBox = b.no }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                query, { query = it }, placeholder = { Text("코드 검색") }, singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = C.ink, unfocusedTextColor = C.ink,
                    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                ),
            )
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White).padding(3.dp)) {
                Toggle("찍은 순서", !byCode) { byCode = false }
                Toggle("코드별 합계", byCode) { byCode = true }
            }
        }

        // 찍은 순서(오래된 것 → 최근)로 보여 주고, 처음에는 맨 아래(최근)부터 보이게
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (shown.size - 1).coerceAtLeast(0))
        LazyColumn(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.White), state = listState) {
            if (shown.isEmpty()) {
                item { Text("기록이 없습니다", color = C.text2, modifier = Modifier.padding(20.dp)) }
            }
            if (!byCode) {
                items(shown, key = { it.id }) { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            app.entry = EntryDraft(EntryDraft.Mode.EDIT, r.code, r.qty, r.method, r.id, r.code)
                        }.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.width(48.dp)) {
                            Text("#${app.seqInBox(r)}", color = C.ink, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            if (box == null && s.boxMode) Text("${r.boxNo}번", color = C.text2, fontSize = 10.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                r.code + if (r.qty > 1) "  ×${r.qty}" else "", color = C.ink, fontFamily = Mono,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                fmt.format(Date(r.time)) + " · " + (if (r.editedFrom != null) "${r.method.label}→수정" else r.method.label) +
                                    (r.reason?.let { " · $it" } ?: ""),
                                color = C.text2, fontSize = 11.sp,
                            )
                        }
                        Row(
                            Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(C.redSoft)
                                .clickable { app.deleteRecord(r.id) }.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Delete, null, tint = C.red, modifier = Modifier.size(15.dp))
                            Text(" 삭제", color = C.red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                val grouped = shown.groupBy { it.code }.map { (c, rs) -> c to rs.sumOf { it.qty } }.sortedBy { it.first }
                items(grouped, key = { it.first }) { (code, qty) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(code, color = C.ink, fontFamily = Mono, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("$qty", color = C.ink, fontFamily = Mono, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        app.lastDeleted?.let { (rec, _) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.ink).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("삭제됨 · ${rec.code}", color = Color.White, fontSize = 13.sp, fontFamily = Mono, modifier = Modifier.weight(1f))
                Text(
                    "되돌리기", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.blue).clickable { app.undoDelete() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun FilterChip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.White else C.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) C.ink else Color.White)
            .border(1.dp, if (on) C.ink else C.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun Toggle(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.White else C.text2, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(if (on) C.ink else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 12.dp),
    )
}
