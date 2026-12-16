package kr.sfm.scanner.io

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kr.sfm.scanner.data.Session
import kr.sfm.scanner.domain.Compare
import kr.sfm.scanner.domain.EpmaCode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 내보내기 형식. 형식을 갈아 끼우는 구조라, 나중에
 * "EPMA 출고등록용"(출고구분·출고일자·창고코드·매장코드·행사코드·단품코드·수량) 형식을
 * 이 인터페이스로 하나 추가하면 됩니다. 필요한 칸은 Session.epma / ScanRecord.warehouseCode에 이미 있습니다.
 */
interface SessionExporter {
    val title: String
    fun fileName(s: Session): String
    fun build(s: Session): ByteArray
}

private val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA)
private val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.KOREA)

private fun safe(s: String) = s.replace(Regex("[^0-9A-Za-z가-힣_-]"), "")

/** 조사용 엑셀: 박스별 상세 · 박스 요약 · 전체 합계 · (대조 결과) · (재부착 필요) */
object ResearchExporter : SessionExporter {
    override val title = "조사용 엑셀"

    override fun fileName(s: Session) =
        "${safe(s.type.label)}_${safe(s.worker).ifEmpty { "작업자" }}_${safe(s.place).ifEmpty { "장소" }}_${dayFmt.format(Date(s.createdAt))}.xlsx"

    override fun build(s: Session): ByteArray {
        val w = XlsxWriter()
        val slipOf = s.boxes.associate { it.no to it.slip }

        w.sheet(
            "박스별 상세",
            listOf("박스", "전표번호", "제품코드", "브랜드", "사이즈", "수량", "입력방식", "수정 전 코드", "사유", "시각", "작업자", "장소"),
            s.records.sortedWith(compareBy({ it.boxNo }, { it.time })).map { r ->
                listOf(
                    r.boxNo, slipOf[r.boxNo].orEmpty(), r.code, r.code.take(2),
                    if (r.code.length == EpmaCode.LENGTH) r.code.takeLast(2) else "",
                    r.qty, if (r.editedFrom != null) "${r.method.label}→수정" else r.method.label,
                    r.editedFrom.orEmpty(), r.reason.orEmpty(), timeFmt.format(Date(r.time)), s.worker, s.place,
                )
            },
            listOf(6, 14, 20, 8, 8, 6, 14, 20, 16, 20, 10, 14),
        )

        w.sheet(
            "박스 요약",
            listOf("박스", "전표번호", "매칭", "일치율(%)", "종류 수", "총수량"),
            s.boxes.filter { s.boxQty(it.no) > 0 }.map { b ->
                val recs = s.boxRecords(b.no)
                listOf(b.no, b.slip, b.slipSource.name, b.matchPct, recs.map { it.code }.distinct().size, recs.sumOf { it.qty })
            },
            listOf(6, 14, 10, 10, 10, 10),
        )

        w.sheet(
            "전체 합계",
            listOf("제품코드", "수량"),
            s.records.groupBy { it.code }.toSortedMap().map { (code, rs) -> listOf(code, rs.sumOf { it.qty }) },
            listOf(20, 8),
        )

        if (s.expected.isNotEmpty()) {
            if (Compare.hasSlips(s)) {
                val rows = mutableListOf<List<Any?>>()
                Compare.bySlip(s).forEach { sum ->
                    sum.lines.forEach { l ->
                        rows += listOf(
                            sum.slip.ifEmpty { "(전표 없음)" }, sum.boxes.joinToString(","), l.code,
                            l.expected, l.scanned, l.diff, if (sum.unscanned) "미조사" else l.status.label,
                        )
                    }
                }
                w.sheet("전표별 대조", listOf("전표번호", "박스", "제품코드", "예정", "스캔", "차이", "상태"), rows, listOf(14, 10, 20, 8, 8, 8, 10))
            } else {
                w.sheet(
                    "대조 결과",
                    listOf("제품코드", "예정", "스캔", "차이", "상태"),
                    Compare.overall(s).map { listOf(it.code, it.expected, it.scanned, it.diff, it.status.label) },
                    listOf(20, 8, 8, 8, 10),
                )
            }
        }

        val relabel = s.records.filter { it.reason != null }
        if (relabel.isNotEmpty()) {
            w.sheet(
                "재부착 필요",
                listOf("박스", "제품코드", "수량", "사유"),
                relabel.map { listOf(it.boxNo, it.code, it.qty, it.reason.orEmpty()) },
                listOf(6, 20, 6, 18),
            )
        }
        return w.toBytes()
    }
}

object ExportIo {
    val exporters: List<SessionExporter> = listOf(ResearchExporter)

    private fun write(context: Context, exporter: SessionExporter, s: Session): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, exporter.fileName(s))
        f.writeBytes(exporter.build(s))
        return f
    }

    fun shareIntent(context: Context, exporter: SessionExporter, s: Session): Intent {
        val f = write(context, exporter, s)
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, f.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "엑셀 공유")
    }

    /** 폰의 "다운로드" 폴더에 저장. 저장한 파일 이름을 돌려줌 */
    fun saveToDownloads(context: Context, exporter: SessionExporter, s: Session): String? {
        val name = exporter.fileName(s)
        val bytes = exporter.build(s)
        return if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SFM스캐너")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
            name
        } else null
    }
}
