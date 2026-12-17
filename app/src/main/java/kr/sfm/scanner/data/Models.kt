package kr.sfm.scanner.data

import org.json.JSONArray
import org.json.JSONObject

enum class WorkType(val label: String, val epmaOutType: String) {
    INVENTORY("재고조사", ""),
    OUTBOUND("출고 전 검사", "1"),
    RETURN("반품 조사", "2"),
    OTHER("기타", ""),
}

enum class InputMethod(val label: String) {
    CAMERA("카메라"),
    SCANNER("블루투스"),
    OCR("글자 읽기"),
    MANUAL("직접 입력"),
    HANDWRITING("손글씨"),
}

enum class SlipSource { NONE, AUTO, CHECK, MANUAL }

/**
 * EPMA 출고등록(파일) 양식용 예비 칸.
 * 지금은 비워 두고, 나중에 "EPMA 출고등록용" 내보내기를 붙일 때 채웁니다.
 *  출고구분(1 출고 / 2 반품), 출고일자, 창고코드, 매장코드, 행사코드
 */
data class EpmaFields(
    var outType: String = "",
    var outDate: String = "",
    var warehouseCode: String = "",
    var storeCode: String = "",
    var eventCode: String = "00",
) {
    fun toJson() = JSONObject().apply {
        put("outType", outType); put("outDate", outDate); put("warehouseCode", warehouseCode)
        put("storeCode", storeCode); put("eventCode", eventCode)
    }

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) EpmaFields() else EpmaFields(
            o.optString("outType"), o.optString("outDate"), o.optString("warehouseCode"),
            o.optString("storeCode"), o.optString("eventCode", "00"),
        )
    }
}

data class ScanRecord(
    val id: Long,
    var code: String,
    var qty: Int,
    var boxNo: Int,
    var method: InputMethod,
    val time: Long,
    var editedFrom: String? = null,
    var reason: String? = null,
    /** 줄 단위 창고코드 (나중에 창고 규칙으로 채움) */
    var warehouseCode: String = "",
) {
    fun toJson() = JSONObject().apply {
        put("id", id); put("code", code); put("qty", qty); put("box", boxNo)
        put("method", method.name); put("time", time)
        put("editedFrom", editedFrom ?: JSONObject.NULL); put("reason", reason ?: JSONObject.NULL)
        put("wh", warehouseCode)
    }

    companion object {
        fun fromJson(o: JSONObject) = ScanRecord(
            id = o.getLong("id"),
            code = o.getString("code"),
            qty = o.optInt("qty", 1),
            boxNo = o.optInt("box", 1),
            method = runCatching { InputMethod.valueOf(o.getString("method")) }.getOrDefault(InputMethod.CAMERA),
            time = o.optLong("time"),
            editedFrom = o.optString("editedFrom").takeIf { !o.isNull("editedFrom") && it.isNotEmpty() },
            reason = o.optString("reason").takeIf { !o.isNull("reason") && it.isNotEmpty() },
            warehouseCode = o.optString("wh"),
        )
    }
}

data class Box(
    val no: Int,
    var slip: String = "",
    var slipSource: SlipSource = SlipSource.NONE,
    var matchPct: Int = 0,
    var candidates: List<Pair<String, Int>> = emptyList(),
    var done: Boolean = false,
) {
    fun toJson() = JSONObject().apply {
        put("no", no); put("slip", slip); put("src", slipSource.name); put("pct", matchPct); put("done", done)
        put("cand", JSONArray().apply { candidates.forEach { put(JSONObject().put("s", it.first).put("p", it.second)) } })
    }

    companion object {
        fun fromJson(o: JSONObject): Box {
            val cand = o.optJSONArray("cand")
            val list = mutableListOf<Pair<String, Int>>()
            if (cand != null) for (i in 0 until cand.length()) {
                val c = cand.getJSONObject(i); list += c.getString("s") to c.getInt("p")
            }
            return Box(
                o.getInt("no"), o.optString("slip"),
                runCatching { SlipSource.valueOf(o.getString("src")) }.getOrDefault(SlipSource.NONE),
                o.optInt("pct"), list, o.optBoolean("done"),
            )
        }
    }
}

data class ExpectedLine(val slip: String, val code: String, val qty: Int) {
    fun toJson() = JSONObject().put("slip", slip).put("code", code).put("qty", qty)

    companion object {
        fun fromJson(o: JSONObject) = ExpectedLine(o.optString("slip"), o.getString("code"), o.optInt("qty", 1))
    }
}

data class Session(
    val id: String,
    var type: WorkType,
    var worker: String,
    var place: String,
    val createdAt: Long,
    var boxMode: Boolean,
    var strictFormat: Boolean = true,
    val boxes: MutableList<Box> = mutableListOf(Box(1)),
    var currentBox: Int = 1,
    val records: MutableList<ScanRecord> = mutableListOf(),
    val expected: MutableList<ExpectedLine> = mutableListOf(),
    var expectedSource: String = "",
    val epma: EpmaFields = EpmaFields(),
    /** 작업 완료 표시 (완료 전까지는 첫 화면에 "진행 중"으로 보임) */
    var finished: Boolean = false,
) {
    /** 목록·제목에 보이는 이름: 예전 작업은 장소, 새 작업(v1.05~)은 시작 시각 */
    val label: String get() = "${type.label} · " + place.ifEmpty {
        java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.KOREA).format(java.util.Date(createdAt))
    }

    fun toJson() = JSONObject().apply {
        put("v", 1)
        put("id", id); put("type", type.name); put("worker", worker); put("place", place)
        put("createdAt", createdAt); put("boxMode", boxMode); put("strict", strictFormat)
        put("currentBox", currentBox); put("expectedSource", expectedSource); put("finished", finished)
        put("boxes", JSONArray().apply { boxes.forEach { put(it.toJson()) } })
        put("records", JSONArray().apply { records.forEach { put(it.toJson()) } })
        put("expected", JSONArray().apply { expected.forEach { put(it.toJson()) } })
        put("epma", epma.toJson())
    }

    companion object {
        fun fromJson(o: JSONObject): Session {
            val s = Session(
                id = o.getString("id"),
                type = runCatching { WorkType.valueOf(o.getString("type")) }.getOrDefault(WorkType.OTHER),
                worker = o.optString("worker"),
                place = o.optString("place"),
                createdAt = o.optLong("createdAt"),
                boxMode = o.optBoolean("boxMode", true),
                strictFormat = o.optBoolean("strict", true),
                boxes = mutableListOf(),
                currentBox = o.optInt("currentBox", 1),
                expectedSource = o.optString("expectedSource"),
                epma = EpmaFields.fromJson(o.optJSONObject("epma")),
                finished = o.optBoolean("finished", false),
            )
            o.optJSONArray("boxes")?.let { a -> for (i in 0 until a.length()) s.boxes += Box.fromJson(a.getJSONObject(i)) }
            if (s.boxes.isEmpty()) s.boxes += Box(1)
            o.optJSONArray("records")?.let { a -> for (i in 0 until a.length()) s.records += ScanRecord.fromJson(a.getJSONObject(i)) }
            o.optJSONArray("expected")?.let { a -> for (i in 0 until a.length()) s.expected += ExpectedLine.fromJson(a.getJSONObject(i)) }
            return s
        }
    }

    fun boxRecords(no: Int) = records.filter { it.boxNo == no }
    fun boxQty(no: Int) = boxRecords(no).sumOf { it.qty }
    fun totalQty() = records.sumOf { it.qty }
}
