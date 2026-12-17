package kr.sfm.scanner.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.sfm.scanner.AppState
import kr.sfm.scanner.SharedItem
import kr.sfm.scanner.io.ExpectedImport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 읽어 들인 상품 코드 목록 (저장 전 확인) */
private data class ProductRead(val source: String, val codes: List<String>, val bad: List<String>)

/**
 * 데이터 메뉴: 모든 작업이 같이 쓰는 데이터.
 * 지금은 상품 코드 목록(손글씨 보정용). 나중에 다른 공용 데이터가 생기면 여기에 추가.
 * 작업마다 쓰는 대조 목록은 각 작업 안에 그대로 둠.
 */
@Composable
fun DataScreen(app: AppState) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    app.productsRev
    val p = app.products
    var read by remember { mutableStateOf<ProductRead?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showList by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var pasteMode by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }

    fun back() { app.dataImport = null; app.screen = app.dataBack }
    BackHandler { back() }

    fun loadRows(item: SharedItem) {
        busy = true; error = null; read = null; pasteMode = false
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val (name, rows) = if (item.uri != null) {
                        val (n, _, rows) = ExpectedImport.readRows(ctx, item.uri)
                        n to rows
                    } else "붙여넣기" to ExpectedImport.textRows(item.text.orEmpty())
                    val (codes, bad) = ExpectedImport.codesOnly(rows)
                    ProductRead(name, codes, bad)
                }
            }
            busy = false
            r.onSuccess { read = it }.onFailure { error = "파일을 읽지 못했어요: ${it.message ?: it.javaClass.simpleName}" }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadRows(SharedItem(uri, null))
    }
    fun pick() = picker.launch(arrayOf(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/pdf", "text/*", "application/octet-stream",
    ))

    LaunchedEffect(app.dataImport) { app.dataImport?.let { loadRows(it); app.dataImport = null } }
    LaunchedEffect(app.dataAutoPick) { if (app.dataAutoPick) { app.dataAutoPick = false; pick() } }

    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA)

    Column(
        Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LightHeader("데이터", "모든 작업이 같이 쓰는 데이터", onBack = ::back)

        // ---------- 상품 코드 목록 ----------
        Card(borderColor = C.blue) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("상품 코드 목록", color = C.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    when {
                        p.isEmpty() -> Chip("없음", C.amberSoft, C.amberText)
                        p.isStale() -> Chip("갱신 필요 · ${p.ageDays()}일 전", C.amberSoft, C.amberText)
                        else -> Chip("최신", C.greenSoft, C.greenText)
                    }
                }
                if (p.isEmpty()) {
                    Text("아직 넣은 목록이 없어요", color = C.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("EPMA에서 받은 단품코드 엑셀을 넣으면 손글씨 코드를 더 정확하게 읽어요.", color = C.text2, fontSize = 13.sp)
                } else {
                    Text("${"%,d".format(p.count)}건", color = C.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("${fmt.format(Date(p.loadedAt))} 갱신 · ${p.source}", color = C.text2, fontSize = 13.sp)
                    Text("앱 전체 공용 · 손글씨 코드를 읽을 때 비교용", color = C.text2, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(if (p.isEmpty()) "엑셀로 넣기" else "엑셀로 갱신", Modifier.weight(1.3f), icon = Icons.Filled.Refresh, height = 50.dp) { pick() }
                    BigButton("목록 보기", Modifier.weight(1f), bg = Color.White, fg = C.ink, icon = Icons.Filled.List, height = 50.dp, enabled = !p.isEmpty()) {
                        showList = !showList
                    }
                }
                Text(
                    "붙여넣기로 넣기", color = C.blue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        pasteMode = true; read = null; pasteText = clipboard.getText()?.text.orEmpty()
                    }.padding(vertical = 4.dp),
                )
            }
        }

        if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("  읽는 중…", color = C.ink)
        }
        error?.let { Text(it, color = C.red, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp)) }

        if (pasteMode) Card {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("엑셀에서 단품코드 칸을 복사해 붙여넣으세요", color = C.text2, fontSize = 12.sp)
                OutlinedTextField(
                    pasteText, { pasteText = it }, modifier = Modifier.fillMaxWidth().height(160.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = C.ink, unfocusedTextColor = C.ink),
                )
                BigButton("읽기", Modifier.fillMaxWidth(), icon = Icons.Filled.ContentPaste, enabled = pasteText.isNotBlank()) {
                    loadRows(SharedItem(null, pasteText))
                }
            }
        }

        // ---------- 읽은 결과 확인 → 저장 ----------
        read?.let { r ->
            Card(borderColor = if (r.codes.isEmpty()) C.red else C.green) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.source, color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${"%,d".format(r.codes.size)}건 읽음", color = C.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "  ·  형식 오류 ${r.bad.size}건", color = if (r.bad.isEmpty()) C.text2 else C.red,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                    if (r.bad.isNotEmpty()) Text("형식 오류(저장 안 함): " + r.bad.take(5).joinToString(", "), color = C.red, fontSize = 12.sp)
                    if (r.codes.isEmpty()) {
                        Text("단품코드를 찾지 못했어요. 파일에 \"단품코드\" 칸이 있는지 확인해 주세요.", color = C.red, fontSize = 13.sp)
                    } else {
                        r.codes.take(5).forEach { Text(it, color = C.ink, fontFamily = Mono, fontSize = 13.sp) }
                        if (!p.isEmpty()) Text("저장하면 지금 목록(${"%,d".format(p.count)}건)을 이 목록으로 바꿔요.", color = C.text2, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BigButton("취소", Modifier.weight(1f), bg = Color.White, fg = C.ink, height = 50.dp) { read = null }
                        BigButton("저장", Modifier.weight(2f), height = 50.dp, enabled = r.codes.isNotEmpty()) {
                            app.saveProducts(r.codes, r.source)
                            read = null
                        }
                    }
                }
            }
        }

        // ---------- 목록 보기 ----------
        if (showList && !p.isEmpty()) Card {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    query, { query = it.uppercase() }, placeholder = { Text("코드 검색 (일부만 넣어도 됨)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = C.ink, unfocusedTextColor = C.ink),
                )
                val q = query.filter { it.isLetterOrDigit() }
                val all = remember(app.productsRev) { p.codes().sorted() }
                val hits = if (q.isEmpty()) all else all.filter { q in it }
                Text("${"%,d".format(hits.size)}건" + if (hits.size > 100) " · 앞 100건만 보여요" else "", color = C.text2, fontSize = 12.sp)
                hits.take(100).forEach { Text(it, color = C.ink, fontFamily = Mono, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        // ---------- 갱신 기록 ----------
        val hist = p.history
        if (hist.isNotEmpty()) Card {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("갱신 기록", color = C.text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                hist.forEach { (t, n, src) ->
                    Row {
                        Text(fmt.format(Date(t)), color = C.ink, fontSize = 13.sp, modifier = Modifier.width(130.dp))
                        Text("${"%,d".format(n)}건", color = C.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(70.dp))
                        Text(src, color = C.text2, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }

        // ---------- 앞으로 추가될 공용 데이터 ----------
        Text(
            "다른 공용 데이터가 생기면 여기에 추가됩니다.\n작업마다 쓰는 대조 목록(출고 전표 등)은 각 작업 안에서 넣어요.",
            color = C.text2, fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(12.dp),
        )
        Spacer(Modifier.height(12.dp))
    }
}

