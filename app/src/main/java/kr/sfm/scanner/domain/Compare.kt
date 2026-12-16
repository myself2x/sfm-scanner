package kr.sfm.scanner.domain

import kr.sfm.scanner.data.Box
import kr.sfm.scanner.data.Session
import kr.sfm.scanner.data.SlipSource

enum class LineStatus(val label: String) { MATCH("일치"), SHORT("부족"), OVER("초과"), EXTRA("목록 외"), UNSCANNED("미조사") }

data class CompareLine(val slip: String, val code: String, val expected: Int, val scanned: Int) {
    val diff get() = scanned - expected
    val status: LineStatus
        get() = when {
            expected == 0 -> LineStatus.EXTRA
            scanned == 0 -> LineStatus.UNSCANNED
            scanned == expected -> LineStatus.MATCH
            scanned < expected -> LineStatus.SHORT
            else -> LineStatus.OVER
        }
}

data class SlipSummary(val slip: String, val boxes: List<Int>, val expected: Int, val scanned: Int, val lines: List<CompareLine>) {
    val ok get() = lines.all { it.status == LineStatus.MATCH }
    val unscanned get() = boxes.isEmpty() && slip.isNotEmpty()
}

/** 스캔할 때 바로 판단하는 결과 */
enum class Verdict { OK, OVER, NOT_IN_LIST, BAD_FORMAT }

object Compare {

    fun hasSlips(s: Session) = s.expected.any { it.slip.isNotEmpty() }

    /** 지금 박스가 대조할 예정 목록 (전표가 붙은 박스면 그 전표, 아니면 전체) */
    private fun scopeFor(s: Session, boxNo: Int): Pair<Map<String, Int>, Map<String, Int>> {
        val box = s.boxes.firstOrNull { it.no == boxNo }
        val slip = box?.slip.orEmpty()
        return if (slip.isNotEmpty() && box?.slipSource != SlipSource.CHECK && hasSlips(s)) {
            val boxesOfSlip = s.boxes.filter { it.slip == slip }.map { it.no }.toSet()
            val exp = s.expected.filter { it.slip == slip }.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            val scanned = s.records.filter { it.boxNo in boxesOfSlip }.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            exp to scanned
        } else {
            val exp = s.expected.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            val scanned = s.records.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            exp to scanned
        }
    }

    /** 방금 기록한 코드 판정 (기록 후 호출) */
    fun verdict(s: Session, code: String, boxNo: Int): Verdict {
        if (s.strictFormat && !EpmaCode.isValid(code)) return Verdict.BAD_FORMAT
        if (s.expected.isEmpty()) return Verdict.OK
        val (exp, scanned) = scopeFor(s, boxNo)
        val e = exp[code] ?: return Verdict.NOT_IN_LIST
        return if ((scanned[code] ?: 0) > e) Verdict.OVER else Verdict.OK
    }

    /** 대조 목록이 있을 때 진행률 (스캔 / 예정) */
    fun progress(s: Session, boxNo: Int): Pair<Int, Int>? {
        if (s.expected.isEmpty()) return null
        val (exp, scanned) = scopeFor(s, boxNo)
        val done = exp.entries.sumOf { minOf(it.value, scanned[it.key] ?: 0) }
        return done to exp.values.sum()
    }

    fun expectedQty(s: Session, code: String): Int? =
        s.expected.filter { it.code == code }.takeIf { it.isNotEmpty() }?.sumOf { it.qty }

    /** 전체 대조 (전표 구분 없이) */
    fun overall(s: Session): List<CompareLine> {
        val exp = s.expected.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
        val sc = s.records.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
        return (exp.keys + sc.keys).sorted().map { CompareLine("", it, exp[it] ?: 0, sc[it] ?: 0) }
    }

    /** 전표별 대조 */
    fun bySlip(s: Session): List<SlipSummary> {
        val slips = s.expected.map { it.slip }.filter { it.isNotEmpty() }.distinct()
        val out = slips.map { slip ->
            val boxes = s.boxes.filter { it.slip == slip && it.slipSource != SlipSource.CHECK }.map { it.no }
            val exp = s.expected.filter { it.slip == slip }.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            val sc = s.records.filter { it.boxNo in boxes }.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            val lines = (exp.keys + sc.keys).sorted().map { CompareLine(slip, it, exp[it] ?: 0, sc[it] ?: 0) }
            SlipSummary(slip, boxes, exp.values.sum(), sc.values.sum(), lines)
        }.toMutableList()
        // 전표가 없는 박스
        val loose = s.boxes.filter { (it.slip.isEmpty() || it.slipSource == SlipSource.CHECK) && s.boxQty(it.no) > 0 }.map { it.no }
        if (loose.isNotEmpty()) {
            val sc = s.records.filter { it.boxNo in loose }.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            out += SlipSummary("", loose, 0, sc.values.sum(), sc.map { CompareLine("", it.key, 0, it.value) })
        }
        return out
    }

    /**
     * 박스 내용으로 전표 자동 매칭.
     * 일치율 = Σ min(박스 수량, 전표 수량) / max(박스 합계, 전표 합계)
     * 1등이 80% 이상이고 2등보다 10%p 이상 높으면 자동, 아니면 "확인 필요".
     * 직접 지정한 박스(MANUAL)는 건드리지 않습니다.
     */
    fun autoMatch(s: Session) {
        if (!hasSlips(s)) return
        val slipMaps = s.expected.filter { it.slip.isNotEmpty() }.groupBy { it.slip }
            .mapValues { e -> e.value.groupBy { it.code }.mapValues { c -> c.value.sumOf { it.qty } } }
        for (box in s.boxes) {
            if (box.slipSource == SlipSource.MANUAL) continue
            val recs = s.boxRecords(box.no)
            if (recs.isEmpty()) continue
            val bm = recs.groupBy { it.code }.mapValues { e -> e.value.sumOf { it.qty } }
            val bTotal = bm.values.sum()
            val scored = slipMaps.map { (slip, sm) ->
                val overlap = bm.entries.sumOf { minOf(it.value, sm[it.key] ?: 0) }
                val denom = maxOf(bTotal, sm.values.sum()).coerceAtLeast(1)
                slip to (overlap * 100 / denom)
            }.sortedByDescending { it.second }
            applyMatch(box, scored)
        }
    }

    private fun applyMatch(box: Box, scored: List<Pair<String, Int>>) {
        val best = scored.firstOrNull()
        val second = scored.getOrNull(1)?.second ?: 0
        if (best == null || best.second == 0) {
            box.slip = ""; box.slipSource = SlipSource.NONE; box.matchPct = 0; box.candidates = emptyList()
            return
        }
        box.candidates = scored.take(3).filter { it.second > 0 }
        box.matchPct = best.second
        if (best.second >= 80 && best.second - second >= 10) {
            box.slip = best.first; box.slipSource = SlipSource.AUTO
        } else {
            box.slip = best.first; box.slipSource = SlipSource.CHECK
        }
    }
}
