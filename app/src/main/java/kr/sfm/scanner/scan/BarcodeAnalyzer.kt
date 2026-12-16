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
    @Volatile var ocrRequested = false

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null) { proxy.close(); return }
        val rotation = proxy.imageInfo.rotationDegrees
        val image = InputImage.fromMediaImage(media, rotation)
        val uprightW = if (rotation % 180 == 0) proxy.width else proxy.height
        val uprightH = if (rotation % 180 == 0) proxy.height else proxy.width

        if (ocrRequested) {
            ocrRequested = false
            textRecognizer.process(image)
                .addOnSuccessListener { t -> main.post { onOcr(EpmaCode.findInText(t.text)) } }
                .addOnFailureListener { main.post { onOcr(null) } }
                .addOnCompleteListener { proxy.close() }
            return
        }

        if (paused) {
            main.post { onDetection(null) }
            proxy.close()
            return
        }

        scanner.process(image)
            .addOnSuccessListener { list ->
                // 화면 가운데에 가장 가까운, 받아들일 수 있는 바코드 하나만 사용
                val cx = uprightW / 2f
                val cy = uprightH / 2f
                val best = list
                    .mapNotNull { b -> b.rawValue?.let { EpmaCode.normalize(it) to b } }
                    .filter { (code, _) -> code.isNotEmpty() && acceptCode(code) }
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

    fun close() {
        scanner.close()
        textRecognizer.close()
    }
}
