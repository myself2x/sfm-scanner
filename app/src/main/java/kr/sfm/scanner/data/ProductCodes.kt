package kr.sfm.scanner.data

import android.content.Context
import java.io.File

/**
 * 상품 코드 목록 (데이터 메뉴 · 앱 전체 공용)
 *  - EPMA에서 받은 단품코드 엑셀을 넣어 둠
 *  - 손글씨 코드를 읽을 때 비교용으로 씀
 *  - 작업마다 넣는 대조 목록과는 따로 보관
 */
class ProductCodes(context: Context) {
    private val file = File(context.filesDir, "product_codes.txt")
    private val prefs = context.getSharedPreferences("product_codes", Context.MODE_PRIVATE)

    @Volatile private var cache: Set<String>? = null

    val count: Int get() = prefs.getInt("count", 0)
    val loadedAt: Long get() = prefs.getLong("loadedAt", 0L)
    val source: String get() = prefs.getString("source", "").orEmpty()

    /** 갱신 기록: 시각|건수|파일 이름 (최근 10건) */
    val history: List<Triple<Long, Int, String>>
        get() = prefs.getString("history", "").orEmpty().lines().filter { it.isNotBlank() }.mapNotNull { l ->
            val p = l.split('|', limit = 3)
            val t = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            Triple(t, p.getOrNull(1)?.toIntOrNull() ?: 0, p.getOrNull(2).orEmpty())
        }

    fun isEmpty() = count == 0

    /** 마지막 갱신 후 지난 날 수 */
    fun ageDays(now: Long = System.currentTimeMillis()): Int =
        if (loadedAt == 0L) 0 else ((now - loadedAt) / 86_400_000L).toInt()

    fun isStale(now: Long = System.currentTimeMillis()) = !isEmpty() && ageDays(now) >= STALE_DAYS

    fun codes(): Set<String> {
        cache?.let { return it }
        val set = if (file.exists()) file.readLines().filter { it.isNotBlank() }.toHashSet() else hashSetOf()
        cache = set
        return set
    }

    /** 목록 전체를 새 것으로 바꿈 */
    fun replace(codes: Collection<String>, sourceName: String) {
        val list = codes.distinct().sorted()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(list.joinToString("\n"))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        cache = list.toHashSet()
        val now = System.currentTimeMillis()
        val hist = (listOf("$now|${list.size}|${sourceName.replace('|', ' ').replace('\n', ' ')}") +
            prefs.getString("history", "").orEmpty().lines().filter { it.isNotBlank() }).take(10)
        prefs.edit().putInt("count", list.size).putLong("loadedAt", now).putString("source", sourceName)
            .putString("history", hist.joinToString("\n")).apply()
    }

    fun clear() {
        file.delete()
        cache = emptySet()
        prefs.edit().putInt("count", 0).putLong("loadedAt", 0L).putString("source", "").apply()
    }

    companion object {
        /** 이 날 수가 지나면 첫 화면에 "갱신 필요" 표시 */
        const val STALE_DAYS = 30
    }
}
