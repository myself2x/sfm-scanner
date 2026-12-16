package kr.sfm.scanner.scan

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import java.util.Locale

/** 소리·진동·음성 알림 */
class Feedback(context: Context) {
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 100) }.getOrNull()
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    private var ttsReady = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ttsReady = status == TextToSpeech.SUCCESS
    }.also { it.language = Locale.KOREAN }

    var voiceOn = true

    fun ok() {
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        vibrate(50)
    }

    fun warn(speech: String) {
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 250)
        vibrate(250)
        say(speech)
    }

    fun error(speech: String) {
        tone?.startTone(ToneGenerator.TONE_SUP_ERROR, 500)
        vibrate(600)
        say(speech)
    }

    fun deleted(speak: Boolean) {
        vibrate(40)
        if (speak) say("삭제")
    }

    fun say(text: String) {
        if (voiceOn && ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sfm")
    }

    private fun vibrate(ms: Long) {
        val v = vibrator ?: return
        runCatching { v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    fun release() {
        tone?.release()
        tts.shutdown()
    }
}
