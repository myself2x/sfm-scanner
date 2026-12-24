package kr.sfm.scanner.scan

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kr.sfm.scanner.domain.EpmaCode

/** 화면에 그릴 인식 테두리 (똑바로 세운 이미지 좌표 기준) */
data class Detection(val box: Rect, val imageW: Int, val imageH: Int, val stable: Boolean)

/**
 * 안정값 판정
 *  - 같은 값이 [needed]번 연속으로 읽히면 확정
 *  - 방금 기록한 코드는 바코드가 [rearmMs] 이상 화면에서 사라졌다가 다시 들어와야 다시 셈
 *  - 다른 코드는 바로 다음 측정
 */
class StabilityTracker(private val needed: Int = 3, private val rearmMs: Long = 500) {
    private var candidate: String? = null
    private var streak = 0
    private var lastRecorded: String? = null
    private var armed = true
    private var lastSeenAt = 0L

    val currentStreak get() = streak

    /** 프레임마다 호출. 확정되면 코드를 돌려줌 */
    fun onFrame(code: String?, now: Long = SystemClock.elapsedRealtime()): String? {
        if (code == null) {
            if (now - lastSeenAt >= rearmMs) {
                armed = true
                candidate = null
                streak = 0
            }
            return null
        }
        lastSeenAt = now
        if (code == candidate) streak++ else { candidate = code; streak = 1 }
        if (streak < needed) return null
        if (code == lastRecorded && !armed) return null
        lastRecorded = code
        armed = false
        streak = 0
        return code
    }

    /** 기록이 취소·수정되면 같은 코드를 다시 셀 수 있게 */
    fun reset() {
        lastRecorded = null; armed = true; candidate = null; streak = 0
    }
}

class BarcodeAnalyzer(
    private val acceptCode: (String) -> Boolean,
    private val onDetection: (Detection?) -> Unit,
    private val onConfirmed: (String) -> Unit,
    private val onOcr: (String?) -> Unit,
) : ImageAnalysis.Analyzer {

    private val scanner: BarcodeScanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_CODE_93,
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_ITF, Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX,
            ).build()
    )
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val main = Handler(Looper.getMainLooper())

    val tracker = StabilityTracker()

    @Volatile var paused = false
    /** 연결용 QR코드 읽기 (출고 대조). 비어 있으면 쓰지 않음 */
    @Volatile var onQr: ((String) -> Unit)? = null
    /** 화면에 보이는 바코드만 받음 (창이 낮으면 안 보이는 위아래 바코드까지 읽히므로) */
    @Volatile var onlyVisible = false

    // ---------- 글자 읽기 ----------
    /** 화면(미리보기) 크기: 글자 읽기 가이드 상자를 이미지 좌표로 옮길 때 사용 */
    @Volatile var viewW = 0
    @Volatile var viewH = 0
    /** 대조 목록에 있는 코드인지 (후보가 여럿이면 우선) */
    @Volatile var preferCode: (String) -> Boolean = { false }
    /** 읽은 코드를 목록에 맞춤 (null = 목록과 너무 달라 버림) */
    @Volatile var snapCode: (String) -> String? = { it }
    @Volatile private var ocrStartRequested = false
    @Volatile private var ocrActive = false
    private var ocrStart = 0L
    private val ocrCounts = mutableMapOf<String, Int>()

    /** 글자 읽기 시작: 약 2.5초 동안 여러 장면을 읽고, 같은 코드가 2번 이상 나오면 확정 */
    fun startOcr() { ocrStartRequested = true }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) { proxy.close(); return }
        val rotation = proxy.imageInfo.rotationDegrees
        val image = InputImage.fromMediaImage(media, rotation)
        val uprightW = if (rotation % 180 == 0) proxy.width else proxy.height
        val uprightH = if (rotation % 180 == 0) proxy.height else proxy.width

        if (ocrStartRequested) {
            ocrStartRequested = false
            synchronized(ocrCounts) { ocrCounts.clear() }
            ocrStart = SystemClock.elapsedRealtime()
            ocrActive = true
        }
        if (ocrActive) {
            if (SystemClock.elapsedRealtime() - ocrStart > OCR_TIMEOUT_MS) {
                ocrActive = false
                main.post { onOcr(null) }
                proxy.close()
                return
            }
            val region = guideRegion(uprightW, uprightH)
            textRecognizer.process(image)
                .addOnSuccessListener { t ->
                    if (!ocrActive) return@addOnSuccessListener
                    var found: String? = null
                    synchronized(ocrCounts) {
                        for (block in t.textBlocks) for (line in block.lines) {
                            val b = line.boundingBox ?: continue
                            if (!region.contains(b.centerX(), b.centerY())) continue
                            EpmaCode.validCandidates(line.text).mapNotNull { snapCode(it) }.distinct()
                                .forEach { c -> ocrCounts[c] = (ocrCounts[c] ?: 0) + 1 }
                        }
                        val sure = ocrCounts.filter { it.value >= 2 }
                        found = sure.keys.firstOrNull { preferCode(it) } ?: sure.maxByOrNull { it.value }?.key
                    }
                    found?.let { code ->
                        ocrActive = false
                        main.post { onOcr(code) }
                    }
                }
                .addOnCompleteListener { proxy.close() }
            main.post { onDetection(null) }
            return
        }

        if (paused) {
            main.post { onDetection(null) }
            proxy.close()
            return
        }

        scanner.process(image)
            .addOnSuccessListener { list ->
                onQr?.let { cb ->
                    list.firstOrNull { it.format == Barcode.FORMAT_QR_CODE }?.rawValue?.let { raw -> main.post { cb(raw) } }
                }
                // 화면 가운데에 가장 가까운, 받아들일 수 있는 바코드 하나만 사용
                val cx = uprightW / 2f
                val cy = uprightH / 2f
                val best = list
                    .mapNotNull { b -> b.rawValue?.let { EpmaCode.normalize(it) to b } }
                    .filter { (code, _) -> code.isNotEmpty() && acceptCode(code) }
                    .filter { (_, b) ->
                        if (!onlyVisible) return@filter true
                        val r = b.boundingBox ?: return@filter false
                        VisibleArea.contains(uprightW, uprightH, viewW, viewH, r.left, r.top, r.right, r.bottom)
                    }
                    .minByOrNull { (_, b) ->
                        val r = b.boundingBox ?: Rect(0, 0, 0, 0)
                        val dx = r.exactCenterX() - cx
                        val dy = r.exactCenterY() - cy
                        dx * dx + dy * dy
                    }
                val code = best?.first
                val confirmed = tracker.onFrame(code)
                val box = best?.second?.boundingBox
                main.post {
                    onDetection(box?.let { Detection(it, uprightW, uprightH, tracker.currentStreak >= 2 || confirmed != null) })
                    if (confirmed != null) onConfirmed(confirmed)
                }
            }
            .addOnCompleteListener { proxy.close() }
    }

    /** 화면 가운데 가이드 상자(보이는 영역의 가로 90% × 세로 50%)를 이미지 좌표로 */
    private fun guideRegion(iw: Int, ih: Int): Rect {
        val vw = viewW
        val vh = viewH
        if (vw <= 0 || vh <= 0) return Rect(0, ih / 4, iw, ih * 3 / 4)
        val scale = maxOf(vw.toFloat() / iw, vh.toFloat() / ih)
        val visW = vw / scale
        val visH = vh / scale
        val cx = iw / 2f
        val cy = ih / 2f
        return Rect((cx - visW * 0.45f).toInt(), (cy - visH * 0.25f).toInt(), (cx + visW * 0.45f).toInt(), (cy + visH * 0.25f).toInt())
    }

    companion object {
        const val OCR_TIMEOUT_MS = 2500L
    }

    fun close() {
        scanner.close()
        textRecognizer.close()
    }
}
