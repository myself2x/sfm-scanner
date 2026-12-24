package kr.sfm.scanner.ui

import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kr.sfm.scanner.AppState
import kr.sfm.scanner.Screen
import kr.sfm.scanner.domain.EpmaCode
import kr.sfm.scanner.online.OnlineState
import kr.sfm.scanner.online.ScanKind
import kr.sfm.scanner.scan.BarcodeAnalyzer
import kr.sfm.scanner.scan.Detection
import java.util.concurrent.Executors

/** 출고 대조: QR 연결 → 차수 선택 → 스캔. 판정은 서버 PC가 함 */
@Composable
fun OnlineScreen(app: AppState, cameraGranted: Boolean, requestCamera: () -> Unit) {
    val o = app.online
    fun back() { if (o.round != null) o.closeRound() else app.screen = Screen.START }
    BackHandler { back() }

    LaunchedEffect(o.message) { o.message?.let { app.toast = it; o.message = null } }
    LaunchedEffect(o.linked, o.round) {
        while (o.linked) { o.refresh(); delay(2000) }
    }

    Column(Modifier.fillMaxSize().background(C.ink).padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.panel).clickable { back() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = Color.White) }
            Text(
                o.round?.let { "출고 대조 · $it" } ?: "출고 대조", color = Color.White, fontSize = 20.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1,
            )
            o.state?.let { Text("${it.done} / ${it.need}", color = if (it.done == it.need) C.green else Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        }
        if (o.offline) {
            Text(
                "연결 끊김 · 지금 찍는 것은 세지 않습니다\n와이파이와 PC를 확인하세요. 연결되면 자동으로 이어집니다.",
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.red).padding(14.dp),
            )
        }
        when {
            !o.linked -> LinkView(o, cameraGranted, requestCamera)
            o.round == null -> RoundsView(app)
            else -> Work(app, cameraGranted, requestCamera, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LinkView(o: OnlineState, cameraGranted: Boolean, requestCamera: () -> Unit) {
    Text("PC 화면의 QR코드를 찍어 주세요", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text("휴대폰과 PC가 같은 와이파이에 있어야 합니다.", color = C.muted, fontSize = 14.sp)
    ScanCamera(cameraGranted, requestCamera, torch = false, resetKey = 0, onQr = { o.connect(it) }, onCode = {}, modifier = Modifier.fillMaxWidth().height(380.dp))
    if (o.linking) Text("연결하는 중…", color = Color.White, fontSize = 16.sp)
}

@Composable
private fun RoundsView(app: AppState) {
    val o = app.online
    Text("대조할 차수를 고르세요", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    o.rounds.forEach { r ->
        BigButton(
            "${r.name}  ·  ${r.done} / ${r.need}개" + if (r.done == r.need) "  완료" else "",
            Modifier.fillMaxWidth(), bg = if (r.done == r.need) C.ctrl else C.blue, height = 64.dp,
        ) { o.openRound(r.name) }
    }
    TextButton(onClick = { o.disconnect() }) { Text("다른 PC에 연결", color = C.muted) }
}

@Composable
private fun Work(app: AppState, cameraGranted: Boolean, requestCamera: () -> Unit, modifier: Modifier) {
    val o = app.online
    var torch by remember { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }
    /** 전체 리스트: 포장번호 칸을 숨기고 그 자리까지 목록을 보여줌 */
    var listOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = listOpen) { listOpen = false }
    // 새로 찍으면 번호·경고를 놓치지 않게 포장번호 화면으로 돌아감
    LaunchedEffect(o.answer?.id) { if (o.answer != null) listOpen = false }
    LaunchedEffect(o.reading, o.readFailed) { if (o.reading || o.readFailed) listOpen = false }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.panel).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(false to "대조 (개수에 넣기)", true to "확인만 (번호 보기)").forEach { (look, label) ->
                val on = o.peek == look
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(9.dp))
                        .background(if (on) Color.White else Color.Transparent).clickable { o.choosePeek(look) },
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = if (on) C.ink else C.muted, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
        }
        ScanCamera(
            cameraGranted, requestCamera, torch, resetKey = o.peek,
            onQr = null, onCode = { if (!app.onlineTyping && o.readCode == null) o.scan(it) },
            // 글자 읽기 중에는 글자를 맞추기 쉽게 잠시 키움
            modifier = Modifier.fillMaxWidth().height(if (o.reading || o.readFailed) 170.dp else 119.dp), app = app,
        )
        if (!listOpen) AnswerPanel(o)
        PackList(o, Modifier.weight(1f), listOpen, { listOpen = it }) { askReset = true }
        // 보이는 높이는 26dp지만, 위아래 빈 곳까지 눌리게 해서 장갑을 끼거나 급할 때도 누를 수 있게 함
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SlimButton("손전등", on = torch) { torch = !torch }
            SlimButton("직접 입력") { app.onlineTyping = true }
            SlimButton(if (o.reading) "읽는 중" else if (o.readFailed) "다시 읽기" else "글자 읽기", on = o.reading) {
                if (!cameraGranted) requestCamera() else if (!o.reading) o.startReading()
            }
            SlimButton("직전 취소") { o.undo() }
        }
    }
    if (app.onlineTyping) TypeDialog(app)
    o.readCode?.let { ReadDialog(o, it) }
    if (askReset) AlertDialog(
        onDismissRequest = { askReset = false },
        title = { Text("${o.round}를 처음부터 다시 찍을까요?") },
        text = { Text("지금까지 찍은 ${o.state?.done ?: 0}개가 모두 지워집니다.\n다른 휴대폰으로 찍은 것도 함께 지워지고, 되돌릴 수 없습니다.") },
        confirmButton = { TextButton(onClick = { askReset = false; o.resetRound() }) { Text("모두 지우고 다시 찍기", color = C.red) } },
        dismissButton = { TextButton(onClick = { askReset = false }) { Text("취소") } },
    )
}

/** 포장번호(고객)별로 묶어 찾은 것·못 찾은 것을 보여줌. 덜 찾은 고객이 위로 */
@Composable
private fun PackList(o: OnlineState, modifier: Modifier, open: Boolean, onOpen: (Boolean) -> Unit, onReset: () -> Unit) {
    var onlyLeft by remember { mutableStateOf(false) }
    val packs = o.state?.lines.orEmpty().groupBy { it.no }.values.toList()
    val left = packs.filter { p -> p.any { it.done < it.need } }
    val scroll = rememberLazyListState()
    LaunchedEffect(open, onlyLeft) { scroll.scrollToItem(0) }
    val shown = if (open && onlyLeft) left else left + (packs - left.toSet())
    val current = o.answer?.takeIf { it.kind == ScanKind.OK || it.kind == ScanKind.PEEK }?.nos.orEmpty()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "다 찾음 ${packs.size - left.size} / ${packs.size}명", color = Color.White, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            if (open) HeadButton(if (onlyLeft) "모두 보기" else "못 찾은 것만", bg = C.ctrl) { onlyLeft = !onlyLeft }
            else HeadButton("다시 찍기", bg = C.ctrl, fg = C.redBright) { onReset() }
            HeadButton(if (open) "리스트 닫기" else "전체 리스트", bg = C.blue) { onlyLeft = false; onOpen(!open) }
        }
        LazyColumn(Modifier.weight(1f), state = scroll, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(shown) { p ->
                val done = p.sumOf { it.done }
                val need = p.sumOf { it.need }
                val full = done >= need
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.panel)
                        .border(2.dp, if (p[0].no in current) C.blue else C.panel, RoundedCornerShape(12.dp)).padding(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p[0].no, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(42.dp))
                        Text(p[0].who, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(
                            if (full) "다 찾음 $done / $need" else "${need - done}개 못 찾음 · $done / $need",
                            color = if (full) C.green else C.yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                    p.forEach { l ->
                        val ok = l.done >= l.need
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (ok) "✓" else "–", color = if (ok) C.green else C.yellow, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                            Column(Modifier.weight(1f)) {
                                Text(l.code, color = if (ok) C.muted else Color.White, fontFamily = Mono, fontSize = 14.sp)
                                if (!ok) Text("박스 " + l.boxes.joinToString(", ").ifEmpty { "정보 없음" }, color = C.muted, fontSize = 13.sp)
                            }
                            Text("${l.done} / ${l.need}", color = if (ok) C.green else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeadButton(label: String, bg: Color, fg: Color = Color.White, onClick: () -> Unit) {
    Text(
        label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/** 글씨만 있는 낮은 버튼 (보이는 높이 26dp, 눌리는 높이 48dp) */
@Composable
private fun RowScope.SlimButton(label: String, on: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.weight(1f).height(48.dp).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp)).background(if (on) C.yellow else C.ctrl),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = if (on) C.ink else Color.White, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    }
}

@Composable
private fun AnswerPanel(o: OnlineState) {
    val a = o.answer
    val (bg, line) = when (a?.kind) {
        null -> if (o.readFailed) Color(0xFF3A2E10) to C.amber else C.panel to C.line
        ScanKind.OK -> Color(0xFF0E3A22) to C.green
        ScanKind.PEEK -> Color(0xFF14264F) to C.blue
        ScanKind.OVER -> Color(0xFF3A2E10) to C.amber
        ScanKind.UNKNOWN, ScanKind.BAD -> C.redPanel to C.red
    }
    val title = when (a?.kind) {
        null -> when {
            o.reading -> "흰 상자 안에 코드 글자를 맞춰 주세요"
            o.readFailed -> "코드를 찾지 못했어요\n글자를 상자에 맞추고 \"다시 읽기\"를 눌러 주세요"
            o.peek -> "찍으면 번호만 알려줍니다"
            else -> "바코드를 찍어 주세요"
        }
        ScanKind.OK -> "포장번호"
        ScanKind.PEEK -> "포장번호 (개수에 넣지 않음)"
        ScanKind.OVER -> "초과 · 아래 박스에 다시 넣으세요"
        ScanKind.UNKNOWN -> "주문에 없는 상품 · 아래 박스에 다시 넣으세요"
        ScanKind.BAD -> "상품 바코드가 아닙니다"
    }
    val big = when (a?.kind) {
        null, ScanKind.BAD -> ""
        ScanKind.OK, ScanKind.PEEK -> a?.nos.orEmpty().joinToString(" · ")
        ScanKind.OVER, ScanKind.UNKNOWN -> a?.boxes.orEmpty().joinToString("\n").ifEmpty { "박스 정보 없음" }
    }
    val bigSize = when { big.length <= 7 -> 62.sp; else -> 36.sp }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg).border(2.dp, line, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (big.isNotEmpty()) Text(big, color = Color.White, fontSize = bigSize, lineHeight = bigSize * 1.1f, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (a != null) {
            Text(a.code, color = C.muted, fontFamily = Mono, fontSize = 14.sp)
            if (a.kind == ScanKind.OK) Text("이 번호 ${a.numNeed}개 중 ${a.numDone}개 확인", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TypeDialog(app: AppState) {
    var text by remember { mutableStateOf("") }
    val code = EpmaCode.normalize(text)
    AlertDialog(
        onDismissRequest = { app.onlineTyping = false },
        title = { Text("상품 코드 직접 입력") },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text("15자리 (${code.length}자리 입력)") }) },
        confirmButton = {
            TextButton(enabled = code.length == EpmaCode.LENGTH, onClick = { app.onlineTyping = false; app.online.scan(code) }) { Text("확인") }
        },
        dismissButton = { TextButton(onClick = { app.onlineTyping = false }) { Text("취소") } },
    )
}

/** 글자 읽기 결과 확인: 맞다고 해야 대조에 넣음 */
@Composable
private fun ReadDialog(o: OnlineState, read: String) {
    var text by remember(read) { mutableStateOf(read) }
    val code = EpmaCode.normalize(text)
    val similar = if (code.length == EpmaCode.LENGTH) o.similarInOrder(code) else null
    AlertDialog(
        onDismissRequest = { o.readCode = null },
        title = { Text("읽은 코드가 택과 같나요?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(text, { text = it }, singleLine = true, label = { Text("다르면 고쳐 주세요 (${code.length} / 15자리)") })
                if (similar != null) {
                    Text("주문에는 없는 코드입니다. 주문에 비슷한 코드가 있으니 택과 비교해 주세요.", fontSize = 14.sp)
                    val diff = similar.indices.filter { similar[it] != code[it] }.joinToString(", ") { "${it + 1}번째 ${code[it]} → ${similar[it]}" }
                    Text(similar, fontFamily = Mono, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(diff, fontSize = 13.sp)
                    TextButton(onClick = { text = similar }) { Text("택이 이 코드가 맞음") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = code.length == EpmaCode.LENGTH, onClick = { o.readCode = null; o.scan(code) }) {
                Text(if (o.peek) "번호 보기" else "대조하기")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { o.startReading() }) { Text("다시 읽기") }
                TextButton(onClick = { o.readCode = null }) { Text("취소") }
            }
        },
    )
}

/** 카메라 미리보기 + 바코드 인식 (기존 인식기를 그대로 사용). app을 주면 글자 읽기도 함 */
@Composable
private fun ScanCamera(
    granted: Boolean, request: () -> Unit, torch: Boolean, resetKey: Any,
    onQr: ((String) -> Unit)?, onCode: (String) -> Unit, modifier: Modifier, app: AppState? = null,
) {
    if (!granted) {
        Box(modifier.clip(RoundedCornerShape(20.dp)).background(C.panel).clickable { request() }, contentAlignment = Alignment.Center) {
            Text("카메라 권한이 필요합니다\n눌러서 허용", color = Color.White, textAlign = TextAlign.Center)
        }
        return
    }
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var camera by remember { mutableStateOf<Camera?>(null) }
    var detection by remember { mutableStateOf<Detection?>(null) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val analyzer = remember {
        BarcodeAnalyzer(
            acceptCode = { onQr == null && it.length == EpmaCode.LENGTH },
            onDetection = { detection = it }, onConfirmed = { onCode(it) }, onOcr = { app?.online?.readDone(it) },
        ).also {
            it.onQr = onQr
            it.onlyVisible = onQr == null
            if (app != null) {
                it.preferCode = { c -> app.online.inOrder(c) || c in app.products.codes() }
                // 상품 코드 목록이 있으면 거기에만 맞춤. 주문 목록에는 자동으로 맞추지 않음 (확인 창에서 사람이 고름)
                it.snapCode = { c -> if (app.online.inOrder(c)) c else kr.sfm.scanner.domain.Handwriting.snap(c, app.products.codes()) ?: c }
            }
        }
    }
    DisposableEffect(owner) {
        var closed = false
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            if (!closed) {
                val provider = future.get()
                val selector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build()
                val preview = Preview.Builder().setResolutionSelector(selector).build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder().setResolutionSelector(selector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor, analyzer)
                runCatching {
                    provider.unbindAll()
                    camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            closed = true
            runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() }
            analyzer.close()
            executor.shutdown()
        }
    }
    LaunchedEffect(torch, camera) { camera?.cameraControl?.enableTorch(torch) }
    LaunchedEffect(resetKey) { analyzer.tracker.reset() }
    val reading = app?.online?.reading == true
    LaunchedEffect(reading) { if (reading) analyzer.startOcr() }
    LaunchedEffect(app?.onlineTyping, app?.online?.readCode) {
        analyzer.paused = app != null && (app.onlineTyping || app.online.readCode != null)
    }
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            analyzer.viewW = size.width.toInt()
            analyzer.viewH = size.height.toInt()
            // 지금 읽고 있는 바코드에 테두리: 어느 것을 읽었는지 눈으로 확인
            detection?.let { d ->
                val scale = maxOf(size.width / d.imageW, size.height / d.imageH)
                val ox = (size.width - d.imageW * scale) / 2f
                val oy = (size.height - d.imageH * scale) / 2f
                drawRoundRect(
                    color = if (d.stable) Color(0xFF19C37D) else Color(0xFFF5C518),
                    topLeft = Offset(d.box.left * scale + ox - 8f, d.box.top * scale + oy - 8f),
                    size = androidx.compose.ui.geometry.Size(d.box.width() * scale + 16f, d.box.height() * scale + 16f),
                    cornerRadius = CornerRadius(12f, 12f), style = Stroke(width = 6f),
                )
            }
            if (reading) {
                // 글자 읽기 상자: 이 안의 글자만 읽음 (기존 스캔 화면과 같은 크기 비율)
                val gw = size.width * 0.9f
                val gh = size.height * 0.5f
                drawRoundRect(
                    color = Color.White, topLeft = Offset((size.width - gw) / 2f, (size.height - gh) / 2f),
                    size = androidx.compose.ui.geometry.Size(gw, gh), cornerRadius = CornerRadius(16f, 16f), style = Stroke(width = 5f),
                )
            }
        }
    }
}
