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

    /** 읽은 글자 g 자리에 x가 들어갈 때의 비용 (작을수록 비슷함) */
    private fun cost(g: Glyph?, x: Char): Float {
        if (g == null) return 0.7f
        val c = g.ch.uppercaseChar()
        if (x == c) return 0f
        if (x in (LOOKALIKE[c] ?: "")) return 0.35f
        // 확신이 낮게 읽힌 글자는 틀려도 덜 손해
        return 0.5f + 0.5f * g.conf.coerceIn(0f, 1f)
    }

    private fun costOf(glyphs: List<Glyph>, code: String, from: Int, to: Int): Float {
        var c = 0f
        for (i in from until to) c += cost(glyphs.getOrNull(i), code[i])
        return c
    }

    /** 목록에서 [from, to) 구간이 가장 가까운 값들 (비용, 후보들) */
    private fun nearest(glyphs: List<Glyph>, parts: Collection<String>, from: Int, to: Int): Pair<Float, List<String>>? {
        var best = Float.MAX_VALUE
        val scored = ArrayList<Pair<String, Float>>()
        for (pt in parts) {
            val c = costOf(glyphs, pt, from, to)
            scored += pt to c
            if (c < best) best = c
        }
        if (scored.isEmpty()) return null
        return best to scored.filter { it.second - best < 0.3f }.map { it.first }
    }

    /**
     * @param expected 지금 작업의 대조 목록 코드 (없으면 빈 목록)
     * @param products 전체 상품 코드 목록 (없으면 빈 목록)
     */
    fun resolve(read: List<Glyph>, expected: Collection<String>, products: Collection<String>): Result {
        val glyphs = fitTo15(read)
        val sl = slots(glyphs)

        // 규칙만으로 정한 결과
        val chars = CharArray(L) { i -> sl[i].cands.maxByOrNull { it.value }?.key ?: '?' }
        val red = BooleanArray(L) { i -> !sl[i].sure }

        // 목록의 값으로 [from, to) 구간을 채움.
        // 목록으로 하나로 정해지면 읽은 글자와 달라도 검정(목록이 판별), 후보끼리 다른 자리만 빨강.
        // 다만 목록과 꽤 다르게 읽혔으면(loose) 읽은 글자와 다른 자리도 빨강으로 확인받음.
        fun apply(chosen: String, ties: List<String>, from: Int, to: Int, loose: Boolean) {
            for (i in from until to) {
                chars[i] = chosen[i]
                val g = glyphs.getOrNull(i)
                val readSame = g != null && g.ch.uppercaseChar() == chosen[i]
                red[i] = ties.any { it[i] != chosen[i] } || (loose && !readSame)
            }
        }

        // 1) 전체 코드: 대조 목록 → 상품 코드 목록 순, 가장 가까운 코드 (15자 중 약 3자 넘게 다르면 쓰지 않음)
        for ((list, name) in listOf(expected to "대조 목록", products to "상품 코드 목록")) {
            val full = list.filter { it.length == L }
            val near = nearest(glyphs, full, 0, L) ?: continue
            if (near.first <= 3.0f) {
                val ties = near.second
                apply(ties.first(), ties, 0, L, loose = near.first > 1.5f)
                return Result(chars, red, name, ties.size)
            }
        }

        // 2) 전체 코드는 목록에 없음 (새 컬러·사이즈 등): 목록에 있는 값으로 앞부분만 맞춤
        val all = (expected + products).filter { it.length == L }
        if (all.isNotEmpty()) {
            // 브랜드+연도+시즌+성별+SFM코드 (앞 10자리)
            val style = nearest(glyphs, all.map { it.substring(0, 10) }.toHashSet(), 0, 10)
            if (style != null && style.first <= 2.5f) {
                apply(style.second.first(), style.second, 0, 10, loose = style.first > 1.2f)
                return Result(chars, red, "상품 코드 목록(스타일)", style.second.size)
            }
            // 브랜드 (앞 2자리): 목록에 없는 브랜드는 고르지 않음 (예: HU가 없으면 HU가 나오지 않음)
            val brand = nearest(glyphs, all.map { it.substring(0, 2) }.toHashSet(), 0, 2)
            if (brand != null) {
                apply(brand.second.first(), brand.second, 0, 2, loose = brand.first > 0.8f)
                return Result(chars, red, "상품 코드 목록(브랜드)", brand.second.size)
            }
        }

        // 3) 목록이 없으면 규칙만
        return Result(chars, red, "규칙", 0)
    }

    /** 이 자리에서 고를 수 있는 글자 (자판) */
    fun keysFor(index: Int): String = PREFERRED.getOrElse(index) { ALNUM }
}
