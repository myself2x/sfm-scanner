package kr.sfm.scanner.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.sfm.scanner.AppState
import kr.sfm.scanner.Screen
import kr.sfm.scanner.data.Session
import kr.sfm.scanner.data.WorkType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StartScreen(app: AppState) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("start", Context.MODE_PRIVATE) }
    var type by remember { mutableStateOf(WorkType.valueOf(prefs.getString("type", WorkType.INVENTORY.name)!!)) }
    var worker by remember { mutableStateOf(prefs.getString("worker", "")!!) }
    var boxMode by remember { mutableStateOf(prefs.getBoolean("boxMode", true)) }
    var strict by remember { mutableStateOf(prefs.getBoolean("strict", true)) }
    var deleting by remember { mutableStateOf<Session?>(null) }
    var resuming by remember { mutableStateOf<Session?>(null) }
    var askNew by remember { mutableStateOf<Boolean?>(null) } // 진행 중 작업이 있을 때 새 작업 확인 (값 = goImport)

    fun start(goImport: Boolean) {
        prefs.edit().putString("type", type.name).putString("worker", worker)
            .putBoolean("boxMode", boxMode).putBoolean("strict", strict).apply()
        val s = app.newSession(type, worker, boxMode)
        s.strictFormat = strict
        app.commit()
        app.screen = if (goImport) Screen.IMPORT else Screen.SCAN
    }

    val current = app.inProgress
    fun requestStart(goImport: Boolean) {
        if (current != null) askNew = goImport else start(goImport)
    }
    fun resume(s: Session) { app.open(s.id); app.screen = Screen.SCAN }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = C.ink, unfocusedTextColor = C.ink,
        focusedBorderColor = C.blue, unfocusedBorderColor = C.border,
        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
    )

    Column(
        Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SFM 스캐너", color = C.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("v${kr.sfm.scanner.BuildConfig.VERSION_NAME}", color = C.muted2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            // 스캐너 상태: 회색 점 = 연결 안 됨, 초록 점 = 연결됨
            var scannerInfo by remember { mutableStateOf(false) }
            Row(
                Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).clickable { scannerInfo = true }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Bluetooth, null, tint = C.text2, modifier = Modifier.size(15.dp))
                Text(" 스캐너 ", color = C.text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (app.scannerConnected) Color(0xFF12A150) else Color(0xFFB8BEC6)))
            }
            if (scannerInfo) AlertDialog(
                onDismissRequest = { scannerInfo = false },
                title = { Text(if (app.scannerConnected) "스캐너 연결됨" else "스캐너 연결 안 됨") },
                text = { Text(if (app.scannerConnected) "블루투스 스캐너가 연결되어 있어요. 찍으면 바로 기록됩니다." else "블루투스 스캐너를 폰 블루투스 설정에서 연결하면 점이 초록색으로 바뀝니다. 카메라만으로도 쓸 수 있어요.") },
                confirmButton = { TextButton(onClick = { scannerInfo = false }) { Text("확인") } },
            )
            Spacer(Modifier.width(6.dp))
            DataButton(app)
        }

        BigButton("출고 대조 (PC 연결 · 데모)", Modifier.fillMaxWidth(), bg = C.blue, icon = Icons.Filled.PhotoCamera, height = 60.dp) {
            app.online.worker = worker
            app.screen = Screen.ONLINE
        }
        current?.let { cur ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.ink).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("진행 중인 작업", color = Color(0xFF19C37D), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(cur.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                val boxes = cur.boxes.count { cur.boxQty(it.no) > 0 }
                Text(
                    (if (cur.boxMode) "${cur.currentBox}번 박스 진행 중 · 박스 ${boxes}개 · " else "") + "${cur.totalQty()}개 · ${cur.worker}",
                    color = C.muted, fontSize = 13.sp,
                )
                BigButton("이어서 하기", Modifier.fillMaxWidth(), bg = C.blue, icon = Icons.Filled.PlayArrow) { resume(cur) }
            }
        }
        Text("새 작업", color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp, start = 2.dp))

        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("작업 종류", color = C.text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                WorkType.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { t ->
                            val on = t == type
                            Text(
                                t.label,
                                color = if (on) C.blue else Color(0xFF3A414A),
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (on) C.blueSoft else Color.White)
                                    .border(1.5.dp, if (on) C.blue else C.border, RoundedCornerShape(12.dp))
                                    .clickable { type = t }.padding(top = 12.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        Card {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(worker, { worker = it }, label = { Text("작업자") }, singleLine = true, colors = fieldColors,
                    textStyle = TextStyle(fontSize = 16.sp), modifier = Modifier.fillMaxWidth())
                ToggleRow("박스별로 나눠 찍기", "박스 완료 → 다음 박스", boxMode) { boxMode = it }
                ToggleRow("EPMA 코드 형식만 받기", "15자리 단품코드가 아니면 무시·경고", strict) { strict = it }
            }
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.5f))
                .border(1.5.dp, Color(0xFFAEB5BE), RoundedCornerShape(18.dp)).clickable { requestStart(goImport = true) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.ContentPaste, null, tint = C.blue, modifier = Modifier.size(24.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("대조 목록 먼저 넣고 시작", color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("엑셀·PDF·붙여넣기 — 나중에 넣어도 됩니다", color = C.text2, fontSize = 12.sp)
            }
        }

        BigButton("새 작업 시작", Modifier.fillMaxWidth(), icon = Icons.Filled.PhotoCamera, height = 60.dp) { requestStart(goImport = false) }

        // 아무것도 찍지 않은 빈 작업은 목록에서 숨김
        val list = app.sessions.filter { it.records.isNotEmpty() || it.expected.isNotEmpty() }
        if (list.isNotEmpty()) {
            Text("최근 작업 (작업별 · 박스 여러 개 포함)", color = C.text2, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.KOREA)
            list.take(15).forEach { s ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
                        .clickable { resuming = s }.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.label, color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(6.dp))
                            if (s.finished) Chip("완료", C.greenSoft, C.greenText) else Chip("진행 중", C.blueSoft, C.blue)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (s.boxMode) {
                                Chip("박스 ${s.boxes.count { s.boxQty(it.no) > 0 }}개", C.ink, Color.White)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("${s.totalQty()}개 · ${fmt.format(Date(s.createdAt))} · ${s.worker}", color = C.text2, fontSize = 12.sp)
                        }
                    }
                    TextButton(onClick = { deleting = s }) { Icon(Icons.Filled.Delete, "삭제", tint = C.text2) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    resuming?.let { s ->
        AlertDialog(
            onDismissRequest = { resuming = null },
            title = { Text(if (s.finished) "완료된 작업을 다시 열까요?" else "이 작업을 이어서 할까요?") },
            text = { Text("${s.label} · ${s.worker}\n지금까지 ${s.totalQty()}개 기록. 새 기록은 이 작업에 더해집니다." + if (s.finished) "\n다시 열면 \"진행 중\"으로 바뀝니다." else "") },
            confirmButton = { TextButton(onClick = { resume(s); resuming = null }) { Text("이어서 하기") } },
            dismissButton = { TextButton(onClick = { resuming = null }) { Text("취소") } },
        )
    }

    askNew?.let { goImport ->
        val cur = current
        AlertDialog(
            onDismissRequest = { askNew = null },
            title = { Text("진행 중인 작업이 있어요") },
            text = {
                Text(
                    "${cur?.label} (${cur?.totalQty()}개)\n" +
                        "이어서 하면 그 작업의 다음 박스에 기록되고, 새로 시작하면 1번 박스부터 새 작업이 만들어집니다. 기존 작업은 그대로 남아요."
                )
            },
            confirmButton = { TextButton(onClick = { askNew = null; start(goImport) }) { Text("새로 시작") } },
            dismissButton = {
                TextButton(onClick = { askNew = null; cur?.let { resume(it) } }) { Text("이어서 하기") }
            },
        )
    }

    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("작업 삭제") },
            text = { Text("${s.label} (${s.totalQty()}개) 기록을 삭제할까요? 되돌릴 수 없습니다. 필요하면 먼저 엑셀로 내보내세요.") },
            confirmButton = { TextButton(onClick = { app.deleteSession(s.id); deleting = null }) { Text("삭제", color = C.red) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } },
        )
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = C.text2, fontSize = 12.sp)
        }
        Switch(value, onChange)
    }
}

/** 첫 화면 [데이터] 버튼: 평소엔 아이콘+글자만, 목록이 없거나 오래되면 표시가 붙음 */
@Composable
private fun DataButton(app: AppState) {
    app.productsRev
    val p = app.products
    val empty = p.isEmpty()
    val stale = p.isStale()
    val warn = Color(0xFFE8590C)
    Row(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(Color.White)
            .border(1.5.dp, if (empty || stale) warn else C.blue, RoundedCornerShape(20.dp))
            .clickable { app.openData(Screen.START, autoPick = empty) }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (empty) Box(Modifier.padding(end = 5.dp).size(8.dp).clip(RoundedCornerShape(4.dp)).background(warn))
        Icon(Icons.Filled.Storage, null, tint = if (empty || stale) warn else C.blue, modifier = Modifier.size(16.dp))
        Text(
            when { stale -> " 갱신 필요"; else -> " 데이터" },
            color = if (empty || stale) warn else C.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        )
    }
}
