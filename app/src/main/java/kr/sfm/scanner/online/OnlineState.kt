package kr.sfm.scanner.online

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kr.sfm.scanner.domain.EpmaCode
import kr.sfm.scanner.domain.Handwriting
import kr.sfm.scanner.scan.Feedback
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/** 출고 대조 (서버 PC 연결) 화면 상태. 대조 판정은 모두 서버가 합니다. */
class OnlineState(private val feedback: Feedback) {
    private val io = Executors.newSingleThreadExecutor()   // 찍은 순서대로 한 건씩 보냄
    private val main = Handler(Looper.getMainLooper())
    private var client: OnlineClient? = null

    var linked by mutableStateOf(false)
        private set
    var linking by mutableStateOf(false)
        private set
    var rounds by mutableStateOf<List<RoundInfo>>(emptyList())
        private set
    var round by mutableStateOf<String?>(null)
        private set
    var state by mutableStateOf<RoundState?>(null)
        private set
    var answer by mutableStateOf<ScanAnswer?>(null)
        private set
    var peek by mutableStateOf(false)
        private set
    /** 연결 끊김: 이때 찍은 것은 세지 않음 */
    var offline by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    // ---------- 글자 읽기 (바코드가 안 읽힐 때 택에 인쇄된 코드를 읽음) ----------
    var reading by mutableStateOf(false)
        private set
    var readFailed by mutableStateOf(false)
        private set
    /** 읽은 코드. 사람이 확인해야 대조에 넣음 */
    var readCode by mutableStateOf<String?>(null)

    fun startReading() { answer = null; readFailed = false; readCode = null; reading = true }

    fun readDone(code: String?) {
        if (!reading) return
        reading = false
        if (code == null) { readFailed = true; feedback.warn("코드를 찾지 못했어요") } else readCode = code
    }

    private fun clearReading() { reading = false; readFailed = false; readCode = null }

    fun inOrder(code: String) = state?.lines?.any { it.code == code } == true

    /** 주문에 없는 코드로 읽혔을 때, 주문에 있는 아주 비슷한 코드. 사이즈만 다른 상품일 수 있어 자동으로 바꾸지 않음 */
    fun similarInOrder(code: String): String? =
        if (inOrder(code)) null else Handwriting.snap(code, state?.lines?.map { it.code }?.distinct().orEmpty())

    var worker = ""

    /** 보냈지만 답을 못 받은 스캔. 서버에 들어갔을 수도 있어, 다시 연결되면 취소를 보냄 */
    private val unsure = mutableListOf<String>()
    private var lastCode = ""
    private var lastAt = 0L
    private var refreshing = false
    private var lastQr = ""
    private var lastQrAt = 0L

    fun connect(qr: String) {
        if (linking || linked) return
        // 카메라가 같은 QR을 계속 읽으므로, 실패한 뒤 4초 동안은 다시 시도하지 않음
        val now = SystemClock.elapsedRealtime()
        if (qr == lastQr && now - lastQrAt < 4000) return
        lastQr = qr; lastQrAt = now
        val link = ServerLink.parse(qr) ?: run { message = "출고 대조용 QR코드가 아니에요."; return }
        linking = true
        val c = OnlineClient(link)
        io.execute {
            val r = runCatching { c.rounds() }
            main.post {
                linking = false
                lastQrAt = SystemClock.elapsedRealtime()
                r.onSuccess {
                    client = c; rounds = it; linked = true; offline = false; feedback.ok()
                }.onFailure {
                    message = (it as? ServerSays)?.message
                        ?: "PC에 연결하지 못했어요. 같은 와이파이인지, PC 방화벽에서 허용했는지 확인해 주세요."
                }
            }
        }
    }

    fun disconnect() {
        client = null; linked = false; offline = false
        round = null; state = null; answer = null; rounds = emptyList(); peek = false
        lastQr = ""
        clearReading()
        unsure.clear()
    }

    fun openRound(name: String) { clearReading(); round = name; state = null; answer = null; refresh() }

    fun closeRound() { clearReading(); round = null; state = null; answer = null; peek = false; loadRounds() }

    fun choosePeek(on: Boolean) { peek = on; answer = null }

    private fun loadRounds() {
        val c = client ?: return
        io.execute {
            val r = runCatching { c.rounds() }
            main.post { if (client === c) r.onSuccess { rounds = it; offline = false }.onFailure { failed(it) } }
        }
    }

    /** 2초마다 호출: 다른 휴대폰이 찍은 것까지 반영하고, 끊긴 연결을 다시 확인 */
    fun refresh() {
        val c = client ?: return
        val name = round ?: return loadRounds()
        if (refreshing) return
        refreshing = true
        val void = unsure.toList()
        io.execute {
            val r = runCatching {
                void.forEach { c.cancel(it) }
                c.state(name)
            }
            main.post {
                refreshing = false
                if (client !== c) return@post
                r.onSuccess {
                    unsure.removeAll(void)
                    if (offline) { offline = false; feedback.say("다시 연결됨") }
                    if (round == name) state = it
                }.onFailure { failed(it) }
            }
        }
    }

    fun scan(raw: String) {
        val c = client ?: return
        val name = round ?: return
        val code = EpmaCode.normalize(raw)
        if (code.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        if (code == lastCode && now - lastAt < 500) return   // 카메라와 스캐너가 동시에 읽은 것
        lastCode = code; lastAt = now
        if (offline) { feedback.error("연결 끊김"); return }
        val id = UUID.randomUUID().toString()
        val onlyLook = peek
        io.execute {
            val r = runCatching { c.scan(name, code, onlyLook, id, worker) }
            main.post {
                if (client !== c || round != name) return@post
                r.onSuccess { show(it); refresh() }.onFailure {
                    if (!onlyLook && it is IOException) unsure += id
                    failed(it)
                }
            }
        }
    }

    fun undo() {
        val c = client ?: return
        val a = answer?.takeIf { it.canUndo } ?: return
        io.execute {
            val r = runCatching { c.cancel(a.id) }
            main.post {
                if (client !== c) return@post
                r.onSuccess { answer = null; feedback.deleted(true); refresh() }.onFailure { failed(it) }
            }
        }
    }

    /** 다시 찍기: 이 차수에서 찍은 것을 모두 지움 (다른 휴대폰이 찍은 것 포함) */
    fun resetRound() {
        val c = client ?: return
        val name = round ?: return
        if (offline) { feedback.error("연결 끊김"); return }
        io.execute {
            val r = runCatching { c.reset(name) }
            main.post {
                if (client !== c || round != name) return@post
                r.onSuccess {
                    answer = null; peek = false; lastCode = ""
                    message = "모두 지웠어요. 처음부터 다시 찍어 주세요."
                    feedback.deleted(true); refresh()
                }.onFailure { failed(it) }
            }
        }
    }

    private fun show(a: ScanAnswer) {
        answer = a
        readFailed = false
        when (a.kind) {
            ScanKind.OK, ScanKind.PEEK -> { feedback.ok(); feedback.say(a.nos.joinToString(", ") { "${it.toIntOrNull() ?: it}번" }) }
            ScanKind.OVER -> feedback.warn("초과")
            ScanKind.UNKNOWN -> feedback.error("주문에 없음")
            ScanKind.BAD -> feedback.error("상품 바코드가 아닙니다")
        }
    }

    private fun failed(e: Throwable) {
        if (e is ServerSays) {
            if (e.expired) disconnect()
            message = e.message
        } else if (!offline) {
            offline = true
            answer = null
            feedback.error("연결 끊김")
        }
    }

    fun release() { client = null; io.shutdownNow() }
}
