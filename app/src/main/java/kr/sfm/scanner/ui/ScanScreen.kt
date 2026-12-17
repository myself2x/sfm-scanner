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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kr.sfm.scanner.AppState
import kr.sfm.scanner.EntryDraft
import kr.sfm.scanner.Screen
import kr.sfm.scanner.data.InputMethod
import kr.sfm.scanner.domain.Compare
import kr.sfm.scanner.domain.EpmaCode
import kr.sfm.scanner.domain.Verdict
import kr.sfm.scanner.scan.BarcodeAnalyzer
import java.util.concurrent.Executors

@Composable
fun ScanScreen(app: AppState, cameraGranted: Boolean, requestCamera: () -> Unit) {
    val s = app.session ?: return
    app.rev // 기록이 바뀌면 다시 그림
    var confirmFinish by remember { mutableStateOf(false) }

    BackHandler { app.screen = Screen.START }

    Column(Modifier.fillMaxSize().background(C.ink)) {
        // ---------- 상단 ----------
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.panel).clickable { app.screen = Screen.START },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = Color.White) }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(
                        "${s.type.label} · ${s.place.ifEmpty { "장소 없음" }}", color = Color.White, fontSize = 14.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1,
                    )
                    Text(
                        "${s.worker.ifEmpty { "작업자" }} · ${java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.KOREA).format(java.util.Date(s.createdAt))} 시작",
                        color = C.muted2, fontSize = 11.sp, maxLines = 1,
                    )
                    if (app.scannerConnected) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Bluetooth, null, tint = C.blue, modifier = Modifier.size(12.dp))
                            Text(" 스캐너 연결됨", color = C.muted2, fontSize = 11.sp)
                        }
                    }
                }
                if (s.boxMode) {
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp)).background(C.blue).clickable { app.screen = Screen.BOXES }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Inventory2, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(" ${s.currentBox}번 박스 · ${s.boxQty(s.currentBox)}개", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        "${s.totalQty()}개", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(C.panel).clickable { app.recordsBox = null; app.screen = Screen.RECORDS }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Compare.progress(s, s.currentBox)?.let { (done, total) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { if (total == 0) 0f else done.toFloat() / total },
                        modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = C.green, trackColor = C.ctrl,
                    )
                    Text("  $done / $total", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ---------- 카메라 또는 주머니 모드 ----------
        if (app.pocketMode) {
            Box(
                Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(C.panel)
                    .clickable { app.pocketMode = false },
                contentAlignment = Alignment.Center,
            ) {
                Text("주머니 모드 · 스캐너 입력만 받음\n화면 밝기 최저 · 눌러서 카메라로", color = C.muted, fontSize = 14.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        } else if (!cameraGranted) {
            Box(
                Modifier.fillMaxWidth().height(280.dp).padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(C.panel)
                    .clickable { requestCamera() },
                contentAlignment = Alignment.Center,
            ) { Text("카메라 권한이 필요합니다\n눌러서 허용", color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        } else {
            CameraBox(app, Modifier.fillMaxWidth().height(280.dp).padding(horizontal = 16.dp))
        }

        // ---------- 확정 패널 ----------
        ResultPanel(app)

        // ---------- 최근 기록 ----------
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("최근 기록 · 눌러서 수정", color = C.muted2, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                "전체 기록 보기 ›", color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                    app.recordsBox = if (s.boxMode) s.currentBox else null; app.screen = Screen.RECORDS
                }.padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            items(app.recentRecords(8), key = { it.id }) { r ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        app.entry = EntryDraft(EntryDraft.Mode.EDIT, r.code, r.qty, r.method, r.id, r.code)
                    }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("#${app.seqInBox(r)}", color = C.muted2, fontFamily = Mono, fontSize = 12.sp, modifier = Modifier.width(36.dp))
                    Text(r.code, color = Color(0xFFE6E8EB), fontFamily = Mono, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(if (r.editedFrom != null) "수정" else r.method.label, color = C.muted2, fontSize = 11.sp)
                    val exp = Compare.expectedQty(s, r.code)
                    val total = s.records.filter { it.code == r.code }.sumOf { it.qty }
                    Text(
                        if (exp != null) "$total/$exp" else "${r.qty}", color = Color.White, fontFamily = Mono,
                        fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp),
                    )
                    Row(
                        Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(C.ctrl).clickable { app.deleteRecord(r.id) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Delete, null, tint = C.redBright, modifier = Modifier.size(15.dp))
                        Text(" 삭제", color = C.redBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // ---------- 하단 버튼 ----------
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolButton(Icons.Filled.FlashlightOn, "손전등", on = app.torchOn) { app.torchOn = !app.torchOn }
            ToolButton(if (app.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (app.paused) "다시 시작" else "일시정지", on = app.paused) {
                app.paused = !app.paused
            }
            ToolButton(Icons.Filled.Keyboard, "직접 입력") { app.entry = EntryDraft(EntryDraft.Mode.NEW) }
            ToolButton(Icons.Filled.TextFields, if (app.ocrBusy) "읽는 중" else "글자 읽기") {
                if (cameraGranted && !app.ocrBusy) {
                    app.pocketMode = false // 주머니 모드면 카메라를 다시 켜고 읽음
                    app.ocrFailed = false
                    app.ocrBusy = true
                }
            }
        }
        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (app.scannerConnected) {
                BigButton(if (app.pocketMode) "카메라 모드" else "주머니 모드", Modifier.weight(1f), bg = C.ctrl) { app.pocketMode = !app.pocketMode }
            }
            if (s.boxMode) {
                BigButton("박스 완료", Modifier.weight(1.4f), bg = C.blue, icon = Icons.Filled.Inventory2) { confirmFinish = true }
            } else {
                BigButton("완료 · 내보내기", Modifier.weight(1.4f), bg = C.blue, icon = Icons.Filled.Check) { app.screen = Screen.EXPORT }
            }
        }
    }

    if (confirmFinish) {
        val recs = s.boxRecords(s.currentBox)
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("${s.currentBox}번 박스 완료") },
            text = { Text("${recs.map { it.code }.distinct().size}종 · ${recs.sumOf { it.qty }}개를 찍었습니다. ${s.boxes.maxOf { it.no } + 1}번 박스로 넘어갈까요?") },
            confirmButton = { TextButton(onClick = { confirmFinish = false; app.finishBox() }) { Text("다음 박스") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmFinish = false; app.screen = Screen.BOXES }) { Text("박스 목록") }
                    TextButton(onClick = { confirmFinish = false }) { Text("계속 찍기") }
                }
            },
        )
    }
}

@Composable
private fun ResultPanel(app: AppState) {
    val s = app.session ?: return
    val ev = app.lastEvent
    val (bg, border) = if (app.ocrFailed) Color(0xFF3A2E10) to C.amber else when (ev?.verdict) {
        null -> C.panel to C.line
        Verdict.OK -> C.panel to C.green
        Verdict.OVER -> Color(0xFF3A2E10) to C.amber
        Verdict.NOT_IN_LIST, Verdict.BAD_FORMAT -> C.redPanel to C.red
    }
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(bg).border(2.dp, border, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (app.ocrFailed) {
            Text("코드를 찾지 못했어요", color = C.amber, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("코드 글자를 화면 가운데 상자에 맞추고 다시 읽거나, 직접 입력해 주세요.", color = C.muted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("다시 읽기", Modifier.weight(1f), bg = C.blue, height = 48.dp) {
                    app.ocrFailed = false; app.ocrBusy = true
                }
                BigButton("직접 입력", Modifier.weight(1f), bg = C.ctrl, height = 48.dp) {
                    app.ocrFailed = false
                    app.entry = EntryDraft(EntryDraft.Mode.NEW, "", 1, InputMethod.MANUAL)
                }
            }
            return@Column
        }
        val del = app.lastDeleted
        if (ev == null && del != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("삭제됨", color = C.redBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(del.first.code, color = C.muted, fontFamily = Mono, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "되돌리기", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.blue).clickable { app.undoDelete() }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            return@Column
        }
        if (ev == null) {
            Text(
                if (app.paused) "일시정지 중" else "바코드를 화면 가운데에 비춰 주세요",
                color = C.muted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 14.dp),
            )
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (label, color, icon) = when (ev.verdict) {
                Verdict.OK -> Triple("기록됨 +1", C.green, Icons.Filled.Check)
                Verdict.OVER -> Triple("수량 초과", C.amber, Icons.Filled.Warning)
                Verdict.NOT_IN_LIST -> Triple("목록에 없는 상품", C.red, Icons.Filled.Close)
                Verdict.BAD_FORMAT -> Triple("형식 오류", C.red, Icons.Filled.Close)
            }
            Row(
                Modifier.clip(RoundedCornerShape(20.dp)).background(color).padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text(" $label", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            val rec = ev.recordId?.let { id -> s.records.firstOrNull { it.id == id } }
            if (rec != null) {
                Text("${if (s.boxMode) "이 박스 " else ""}${app.seqInBox(rec)}번째  ", color = C.muted, fontSize = 13.sp)
                Text(
                    "수정", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.ctrl).clickable {
                        app.entry = EntryDraft(EntryDraft.Mode.EDIT, rec.code, rec.qty, rec.method, rec.id, rec.code)
                    }.padding(horizontal = 14.dp, vertical = 12.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "삭제", color = C.redBright, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.ctrl).clickable { app.deleteRecord(rec.id) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }
        if (ev == null) return@Column
        CodeSegments(ev.code, size = 22.sp)
        val desc = EpmaCode.describe(ev.code)
        if (desc.isNotEmpty()) {
            Text(desc.joinToString("  ·  "), color = C.muted, fontSize = 12.sp)
        }
        if (ev.verdict == Verdict.NOT_IN_LIST) {
            Text("대조 목록에 이 코드가 없습니다. \"목록 외\"로 따로 남깁니다.", color = Color(0xFFFFB3B8), fontSize = 12.sp)
        }
    }
}

@Composable
private fun CameraBox(app: AppState, modifier: Modifier) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var camera by remember { mutableStateOf<Camera?>(null) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        BarcodeAnalyzer(
            acceptCode = { app.acceptCode(it) },
            onDetection = { app.detection = it },
            onConfirmed = { code -> if (app.entry == null && app.cameraAutoRecord) app.record(code, InputMethod.CAMERA) },
            onOcr = { code ->
                app.ocrBusy = false
                if (code == null) {
                    app.ocrFailed = true
                    app.feedback.warn("코드를 찾지 못했어요")
                } else {
                    app.ocrFailed = false
                    app.entry = EntryDraft(EntryDraft.Mode.NEW, code, 1, InputMethod.OCR)
                }
            },
        )
    }
    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            val provider = future.get()
            val selector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                .build()
            val preview = Preview.Builder().setResolutionSelector(selector).build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor, analyzer)
            runCatching {
                provider.unbindAll()
                camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() }
            analyzer.close()
            executor.shutdown()
            app.detection = null
        }
    }

    LaunchedEffect(app.torchOn, camera) { camera?.cameraControl?.enableTorch(app.torchOn) }
    LaunchedEffect(app.paused, app.entry) { analyzer.paused = app.paused || app.entry != null }
    LaunchedEffect(app.ocrBusy) { if (app.ocrBusy) analyzer.startOcr() }
    LaunchedEffect(Unit) {
        analyzer.preferCode = { code -> app.session?.expected?.any { it.code == code } == true }
    }
    LaunchedEffect(app.trackerResetTick) { analyzer.tracker.reset() }

    BoxWithConstraints(modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        val det = app.detection
        Canvas(Modifier.fillMaxSize()) {
            analyzer.viewW = size.width.toInt()
            analyzer.viewH = size.height.toInt()
            if (app.ocrBusy) {
                // 글자 읽기 가이드 상자: 이 안의 글자만 읽음
                val gw = size.width * 0.9f
                val gh = size.height * 0.5f
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset((size.width - gw) / 2f, (size.height - gh) / 2f),
                    size = androidx.compose.ui.geometry.Size(gw, gh),
                    cornerRadius = CornerRadius(16f, 16f),
                    style = Stroke(width = 5f),
                )
            }
            if (det != null) {
                val scale = maxOf(size.width / det.imageW, size.height / det.imageH)
                val ox = (size.width - det.imageW * scale) / 2f
                val oy = (size.height - det.imageH * scale) / 2f
                val l = det.box.left * scale + ox - 8f
                val t = det.box.top * scale + oy - 8f
                val r = det.box.right * scale + ox + 8f
                val b = det.box.bottom * scale + oy + 8f
                drawRoundRect(
                    color = if (det.stable) Color(0xFF19C37D) else Color(0xFFF5C518),
                    topLeft = Offset(l, t),
                    size = androidx.compose.ui.geometry.Size(r - l, b - t),
                    cornerRadius = CornerRadius(12f, 12f),
                    style = Stroke(width = 6f),
                )
            }
        }
        Text(
            if (app.cameraAutoRecord) "카메라 자동 인식 켜짐" else "카메라 자동 인식 꺼짐",
            color = if (app.cameraAutoRecord) Color(0xFF19C37D) else C.muted,
            fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.6f)).clickable { app.cameraAutoRecord = !app.cameraAutoRecord }
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (app.torchOn) Badge("손전등 켜짐", C.yellow)
            if (app.paused) Badge("일시정지", Color.White)
            if (app.ocrBusy) Badge("상자 안에 코드 글자를 맞춰 주세요", Color.White)
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 5.dp),
    )
}

@Suppress("unused")
private val keepWidth = Modifier.width(0.dp)
