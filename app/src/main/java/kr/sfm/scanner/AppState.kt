package kr.sfm.scanner

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kr.sfm.scanner.data.Box
import kr.sfm.scanner.data.ExpectedLine
import kr.sfm.scanner.data.InputMethod
import kr.sfm.scanner.data.ScanRecord
import kr.sfm.scanner.data.Session
import kr.sfm.scanner.data.SessionStore
import kr.sfm.scanner.data.SlipSource
import kr.sfm.scanner.data.WorkType
import kr.sfm.scanner.domain.Compare
import kr.sfm.scanner.domain.EpmaCode
import kr.sfm.scanner.domain.Verdict
import kr.sfm.scanner.scan.Detection
import kr.sfm.scanner.scan.Feedback
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class Screen { START, SCAN, BOXES, RECORDS, IMPORT, EXPORT, DATA, ONLINE }

/** 다른 앱에서 공유받은 파일·글 (어디에 넣을지 고르기 전) */
data class SharedItem(val uri: android.net.Uri?, val text: String?)

/** 방금 기록된 결과 (스캔 화면의 큰 코드 패널) */
data class LastEvent(val recordId: Long?, val code: String, val verdict: Verdict, val at: Long)

/** 직접 입력/수정 창 상태 */
data class EntryDraft(
    val mode: Mode,
    val code: String = "",
    val qty: Int = 1,
    val method: InputMethod = InputMethod.MANUAL,
    val recordId: Long? = null,
    val originalCode: String = "",
) { enum class Mode { NEW, EDIT } }

class AppState(context: Context) {
    private val store = SessionStore(context)
    /** 상품 코드 목록 (데이터 메뉴, 앱 전체 공용) */
    val products = kr.sfm.scanner.data.ProductCodes(context)
    /** 상품 코드 목록이 바뀔 때마다 올려 화면을 다시 그림 */
    var productsRev by mutableIntStateOf(0)

    // ---------- 손글씨 모드 ----------
    var handMode by mutableStateOf(false)
    /** 사진 찍기 요청 (숫자가 바뀌면 카메라가 한 장 찍음) */
    var handShotTick by mutableIntStateOf(0)
    var handBusy by mutableStateOf(false)
    var handResult by mutableStateOf<kr.sfm.scanner.domain.Handwriting.Result?>(null)

    // ---------- 공유받은 파일 ----------
    var pendingShare by mutableStateOf<SharedItem?>(null)
    /** 데이터 메뉴로 넘길 파일·글 */
    var dataImport by mutableStateOf<SharedItem?>(null)
    /** 데이터 메뉴에서 돌아갈 화면 */
    var dataBack by mutableStateOf(Screen.START)
    val feedback = Feedback(context)
    /** 출고 대조에서 코드를 직접 입력하는 중 (스캐너 입력을 가로채지 않음) */
    var onlineTyping by mutableStateOf(false)
    /** 출고 대조 (서버 PC 연결) */
    val online = kr.sfm.scanner.online.OnlineState(feedback)

    var screen by mutableStateOf(Screen.START)
    var session by mutableStateOf<Session?>(null)
        private set
    /** Session은 내부가 바뀌는 객체라, 바뀔 때마다 이 숫자를 올려 화면을 다시 그림 */
    var rev by mutableIntStateOf(0)
        private set

    var lastEvent by mutableStateOf<LastEvent?>(null)
    var detection by mutableStateOf<Detection?>(null)
    var paused by mutableStateOf(false)
    var torchOn by mutableStateOf(false)
    var pocketMode by mutableStateOf(false)
    var scannerConnected by mutableStateOf(false)
        private set
    /** 카메라가 바코드를 보면 자동 기록할지. 스캐너가 연결되면 기본 꺼짐 (글자 읽기는 계속 사용 가능) */
    var cameraAutoRecord by mutableStateOf(true)
    /** 방금 삭제한 기록 (되돌리기용): 기록과 원래 위치 */
    var lastDeleted by mutableStateOf<Pair<ScanRecord, Int>?>(null)
    /** 기록 보기 화면의 박스 필터 (null = 전체) */
    var recordsBox by mutableStateOf<Int?>(null)
    var entry by mutableStateOf<EntryDraft?>(null)
    var ocrBusy by mutableStateOf(false)
    /** 글자 읽기로 코드를 찾지 못함 → [다시 읽기] [직접 입력] 안내 */
    var ocrFailed by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)

    /** 공유로 받은 파일을 불러오기 화면에 넘김 */
    var pendingImportUri by mutableStateOf<android.net.Uri?>(null)

    /** 리셋 요청 (기록 취소·수정 후 같은 코드를 다시 셀 수 있게) */
    var trackerResetTick by mutableIntStateOf(0)

    val sessions: List<Session> get() { rev; return store.list() }

    // 중복 입력 방지용
    private var dupCode: String? = null
    private var dupAt = 0L
    private var dupMethod: InputMethod? = null

    fun updateScannerConnected(connected: Boolean) {
        if (connected != scannerConnected) {
            scannerConnected = connected
            cameraAutoRecord = !connected
        }
    }

    /** 작업이 바뀔 때 화면에 남은 표시를 모두 비움 */
    private fun resetView() {
        lastEvent = null
        lastDeleted = null
        ocrFailed = false
        detection = null
        paused = false
        entry = null
        ocrBusy = false
        ocrFailed = false
        recordsBox = null
        handMode = false
        handBusy = false
        handResult = null
        dupCode = null
        trackerResetTick++
    }

    // ---------- 작업 ----------

    fun newSession(type: WorkType, worker: String, boxMode: Boolean): Session {
        val s = Session(
            id = UUID.randomUUID().toString().take(8),
            type = type, worker = worker.trim(), place = "",
            createdAt = System.currentTimeMillis(), boxMode = boxMode,
        )
        s.epma.outType = type.epmaOutType
        s.epma.outDate = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(Date())
        session = s
        resetView()
        commit()
        return s
    }

    fun open(id: String) {
        session = store.load(id)
        session?.let { if (it.finished) { it.finished = false; store.save(it) } }
        resetView()
        rev++
    }

    fun deleteSession(id: String) {
        store.delete(id)
        if (session?.id == id) session = null
        resetView()
        rev++
    }

    fun finishSession() {
        val s = session ?: return
        s.finished = true
        commit()
        session = null
        resetView()
        screen = Screen.START
        toast = "작업을 완료했어요. 최근 작업에 \"완료\"로 남습니다."
    }

    /** 진행 중인(완료하지 않은) 작업 중 가장 최근 것 */
    val inProgress: Session? get() { rev; return store.list().firstOrNull { !it.finished && it.records.isNotEmpty() } }

    fun commit() {
        session?.let { store.save(it) }
        rev++
    }

    // ---------- 기록 ----------

    fun acceptCode(code: String): Boolean {
        val s = session ?: return false
        return if (s.strictFormat) code.length == EpmaCode.LENGTH else code.length >= 4
    }

    fun record(rawCode: String, method: InputMethod, qty: Int = 1, reason: String? = null) {
        val s = session ?: return
        val code = EpmaCode.normalize(rawCode)
        if (code.isEmpty()) return
        val now = System.currentTimeMillis()
        // 같은 코드가 1초 안에 카메라와 스캐너로 동시에 들어오거나, 스캐너가 0.5초 안에 두 번 보내면 한 번만 기록
        if (method == InputMethod.CAMERA || method == InputMethod.SCANNER) {
            val gap = now - dupAt
            val sameCode = code == dupCode
            val crossDup = sameCode && gap < 1000 && dupMethod != method &&
                (dupMethod == InputMethod.CAMERA || dupMethod == InputMethod.SCANNER)
            val scannerDup = sameCode && gap < 500 && method == InputMethod.SCANNER && dupMethod == InputMethod.SCANNER
            if (crossDup || scannerDup) return
            dupCode = code; dupAt = now; dupMethod = method
        }
        lastDeleted = null
        ocrFailed = false
        val rec = ScanRecord(
            id = now * 10 + (s.records.size % 10), code = code, qty = qty.coerceAtLeast(1),
            boxNo = s.currentBox, method = method, time = now, reason = reason,
        )
        s.records += rec
        val verdict = Compare.verdict(s, code, s.currentBox)
        lastEvent = LastEvent(rec.id, code, verdict, now)
        commit()
        signal(verdict)
    }

    private fun signal(v: Verdict) = when (v) {
        Verdict.OK -> feedback.ok()
        Verdict.OVER -> feedback.warn("수량 초과")
        Verdict.NOT_IN_LIST -> feedback.error("목록에 없음")
        Verdict.BAD_FORMAT -> feedback.error("형식 오류")
    }

    fun deleteRecord(id: Long) {
        val s = session ?: return
        val idx = s.records.indexOfFirst { it.id == id }
        if (idx < 0) return
        val rec = s.records.removeAt(idx)
        lastDeleted = rec to idx
        if (lastEvent?.recordId == id) lastEvent = null
        dupCode = null
        trackerResetTick++
        commit()
        feedback.deleted(pocketMode)
    }

    fun undoDelete() {
        val s = session ?: return
        val (rec, idx) = lastDeleted ?: return
        s.records.add(idx.coerceIn(0, s.records.size), rec)
        lastDeleted = null
        ocrFailed = false
        lastEvent = LastEvent(rec.id, rec.code, Compare.verdict(s, rec.code, rec.boxNo), System.currentTimeMillis())
        commit()
    }

    /** 박스 안에서 몇 번째 기록인지 (찍은 순서) */
    fun seqInBox(r: ScanRecord): Int {
        val s = session ?: return 0
        return s.records.filter { it.boxNo == r.boxNo }.indexOfFirst { it.id == r.id } + 1
    }

    fun editRecord(id: Long, newCode: String, qty: Int) {
        val s = session ?: return
        val r = s.records.firstOrNull { it.id == id } ?: return
        val code = EpmaCode.normalize(newCode)
        if (code != r.code) {
            if (r.editedFrom == null) r.editedFrom = r.code
            r.code = code
        }
        r.qty = qty.coerceAtLeast(1)
        val verdict = Compare.verdict(s, code, r.boxNo)
        lastEvent = LastEvent(r.id, code, verdict, System.currentTimeMillis())
        trackerResetTick++
        commit()
    }

    fun recentRecords(n: Int = 5): List<ScanRecord> {
        rev
        return session?.records?.takeLast(n)?.reversed() ?: emptyList()
    }

    // ---------- 박스 ----------

    fun finishBox() {
        val s = session ?: return
        s.boxes.firstOrNull { it.no == s.currentBox }?.done = true
        val next = (s.boxes.maxOfOrNull { it.no } ?: 0) + 1
        s.boxes += Box(next)
        s.currentBox = next
        lastEvent = null
        trackerResetTick++
        commit()
        feedback.say("${next}번 박스 시작")
    }

    fun selectBox(no: Int) {
        val s = session ?: return
        s.currentBox = no
        s.boxes.firstOrNull { it.no == no }?.done = false
        lastEvent = null
        trackerResetTick++
        commit()
    }

    fun setBoxSlip(no: Int, slip: String) {
        val b = session?.boxes?.firstOrNull { it.no == no } ?: return
        b.slip = slip.trim()
        b.slipSource = if (b.slip.isEmpty()) SlipSource.NONE else SlipSource.MANUAL
        commit()
    }

    fun moveRecord(id: Long, toBox: Int) {
        val s = session ?: return
        s.records.firstOrNull { it.id == id }?.boxNo = toBox
        commit()
    }

    // ---------- 대조 목록 ----------

    fun setExpected(lines: List<ExpectedLine>, source: String) {
        val s = session ?: return
        s.expected.clear()
        s.expected += lines
        s.expectedSource = source
        Compare.autoMatch(s)
        commit()
    }

    fun clearExpected() {
        val s = session ?: return
        s.expected.clear()
        s.expectedSource = ""
        s.boxes.forEach { if (it.slipSource != SlipSource.MANUAL) { it.slip = ""; it.slipSource = SlipSource.NONE; it.candidates = emptyList() } }
        commit()
    }

    fun rematch() {
        session?.let { Compare.autoMatch(it) }
        commit()
    }

    // ---------- 손글씨 ----------

    /** 사진에서 읽은 글자로 15자리 코드를 정함 */
    fun resolveHandwriting(glyphs: List<kr.sfm.scanner.domain.Handwriting.Glyph>) {
        val s = session
        val expected = s?.expected?.map { it.code }?.distinct().orEmpty()
        handResult = kr.sfm.scanner.domain.Handwriting.resolve(glyphs, expected, products.codes())
        handBusy = false
    }

    fun confirmHandwriting(code: String) {
        handResult = null
        record(code, InputMethod.HANDWRITING)
    }

    /**
     * 글자 읽기 결과를 목록에 맞춤 (카메라 분석 스레드에서 호출).
     * 대조 목록 → 상품 코드 목록 순. 상품 코드 목록이 있는데 어디에도 맞지 않으면 버림.
     */
    fun snapOcr(code: String): String? {
        val exp = runCatching { session?.expected?.map { it.code }?.toHashSet() }.getOrNull().orEmpty()
        val prod = products.codes()
        kr.sfm.scanner.domain.Handwriting.snap(code, exp)?.let { return it }
        kr.sfm.scanner.domain.Handwriting.snap(code, prod)?.let { return it }
        return if (prod.isEmpty()) code else null
    }

    // ---------- 데이터 메뉴 ----------

    /** 데이터 메뉴를 열자마자 파일 고르기 (목록이 비었을 때) */
    var dataAutoPick by mutableStateOf(false)

    fun openData(from: Screen, item: SharedItem? = null, autoPick: Boolean = false) {
        dataBack = from
        dataImport = item
        dataAutoPick = autoPick && item == null
        screen = Screen.DATA
    }

    fun saveProducts(codes: List<String>, source: String) {
        products.replace(codes, source)
        productsRev++
        toast = "상품 코드 목록 저장: ${codes.size}건"
    }
}
