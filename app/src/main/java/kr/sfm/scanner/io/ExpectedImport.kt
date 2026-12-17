package kr.sfm.scanner.io

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kr.sfm.scanner.data.ExpectedLine
import kr.sfm.scanner.domain.EpmaCode

/** 대조 목록 불러오기 결과 */
data class ImportResult(
    val source: String,
    val kind: String,
    val lines: List<ExpectedLine>,
    val badCodes: List<String>,
) {
    val slips get() = lines.map { it.slip }.filter { it.isNotEmpty() }.distinct()
    val kinds get() = lines.map { it.code }.distinct().size
    val total get() = lines.sumOf { it.qty }
}

/**
 * 엑셀·PDF·붙여넣은 글자에서 제품코드·수량·(전표번호)를 뽑아냄.
 *  - 제목 줄이 있으면 칸 이름으로 찾음 (코드/단품코드, 수량, 출고번호/전표번호)
 *  - 제목 줄이 없으면 EPMA 코드 모양으로 코드 칸을 찾고, 숫자 칸을 수량으로 봄
 *  - 같은 코드(같은 전표)는 수량을 합침, 수량이 비면 1
 *  - 품명·금액 등 다른 칸은 무시
 *  - EPMA 화면처럼 출고번호가 첫 줄에만 있고 아래가 비어 있으면 위 값을 이어서 씀
 */
object ExpectedImport {

    fun fromUri(context: Context, uri: Uri): ImportResult {
        val (name, kind, rows) = readRows(context, uri)
        return fromRows(rows, name, kind)
    }

    /** 파일을 표(줄·칸)로 읽음: 엑셀·PDF·CSV/글자 */
    fun readRows(context: Context, uri: Uri): Triple<String, String, List<List<String>>> {
        val name = displayName(context, uri) ?: "파일"
        val mime = context.contentResolver.getType(uri).orEmpty()
        val lower = name.lowercase()
        return when {
            mime == "application/pdf" || lower.endsWith(".pdf") -> {
                PDFBoxResourceLoader.init(context.applicationContext)
                val text = context.contentResolver.openInputStream(uri)!!.use { input ->
                    PDDocument.load(input).use { doc -> PDFTextStripper().apply { sortByPosition = true }.getText(doc) }
                }
                Triple(name, "PDF", text.lines().map { it.trim().split(Regex("\\s+")) })
            }
            mime.contains("spreadsheetml") || lower.endsWith(".xlsx") -> {
                val rows = context.contentResolver.openInputStream(uri)!!.use { XlsxReader.read(it) }
                Triple(name, "엑셀", rows)
            }
            else -> {
                val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                Triple(name, "붙여넣기", textRows(text))
            }
        }
    }

    fun textRows(text: String): List<List<String>> = text.lines().map { line ->
        when {
            line.contains('\t') -> line.split('\t')
            line.contains(',') -> line.split(',')
            else -> line.trim().split(Regex("\\s+"))
        }.map { it.trim() }
    }

    fun fromText(text: String, source: String = "붙여넣기"): ImportResult = fromRows(textRows(text), source, "붙여넣기")

    /** 상품 코드 목록용: 수량 없이 코드만 뽑음 (코드, 형식 오류) */
    fun codesOnly(rows: List<List<String>>): Pair<List<String>, List<String>> {
        var codeCol = -1
        var start = 0
        for ((i, r) in rows.take(10).withIndex()) {
            val norm = r.map { it.replace(" ", "").uppercase() }
            val c = norm.indexOfFirst { h -> CODE_HEADERS.any { it.uppercase() == h } }
            if (c >= 0) { codeCol = c; start = i + 1; break }
        }
        val codes = LinkedHashSet<String>()
        val bad = LinkedHashSet<String>()
        for (r in rows.drop(start)) {
            val cells = if (codeCol >= 0) listOfNotNull(r.getOrNull(codeCol)) else r
            for (cell in cells) {
                val code = EpmaCode.normalize(cell)
                if (code.isEmpty()) continue
                when {
                    EpmaCode.isValid(code) -> codes += code
                    codeCol >= 0 && code.length >= 10 -> bad += code
                    codeCol < 0 && code.length == EpmaCode.LENGTH && EpmaCode.LOOSE.matches(code) -> bad += code
                }
            }
        }
        return codes.toList() to bad.toList()
    }

    private val CODE_HEADERS = listOf("단품코드", "단품/MAKER코드", "제품코드", "바코드", "코드")
    private val QTY_HEADERS = listOf("수량", "출고수량", "QTY")
    private val SLIP_HEADERS = listOf("출고번호", "전표번호", "전표", "반품번호")

    fun fromRows(rows: List<List<String>>, source: String, kind: String): ImportResult {
        var codeCol = -1
        var qtyCol = -1
        var slipCol = -1
        var start = 0
        // 제목 줄 찾기 (앞 10줄 안에서)
        for ((i, r) in rows.take(10).withIndex()) {
            val norm = r.map { it.replace(" ", "").uppercase() }
            val c = norm.indexOfFirst { h -> CODE_HEADERS.any { it.uppercase() == h } }
            if (c >= 0) {
                codeCol = c
                qtyCol = norm.indexOfFirst { h -> QTY_HEADERS.any { it.uppercase() == h } }
                slipCol = norm.indexOfFirst { h -> SLIP_HEADERS.any { it.uppercase() == h } }
                start = i + 1
                break
            }
        }

        val merged = linkedMapOf<Pair<String, String>, Int>()
        val bad = mutableListOf<String>()
        var lastSlip = ""
        for (r in rows.drop(start)) {
            if (r.all { it.isBlank() }) continue
            val code: String
            val qty: Int
            var slip = ""
            if (codeCol >= 0) {
                code = EpmaCode.normalize(r.getOrNull(codeCol).orEmpty())
                qty = r.getOrNull(qtyCol)?.replace(",", "")?.trim()?.toDoubleOrNull()?.toInt() ?: 1
                if (slipCol >= 0) {
                    slip = r.getOrNull(slipCol).orEmpty().trim()
                    if (slip.isEmpty()) slip = lastSlip else lastSlip = slip
                }
            } else {
                // 제목 줄 없음: 모양으로 판단
                val idx = r.indexOfFirst { EpmaCode.LOOSE.matches(EpmaCode.normalize(it)) }
                if (idx < 0) continue
                code = EpmaCode.normalize(r[idx])
                val others = r.filterIndexed { i, _ -> i != idx }.map { it.replace(",", "") }
                slip = others.firstOrNull { it.length >= 8 && it.all(Char::isDigit) }.orEmpty()
                if (slip.isEmpty()) slip = lastSlip else lastSlip = slip
                qty = others.filter { it != slip }.lastOrNull { t -> t.toIntOrNull()?.let { it in 1..9999 } == true }?.toInt() ?: 1
            }
            if (code.isEmpty() || qty <= 0) continue
            if (!EpmaCode.isValid(code)) {
                // 코드 칸이 비었거나 소계·합계 줄이면 조용히 건너뜀
                if (code.length >= 10) bad += code
                continue
            }
            val key = slip to code
            merged[key] = (merged[key] ?: 0) + qty
        }
        val lines = merged.map { (k, q) -> ExpectedLine(k.first, k.second, q) }
        return ImportResult(source, kind, lines, bad.distinct())
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
}
