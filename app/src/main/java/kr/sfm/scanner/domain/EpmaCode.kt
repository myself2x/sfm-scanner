package kr.sfm.scanner.domain

/**
 * EPMA 단품코드 (15자리) 규칙.
 *
 *  BX  E2M  30003  A14  34
 *  │   │    │      │    └ 사이즈 (2자리, 영문/숫자)
 *  │   │    │      └ 컬러 (영문 1 + 영문·숫자 1 + 숫자 1)
 *  │   │    └ SFM코드 (5자리, 첫 자리 = 의류 종류)
 *  │   └ 연도(숫자·영문) + 시즌(0=시즌리스, 1=SS, 2=FW) + 카테고리(M=남성, F=여성)
 *  └ 브랜드코드 (2자리, 영문·숫자 — 1A 같은 코드도 있음)
 */
object EpmaCode {

    const val LENGTH = 15

    // 3번째(연도) = 숫자·영문, 4번째(시즌) = 0·1·2, 5번째(성별) = M·F·U, 6번째(SFM코드 첫 자리) = 숫자
    private val STRICT = Regex("^[0-9A-Z]{2}[0-9A-Z][0-2][MFU][0-9][0-9A-Z]{4}[A-Z][0-9A-Z][0-9][0-9A-Z]{2}$")

    /** EPMA 코드처럼 생긴 토큰 (불러오기용 느슨한 패턴) */
    val LOOSE = Regex("[A-Z0-9]{3}[0-2][MFU][0-9][A-Z0-9]{9}")

    /** 브랜드코드 → 이름. 전체 목록(약 190개)은 여기에 추가하면 됩니다. */
    val BRANDS: Map<String, String> = mapOf(
        "FM" to "Flower Mountain",
        "AD" to "Alden",
    )

    private val CATEGORY_KIND = mapOf(
        '1' to "수트", '2' to "자켓·파카·베스트", '3' to "바지", '4' to "셔츠",
        '5' to "니트", '6' to "티셔츠·스웻", '7' to "신발", '8' to "액세서리",
    )

    fun normalize(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }

    fun isValid(code: String): Boolean = STRICT.matches(code)

    data class Segment(val text: String, val ok: Boolean)

    /** 화면 표시용 구간: BX · E2M · 30003 · A14 · 34 */
    fun segments(code: String): List<Segment> {
        if (code.length < LENGTH) {
            // 입력 중인 코드: 들어온 만큼만 나눠서 보여줌
            val cuts = listOf(0, 2, 5, 10, 13, 15)
            val out = mutableListOf<Segment>()
            for (i in 0 until cuts.size - 1) {
                if (code.length <= cuts[i]) break
                out += Segment(code.substring(cuts[i], minOf(cuts[i + 1], code.length)), true)
            }
            return out
        }
        if (code.length > LENGTH) return listOf(Segment(code, false))
        val brand = code.substring(0, 2)
        val ysc = code.substring(2, 5)
        val sfm = code.substring(5, 10)
        val color = code.substring(10, 13)
        val size = code.substring(13, 15)
        return listOf(
            Segment(brand, brand.all { it.isLetterOrDigit() }),
            Segment(ysc, ysc[0].isLetterOrDigit() && ysc[1] in '0'..'2' && ysc[2] in "MFU"),
            Segment(sfm, sfm[0].isDigit() && sfm.all { it.isLetterOrDigit() }),
            Segment(color, color[0] in 'A'..'Z' && color[1].isLetterOrDigit() && color[2].isDigit()),
            Segment(size, size.all { it.isLetterOrDigit() }),
        )
    }

    /** 사람이 읽는 설명: Flower Mountain · 2026 FW 남성 · 신발 · 컬러 A13 · 사이즈 42 */
    fun describe(code: String): List<String> {
        if (code.length != LENGTH) return emptyList()
        val out = mutableListOf<String>()
        out += BRANDS[code.substring(0, 2)] ?: "브랜드 ${code.substring(0, 2)}"
        val year = yearOf(code[2])
        val season = when (code[3]) {
            '0' -> "시즌리스"
            '1' -> "SS"
            '2' -> "FW"
            else -> "시즌 ${code[3]}"
        }
        val cat = when (code[4]) { 'M' -> "남성"; 'F' -> "여성"; 'U' -> "공용"; else -> code[4].toString() }
        out += "${year ?: "?"} $season $cat"
        out += CATEGORY_KIND[code[5]] ?: "코드 ${code.substring(5, 10)}"
        out += "컬러 ${code.substring(10, 13)}"
        out += "사이즈 ${code.substring(13, 15)}"
        return out
    }

    /** 연도 자리: 1~9 = 2011~2019, 0 = 2020, A = 2021, B = 2022 … */
    fun yearOf(c: Char): Int? = when (c) {
        '0' -> 2020
        in '1'..'9' -> 2010 + (c - '0')
        in 'A'..'Z' -> 2021 + (c - 'A')
        else -> null
    }

    /**
     * 글자 읽기(OCR)·손글씨 입력 보정: 자리마다 들어갈 수 있는 글자가 정해져 있으므로
     * 영문 자리의 숫자, 숫자 자리의 영문을 비슷한 모양으로 바꿈.
     */
    fun correct(raw: String): String {
        val s = normalize(raw)
        if (s.length != LENGTH) return s
        // 브랜드(1~2번째)는 1A·IA처럼 숫자·영문이 섞여 있어 고치지 않음 (손글씨는 목록 대조로 정함)
        val letterPos = setOf(4, 10)
        val digitPos = setOf(3, 5, 12) // 12번째 자리는 영문·숫자 모두 가능
        val toLetter = mapOf('0' to 'O', '1' to 'I', '8' to 'B', '5' to 'S', '2' to 'Z', '6' to 'G')
        val toDigit = mapOf('O' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'L' to '1', 'B' to '8', 'S' to '5', 'Z' to '2', 'G' to '6')
        val chars = s.toCharArray()
        for (i in chars.indices) {
            val c = chars[i]
            if (i in letterPos && c.isDigit()) chars[i] = toLetter[c] ?: c
            if (i in digitPos && c.isLetter()) chars[i] = toDigit[c] ?: c
        }
        return String(chars)
    }

    /**
     * 글자 한 줄에서 규칙에 맞는 EPMA 코드만 뽑음 (OCR용).
     * 자리 규칙으로 교정한 뒤에도 규칙에 안 맞으면 버림 — 이상한 값은 후보가 되지 않음.
     */
    fun validCandidates(line: String): List<String> {
        val compact = line.uppercase().filter { it.isLetterOrDigit() || it == ' ' }.replace(" ", "")
        val out = linkedSetOf<String>()
        Regex("[A-Z0-9]{15,}").findAll(compact).forEach { m ->
            val run = m.value
            for (i in 0..(run.length - LENGTH)) {
                val c = correct(run.substring(i, i + LENGTH))
                if (isValid(c)) out += c
            }
        }
        return out.toList()
    }
}
