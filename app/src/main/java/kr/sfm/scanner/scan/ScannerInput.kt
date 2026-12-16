package kr.sfm.scanner.scan

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent

/**
 * 블루투스 바코드 스캐너(HID 키보드 방식) 입력.
 * 입력칸을 거치지 않고 키 신호를 직접 읽어서, 폰 키보드가 한글 상태여도 영문 그대로 받습니다.
 * 글자 사이 간격이 짧은(사람이 칠 수 없는 속도) 입력만 스캐너로 인정합니다.
 */
class ScannerInput(private val onCode: (String) -> Unit) {
    private val buffer = StringBuilder()
    private var firstAt = 0L
    private var lastAt = 0L

    /** true면 이 키를 스캐너 입력으로 먹음 */
    fun handle(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) {
            return event.keyCode == KeyEvent.KEYCODE_ENTER && buffer.isNotEmpty()
        }
        val now = SystemClock.elapsedRealtime()
        if (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || event.keyCode == KeyEvent.KEYCODE_TAB) {
            if (buffer.isEmpty()) return false
            val text = buffer.toString()
            val avg = if (text.length > 1) (lastAt - firstAt) / (text.length - 1) else 0
            buffer.clear()
            if (text.length >= 4 && avg <= 60) onCode(text.uppercase())
            return true
        }
        val ch = event.getUnicodeChar(event.metaState)
        if (ch == 0) return false
        val c = ch.toChar()
        if (!c.isLetterOrDigit() && c != '-') return false
        if (buffer.isNotEmpty() && now - lastAt > 300) buffer.clear()
        if (buffer.isEmpty()) firstAt = now
        buffer.append(c)
        lastAt = now
        return true
    }

    companion object {
        /** 외부 키보드(스캐너)가 연결돼 있는지 */
        fun externalConnected(context: Context): Boolean {
            val im = context.getSystemService(Context.INPUT_SERVICE) as InputManager
            return im.inputDeviceIds.any { id ->
                val d = im.getInputDevice(id) ?: return@any false
                val isKeyboard = d.sources and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD &&
                    d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
                val external = if (Build.VERSION.SDK_INT >= 29) d.isExternal else !d.isVirtual && d.id > 0
                isKeyboard && external && !d.isVirtual
            }
        }

        fun watch(context: Context, onChange: (Boolean) -> Unit): InputManager.InputDeviceListener {
            val im = context.getSystemService(Context.INPUT_SERVICE) as InputManager
            val l = object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) = onChange(externalConnected(context))
                override fun onInputDeviceRemoved(deviceId: Int) = onChange(externalConnected(context))
                override fun onInputDeviceChanged(deviceId: Int) = onChange(externalConnected(context))
            }
            im.registerInputDeviceListener(l, Handler(Looper.getMainLooper()))
            onChange(externalConnected(context))
            return l
        }
    }
}
