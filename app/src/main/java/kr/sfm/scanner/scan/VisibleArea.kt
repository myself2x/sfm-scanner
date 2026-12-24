package kr.sfm.scanner.scan

/**
 * 카메라 이미지 중 화면(미리보기)에 실제로 보이는 부분.
 * 미리보기는 창을 꽉 채우게 확대되어 위아래나 양옆이 잘리므로, 카메라는 화면에 안 보이는 곳까지 읽습니다.
 * 안 보이는 곳의 바코드가 기록되지 않게 하려고 씁니다.
 */
object VisibleArea {
    /** 바코드 상자(l,t,r,b) 전체가 화면 안에 보이는지. 화면 크기를 모르면 false */
    fun contains(iw: Int, ih: Int, vw: Int, vh: Int, l: Int, t: Int, r: Int, b: Int): Boolean {
        if (iw <= 0 || ih <= 0 || vw <= 0 || vh <= 0) return false
        val scale = maxOf(vw.toFloat() / iw, vh.toFloat() / ih)
        val halfW = vw / scale / 2f
        val halfH = vh / scale / 2f
        val cx = iw / 2f
        val cy = ih / 2f
        // 인식 상자가 바코드보다 조금 크게 잡히는 것은 허용 (이미지 폭의 2%)
        val slack = iw * 0.02f
        return l >= cx - halfW - slack && r <= cx + halfW + slack && t >= cy - halfH - slack && b <= cy + halfH + slack
    }
}
