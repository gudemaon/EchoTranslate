package com.example.echotranslate

import android.speech.SpeechRecognizer
import com.example.echotranslate.audio.speechErrorMessage
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 语音识别错误消息映射的纯函数测试（Phase 03）。
 * SpeechRecognizer 的错误码是编译期内联的 static final int，
 * JVM 单元测试无需 Robolectric 即可引用。
 */
class SpeechErrorMessageTest {

    @Test
    fun noMatch_mapsToReadableChinese() {
        assertTrue(speechErrorMessage(SpeechRecognizer.ERROR_NO_MATCH).contains("听清"))
    }

    @Test
    fun speechTimeout_mapsToReadableChinese() {
        assertTrue(speechErrorMessage(SpeechRecognizer.ERROR_SPEECH_TIMEOUT).contains("语音"))
    }

    @Test
    fun network_mapsToReadableChinese() {
        assertTrue(speechErrorMessage(SpeechRecognizer.ERROR_NETWORK).contains("网络"))
    }

    @Test
    fun audio_mapsToReadableChinese() {
        assertTrue(speechErrorMessage(SpeechRecognizer.ERROR_AUDIO).contains("麦克风"))
    }

    @Test
    fun insufficientPermissions_mapsToReadableChinese() {
        assertTrue(
            speechErrorMessage(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS).contains("权限")
        )
    }

    @Test
    fun languageUnavailable_mapsToReadableChinese() {
        assertTrue(speechErrorMessage(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE).contains("语言"))
    }

    @Test
    fun unknownCode_fallsBackWithCode() {
        assertTrue(speechErrorMessage(9999).contains("9999"))
    }
}