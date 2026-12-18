package kr.sfm.scanner.scan

import android.graphics.Rect
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kr.sfm.scanner.domain.Handwriting.Glyph

/**
 * 손글씨 모드: 사진 한 장을 찍어 가이드 상자 안의 글자를 글자 단위(확신도 포함)로 읽음.
 * 판독(규칙·목록 대조)은 domain.Handwriting 이 맡음.
 */
class HandOcr {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** 사진을 찍고 읽음. 결과는 메인 스레드로 */
    fun shoot(
        context: android.content.Context,
        capture: ImageCapture,
        viewW: Int,
        viewH: Int,
        onDone: (List<Glyph>) -> Unit,
        onError: (String) -> Unit,
    ) {
        val main = ContextCompat.getMainExecutor(context)
        capture.takePicture(main, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) = read(image, viewW, viewH, onDone, onError)
            override fun onError(e: ImageCaptureException) = onError("사진을 찍지 못했어요")
        })
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun read(proxy: ImageProxy, viewW: Int, viewH: Int, onDone: (List<Glyph>) -> Unit, onError: (String) -> Unit) {
        val media = proxy.image
        if (media == null) { proxy.close(); onError("사진을 읽지 못했어요"); return }
        val rotation = proxy.imageInfo.rotationDegrees
        val w = if (rotation % 180 == 0) proxy.width else proxy.height
        val h = if (rotation % 180 == 0) proxy.height else proxy.width
        val region = guideRegion(w, h, viewW, viewH)
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { t -> onDone(glyphs(t, region)) }
            .addOnFailureListener { onError("글자를 읽지 못했어요") }
            .addOnCompleteListener { proxy.close() }
    }

    /** 상자 안의 줄을 위→아래, 왼쪽→오른쪽으로 이어 글자 단위로 */
    private fun glyphs(t: Text, region: Rect): List<Glyph> {
        val lines = t.textBlocks.flatMap { it.lines }.filter { l ->
            val b = l.boundingBox ?: return@filter false
            region.contains(b.centerX(), b.centerY())
        }.sortedWith(compareBy({ (it.boundingBox?.top ?: 0) / 40 }, { it.boundingBox?.left ?: 0 }))
        // 글자 수가 가장 많은 줄을 먼저 보고, 15자가 안 되면 다른 줄도 이어 붙임
        val main = lines.maxByOrNull { l -> l.text.count { it.isLetterOrDigit() } } ?: return emptyList()
        // 같은 높이에 있는 줄만 이어 붙임 (위·아래 인쇄 글자는 섞지 않음)
        val mb = main.boundingBox
        val use = if (mb == null) listOf(main) else lines.filter { l ->
            val b = l.boundingBox ?: return@filter false
            b.centerY() in mb.top..mb.bottom
        }.sortedBy { it.boundingBox?.left ?: 0 }
        val out = ArrayList<Glyph>()
        for (line in use) for (el in line.elements) {
            val symbols = runCatching { el.symbols }.getOrNull().orEmpty()
            if (symbols.isNotEmpty()) {
                for (sym in symbols) {
                    val conf = runCatching { sym.confidence }.getOrDefault(0.5f)
                    sym.text.filter { it.isLetterOrDigit() }.forEach { out += Glyph(it.uppercaseChar(), conf) }
                }
            } else {
                val conf = runCatching { el.confidence }.getOrDefault(0.5f)
                el.text.filter { it.isLetterOrDigit() }.forEach { out += Glyph(it.uppercaseChar(), conf) }
            }
        }
        return out
    }

    fun close() = recognizer.close()

    companion object {
        /** 화면 가이드 상자(보이는 영역의 가로 90% × 세로 40%)를 사진 좌표로 */
        fun guideRegion(iw: Int, ih: Int, vw: Int, vh: Int): Rect {
            if (vw <= 0 || vh <= 0) return Rect(0, ih * 3 / 10, iw, ih * 7 / 10)
            val scale = maxOf(vw.toFloat() / iw, vh.toFloat() / ih)
            val visW = vw / scale
            val visH = vh / scale
            val cx = iw / 2f
            val cy = ih / 2f
            return Rect((cx - visW * 0.45f).toInt(), (cy - visH * 0.20f).toInt(), (cx + visW * 0.45f).toInt(), (cy + visH * 0.20f).toInt())
        }
        const val GUIDE_W = 0.9f
        const val GUIDE_H = 0.4f
    }
}
