package kr.sfm.scanner.domain

/**
 * 손글씨 코드 판독 (v1.05)
 *
 * 사진에서 읽은 글자(글자마다 확신도)를 받아
 *  1. 자리별 규칙을 먼저 적용하고 (숫자 자리의 O→0, I→1, S→5 …)
 *  2. 지금 작업의 대조 목록이 있으면 그것과,
 *  3. 없거나 맞는 게 없으면 전체 상품 코드 목록과 비교하고,
 *  4. 목록이 없으면 규칙만으로 정하고 애매한 자리는 빨간색으로 표시합니다.
 *  5. 목록에서 둘 이상이 똑같이 맞으면 서로 다른 자리를 빨간색으로 표시합니다.
 */
object Handwriting {

    /** 사진에서 읽은 글자 하나 */
    data class Glyph(val ch: Char, val conf: Float)

    /** 판독 결과: 늘 15칸 한 줄 */
    data class Result(
        val chars: CharArray,
        val red: BooleanArray,
        /** 어디서 정했는지: "대조 목록" / "상품 코드 목록" / "규칙" */
        val basis: String,
        /** 목록에서 똑같이 맞은 후보 수 (1이면 하나로 정해짐) */
        val ties: Int,
    ) {
        val code get() = String(chars)
        val redCount get() = red.count { it }
    }

    private const val L = EpmaCode.LENGTH
    private const val DIGITS = "0123456789"
    private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val ALNUM = DIGITS + LETTERS

    /**
     * 자리별로 올 수 있는 글자 (자판에 먼저 보이는 글자).
     * 1~2 브랜드, 3 연도, 4 시즌(0·1·2), 5 성별(M·F), 6 숫자, 7~9 숫자·영문,
     * 10 숫자, 11 컬러 영문, 12 영문·숫자, 13 숫자, 14~15 사이즈(숫자, FR 같은 영문도 있음)
     */
    val PREFERRED: List<String> = listOf(
        ALNUM, ALNUM, ALNUM, "012", "MF",
        DIGITS, ALNUM, ALNUM, ALNUM, DIGITS,
        LETTERS, ALNUM, DIGITS, ALNUM, ALNUM,
    )

    /** 숫자가 대부분인 자리: 숫자·영문 둘 다 가능하지만 애매하면 숫자 쪽으로 */
    private val MOSTLY_DIGIT = setOf(6, 11, 13, 14)

    /** 모양이 비슷해 서로 헷갈리는 글자 */
    private val LOOKALIKE: Map<Char, String> = mapOf(
        'O' to "0DQ", '0' to "ODQ", 'D' to "0O", 'Q' to "0O",
        'I' to "1LT", '1' to "ILT7", 'L' to "1I", 'T' to "17I", '7' to "1T",
        'Z' to "2", '2' to "Z",
        'S' to "5", '5' to "S",
        'B' to "8", '8' to "B",
        'G' to "6", '6' to "G",
        'A' to "4", '4' to "A",
        'g' to "9", '9' to "g",
        'U' to "V", 'V' to "U",
        'M' to "NHW", 'N' to "MH", 'H' to "MN", 'W' to "M",
        'F' to "EP", 'E' to "F", 'P' to "F",
        'C' to "G", 'K' to "X", 'X' to "K", 'Y' to "V",
    )

    /** 확신도가 이보다 낮으면 빨간색 */
    private const val LOW = 0.6f

    private class Slot(val cands: Map<Char, Float>, val sure: Boolean)

    /** 15칸 각각에 들어갈 수 있는 글자와 점수 */
    private fun slots(glyphs: List<Glyph>): List<Slot> = (0 until L).map { i ->
        val g = glyphs.getOrNull(i)
        val pref = PREFERRED[i]
        if (g == null) return@map Slot(emptyMap(), false)
        val c = g.ch.uppercaseChar()
        val conf = g.conf.coerceIn(0f, 1f)
        val m = linkedMapOf<Char, Float>()
        if (c in pref) m[c] = conf
        (LOOKALIKE[c] ?: LOOKALIKE[g.ch] ?: "").forEach { alt ->
            if (alt in pref && alt !in m) m[alt] = if (c in pref) (1f - conf) * 0.8f else 0.7f
        }
        if (i in MOSTLY_DIGIT) {
            // 숫자가 대부분인 자리: 숫자 후보를 조금 올려 줌
            for (k in m.keys.toList()) if (k.isDigit()) m[k] = (m[k]!! + 0.15f).coerceAtMost(1f)
        }
        val sorted = m.entries.sortedByDescending { it.value }
        val top = sorted.firstOrNull()?.value ?: 0f
        val second = sorted.getOrNull(1)?.value ?: 0f
        Slot(m, top >= LOW && top - second >= 0.25f)
    }

    /** 읽은 글자 줄을 15칸으로 맞춤: 길면 규칙에 가장 잘 맞는 15칸, 짧으면 뒤를 비움 */
    fun fitTo15(glyphs: List<Glyph>): List<Glyph> {
        if (glyphs.size <= L) return glyphs
        var best = 0
        var bestScore = -1f
        for (start in 0..(glyphs.size - L)) {
            val sc = slots(glyphs.subList(start, start + L)).sumOf { (it.cands.values.maxOrNull() ?: 0f).toDouble() }.toFloat()
            if (sc > bestScore) { bestScore = sc; best = start }
        }
        return glyphs.subList(best, best + L)
    }

    /**
     * @param expected 지금 작업의 대조 목록 코드 (없으면 빈 목록)
     * @param products 전체 상품 코드 목록 (없으면 빈 목록)
     */
    fun resolve(read: List<Glyph>, expected: Collection<String>, products: Collection<String>): Result {
        val glyphs = fitTo15(read)
        val sl = slots(glyphs)

        // 규칙만으로 정한 결과
        val ruleChars = CharArray(L) { i -> sl[i].cands.maxByOrNull { it.value }?.key ?: '?' }
        val ruleRed = BooleanArray(L) { i -> !sl[i].sure }

        fun tryList(list: Collection<String>, name: String): Result? {
            if (list.isEmpty()) return null
            data class Hit(val code: String, val miss: Int, val score: Float)
            val hits = ArrayList<Hit>()
            for (code in list) {
                if (code.length != L) continue
                var miss = 0
                var score = 0f
                for (i in 0 until L) {
                    val p = sl[i].cands[code[i]]
                    if (p == null) { miss++; if (miss > 3) break } else score += p
                }
                if (miss <= 3) hits += Hit(code, miss, score)
            }
            if (hits.isEmpty()) return null
            val minMiss = hits.minOf { it.miss }
            // 확실히 읽힌 자리가 틀리면 다른 상품일 수 있어 허용 폭을 좁힘
            val pool = hits.filter { it.miss == minMiss }.sortedByDescending { it.score }
            val bestScore = pool.first().score
            val tied = pool.filter { bestScore - it.score < 0.35f }
            val chosen = tied.first().code
            val red = BooleanArray(L) { i ->
                val differs = tied.any { it.code[i] != chosen[i] }
                val notRead = sl[i].cands[chosen[i]] == null   // 읽은 글자와 다름
                differs || notRead
            }
            // 목록과 3자리 넘게 다르면 쓰지 않음, 2~3자리 다르면 빨간색으로 그대로 보여줌
            return Result(chosen.toCharArray(), red, name, tied.size)
        }

        return tryList(expected, "대조 목록")
            ?: tryList(products, "상품 코드 목록")
            ?: Result(ruleChars, ruleRed, "규칙", 0)
    }

    /** 이 자리에서 고를 수 있는 글자 (자판) */
    fun keysFor(index: Int): String = PREFERRED.getOrElse(index) { ALNUM }
}
