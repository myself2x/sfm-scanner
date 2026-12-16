package kr.sfm.scanner.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.sfm.scanner.AppState
import kr.sfm.scanner.Screen
import kr.sfm.scanner.io.ExpectedImport
import kr.sfm.scanner.io.ImportResult

@Composable
fun ImportScreen(app: AppState) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<ImportResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pasteMode by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }

    fun back() { app.screen = Screen.SCAN }
    BackHandler { back() }

    fun load(uri: android.net.Uri) {
        busy = true; error = null; pasteMode = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { ExpectedImport.fromUri(ctx, uri) } }
            busy = false
            r.onSuccess { result = it }.onFailure { error = "파일을 읽지 못했어요: ${it.message ?: it.javaClass.simpleName}" }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) load(uri) }

    LaunchedEffect(app.pendingImportUri) {
        app.pendingImportUri?.let { load(it); app.pendingImportUri = null }
    }

    Column(
        Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LightHeader("대조 목록 넣기", "출고 전 검사 · 반품 조사 · 재고 대조", onBack = ::back)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceButton(Icons.Filled.Description, "파일 불러오기", "엑셀 · PDF", Modifier.weight(1f)) {
                picker.launch(arrayOf(
                    "application/pdf",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "text/*", "application/octet-stream",
                ))
            }
            SourceButton(Icons.Filled.ContentPaste, "붙여넣기", "엑셀에서 복사", Modifier.weight(1f)) {
                pasteMode = true; result = null
                pasteText = clipboard.getText()?.text.orEmpty()
            }
            SourceButton(Icons.Filled.Share, "공유로 받기", "카톡·메일에서", Modifier.weight(1f)) {
                error = "카톡·메일·내 파일에서 파일을 길게 눌러 \"공유\" → SFM 스캐너를 고르면 여기로 들어옵니다."
            }
        }

        if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("  읽는 중…", color = C.ink)
        }
        error?.let { Text(it, color = C.text2, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp)) }

        if (pasteMode) {
            Card {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("엑셀에서 복사한 내용을 붙여넣으세요 (제품코드·수량, 전표번호는 선택)", color = C.text2, fontSize = 12.sp)
                    OutlinedTextField(
                        pasteText, { pasteText = it }, modifier = Modifier.fillMaxWidth().height(180.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = C.ink, unfocusedTextColor = C.ink),
                    )
                    BigButton("읽기", Modifier.fillMaxWidth(), enabled = pasteText.isNotBlank()) {
                        result = ExpectedImport.fromText(pasteText); pasteMode = false
                    }
                }
            }
        }

        result?.let { r -> ResultCard(r) }

        if (app.session?.expected?.isNotEmpty() == true && result == null) {
            Text(
                "지금 넣어진 목록: ${app.session?.expectedSource} · ${app.session?.expected?.sumOf { it.qty }}개",
                color = C.text2, fontSize = 13.sp,
            )
            BigButton("목록 지우기", Modifier.fillMaxWidth(), bg = Color.White, fg = C.red) { app.clearExpected() }
        }

        Text(
            "제목 줄은 건너뛰고, 같은 코드는 합치고, 품명·금액 칸은 무시합니다. 출고번호·전표번호 칸이 있으면 전표별로 나눠요.",
            color = C.text2, fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp),
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("다시 넣기", Modifier.weight(1f), bg = Color.White, fg = C.ink) { result = null; error = null }
            BigButton("확인하고 저장", Modifier.weight(2f), enabled = result?.lines?.isNotEmpty() == true) {
                val r = result ?: return@BigButton
                app.setExpected(r.lines, r.source)
                app.toast = "대조 목록 저장: ${r.kinds}종 · ${r.total}개"
                back()
            }
        }
    }
}

@Composable
private fun SourceButton(icon: ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.5.dp, C.border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = C.ink, modifier = Modifier.size(22.dp))
        Text(title, color = C.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(sub, color = C.text2, fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ResultCard(r: ImportResult) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    r.kind.take(4), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(if (r.kind == "PDF") C.red else C.greenText, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 10.dp),
                )
                Text("  ${r.source}", color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stat(Modifier.weight(1f), "${r.slips.size}", "전표")
                Stat(Modifier.weight(1f), "${r.kinds}", "종류")
                Stat(Modifier.weight(1f), "${r.total}", "총수량")
                Stat(Modifier.weight(1f), "${r.badCodes.size}", "형식 오류", bad = r.badCodes.isNotEmpty())
            }
            if (r.lines.isEmpty()) {
                Text("제품코드를 찾지 못했어요. 파일 형식이나 붙여넣은 내용을 확인해 주세요.", color = C.red, fontSize = 13.sp)
            }
            r.lines.take(10).forEach { l ->
                Row {
                    Text(l.code, color = C.ink, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (l.slip.isNotEmpty()) Text(l.slip + "  ", color = C.text2, fontSize = 12.sp)
                    Text("${l.qty}", color = C.ink, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (r.lines.size > 10) Text("외 ${r.lines.size - 10}줄", color = C.text2, fontSize = 12.sp)
            if (r.badCodes.isNotEmpty()) {
                Text("형식 오류: " + r.badCodes.take(5).joinToString(", "), color = C.red, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Stat(modifier: Modifier, value: String, label: String, bad: Boolean = false) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).background(if (bad) C.redSoft else Color(0xFFF6F7F8)).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = if (bad) C.red else C.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, color = if (bad) C.red else C.text2, fontSize = 11.sp)
    }
}
