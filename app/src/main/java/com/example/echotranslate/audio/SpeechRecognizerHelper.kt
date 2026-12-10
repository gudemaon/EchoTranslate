package com.example.echotranslate.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.echotranslate.data.TranslateLang

/** 识别语言 → BCP-47 标签（完整 locale 比裸语言码更可靠）。 */
fun speechLanguageTag(lang: TranslateLang): String = when (lang) {
    TranslateLang.ZH -> "zh-CN"
    TranslateLang.EN -> "en-US"
    TranslateLang.JA -> "ja-JP"
}

/**
 * 把 [SpeechRecognizer] 的错误码映射为可读消息。
 * 纯函数：常量编译期内联，JVM 单元测试可直接使用。
 */
fun speechErrorMessage(errorCode: Int): String = when (errorCode) {
    SpeechRecognizer.ERROR_AUDIO -> "麦克风录音错误，请检查麦克风是否被占用或不可用"
    SpeechRecognizer.ERROR_CLIENT -> "识别器客户端错误（服务可能不可用）"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少麦克风权限，请在系统设置中开启"
    SpeechRecognizer.ERROR_NETWORK -> "网络错误，请检查网络连接"
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "网络超时，请稍后重试"
    SpeechRecognizer.ERROR_NO_MATCH -> "没有听清内容，请再说一次"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "识别器正忙，请稍后重试"
    SpeechRecognizer.ERROR_SERVER -> "识别服务器错误"
    SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "识别服务连接中断，请重试"
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没有检测到语音，请在提示后清楚说话"
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "当前语言暂不支持识别"
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "当前语言的识别语言包不可用，请检查语言数据"
    SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "识别请求过于频繁，请稍后重试"
    else -> "识别失败（错误码 $errorCode）"
}

/**
 * Android SpeechRecognizer 封装：按指定语言把语音转成文字（Phase 03）。
 *
 * - [start] 开始监听（识别语言 = 传入的源语言，且只认该语言）；
 * - [cancel] 用户取消或离开前台时结束本轮，不报错；
 * - [destroy] Activity 销毁时释放识别器与麦克风。
 *
 * 全生命周期带 Logcat 日志（tag [TAG]）：start / readyForSpeech / beginningOfSpeech /
 * endOfSpeech / results / partial / error / cancel / destroy，与 TtsPlayer 同一套
 * 可观测性约定（Phase 02-FIX-F 的教训：没有日志就还原不了现场）。
 * 回调都在主线程触发（识别器在主线程创建）。
 */
class SpeechRecognizerHelper(private val context: Context) {

    /** 实时 partial 识别文本（可能多次到达，最后一次最接近最终结果）。 */
    var onPartialResult: ((String) -> Unit)? = null

    /** 最终识别文本（保证非空）。 */
    var onResult: ((String) -> Unit)? = null

    /** 识别失败，携带可读消息。 */
    var onError: ((String) -> Unit)? = null

    private var recognizer: SpeechRecognizer? = null
    private var sessionActive = false
    private var cancelledByUser = false

    val isListening: Boolean get() = sessionActive

    /** 开始监听；识别语言由 [lang] 决定。系统没有可用识别服务时直接回调 [onError]。 */
    @Suppress("DEPRECATION")
    fun start(lang: TranslateLang) {
        if (sessionActive) {
            Log.w(TAG, "start(): 已在监听，忽略重复请求")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.w(TAG, "start(): 系统没有可用的语音识别服务")
            onError?.invoke("未检测到语音识别服务，请先安装语音识别服务或输入法")
            return
        }
        // 清掉上一轮遗留的识别器，避免状态残留（cancel 后识别器仍在对象里）
        recognizer?.destroy()
        recognizer = null
        cancelledByUser = false
        val tag = speechLanguageTag(lang)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            // 只认所选语言，避免中英混说时识别成别的语言
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        val rec = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = rec
        sessionActive = true
        Log.i(TAG, "start(): language=$tag")
        rec.setRecognitionListener(listener)
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "startListening() 失败", e)
            sessionActive = false
            onError?.invoke("启动识别失败：${e.message}")
        }
    }

    /**
     * Phase 06-FIX：用户松开麦克风（长按结束）——请求最终识别结果。
     * 与 [cancel] 不同：本方法**不**标记取消，[onResult] 仍会携带最终文本回调；
     * 识别器状态异常时退化为取消，避免会话卡死（迟到回调由 cancelledByUser 守卫吞掉）。
     */
    fun stop() {
        if (!sessionActive) {
            Log.w(TAG, "stop(): 无进行中的会话，忽略")
            return
        }
        Log.i(TAG, "stop(): 请求最终识别结果")
        try {
            recognizer?.stopListening()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "stop(): 识别器状态异常，退化为取消", e)
            cancel()
        }
    }

    /** 用户取消（或离开前台）：结束本轮会话，不视为错误。 */
    fun cancel() {
        if (!sessionActive) return
        cancelledByUser = true
        sessionActive = false
        Log.i(TAG, "cancel(): 取消识别")
        try {
            recognizer?.cancel()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "cancel(): 识别器状态异常", e)
        }
    }

    /** 释放识别器（Activity onDestroy 时调用）。 */
    fun destroy() {
        Log.i(TAG, "destroy()")
        sessionActive = false
        cancelledByUser = true
        recognizer?.let { rec ->
            try {
                rec.cancel()
            } catch (_: Exception) {
                // 未在监听或已取消：忽略
            }
            rec.destroy()
        }
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Log.i(TAG, "onReadyForSpeech")
        }

        override fun onBeginningOfSpeech() {
            Log.i(TAG, "onBeginningOfSpeech")
        }

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            Log.i(TAG, "onEndOfSpeech")
        }

        override fun onError(error: Int) {
            Log.w(TAG, "onError: $error (${speechErrorMessage(error)})")
            sessionActive = false
            if (cancelledByUser) return
            onError?.invoke(speechErrorMessage(error))
        }

        override fun onResults(results: Bundle?) {
            sessionActive = false
            if (cancelledByUser) return
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
                .trim()
            Log.i(TAG, "onResults: ${text.length} chars")
            if (text.isEmpty()) {
                onError?.invoke("没有识别到有效内容")
                return
            }
            onResult?.invoke(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (cancelledByUser) return
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
                .trim()
            if (partial.isNotEmpty()) onPartialResult?.invoke(partial)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private companion object {
        const val TAG = "SpeechRec"
    }
}