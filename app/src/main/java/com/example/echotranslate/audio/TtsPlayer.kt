package com.example.echotranslate.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import java.io.File

/** 把合成出的 MP3 存到应用缓存目录（只保留最近一份）。 */
class TtsAudioStore(context: Context) {

    private val dir = File(context.cacheDir, "tts").apply { mkdirs() }

    /** 写入 MP3 字节并返回文件；先清掉旧文件，避免缓存堆积。 */
    fun save(mp3: ByteArray): File {
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "tts_latest.mp3")
        file.writeBytes(mp3)
        return file
    }
}

/**
 * 单实例播放器：负责播放最近一次合成的译文语音。
 *
 * 播放全生命周期带 Logcat 日志（tag [TAG]）：请求 / prepared(时长) / started /
 * completion / error / 音频焦点变化。排查「无声」时即使 Logcat 缓冲被冲掉，
 * 也能靠应用自身日志还原播放链路（Phase 02-FIX-F 的教训：旧版零日志，
 * 事后只剩 AudioFlinger 的系统记录）。
 */
class TtsPlayer(context: Context) {

    /** 播放开始 / 播放完成 / 播放出错 的回调（在主线程触发）。 */
    var onStart: (() -> Unit)? = null
    var onCompletion: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null

    private val focusListener =
        AudioManager.OnAudioFocusChangeListener { change ->
            Log.i(TAG, "audio focus change: $change")
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                // 焦点被别的 App 拿走（来电/其他媒体）：停播，避免「在播但听不见」
                stop()
                onError?.invoke("语音播放被其他应用打断（音频焦点丢失）")
            }
        }

    val isPlaying: Boolean get() = player?.isPlaying == true

    /** 播放指定 MP3 文件；会先停止当前播放。 */
    fun play(file: File) {
        release()
        if (!file.exists()) {
            Log.w(TAG, "play(): 文件不存在 ${file.absolutePath}")
            onError?.invoke("音频文件不存在")
            return
        }
        Log.i(TAG, "play(): ${file.name} ${file.length()} bytes")
        requestAudioFocus()
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(mediaAttributes)
            mp.setDataSource(file.absolutePath)
            mp.setOnPreparedListener { prepared ->
                val durationMs = prepared.duration
                Log.i(TAG, "prepared: duration=${durationMs}ms")
                if (durationMs <= 0) {
                    // 空音频/截断文件：MediaPlayer 会「成功播放」0 毫秒，界面却显示已生成
                    fail("音频数据为空（时长 0）")
                    return@setOnPreparedListener
                }
                prepared.start()
                Log.i(TAG, "started")
                onStart?.invoke()
            }
            mp.setOnCompletionListener {
                Log.i(TAG, "completion")
                onCompletion?.invoke()
                release()
            }
            mp.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "MediaPlayer error: what=$what extra=$extra")
                fail("播放失败（$what:$extra）")
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "play() 初始化失败", e)
            fail("无法播放音频：${e.message}")
        }
    }

    /** 停止并释放当前播放。 */
    fun stop() {
        release()
    }

    /** 释放底层 MediaPlayer 与音频焦点（Activity 销毁或切换音频时调用）。 */
    fun release() {
        player?.let { mp ->
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: IllegalStateException) {
                // 已完成或已出错的播放器，忽略
            }
            mp.release()
        }
        player = null
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun fail(message: String) {
        Log.w(TAG, "播放失败: $message")
        release()
        onError?.invoke(message)
    }

    /** 请求短暂媒体焦点：不抢别人永久焦点，但保证播放期间不被其他 App 静音。 */
    private fun requestAudioFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(mediaAttributes)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = request
        val result = audioManager.requestAudioFocus(request)
        Log.i(TAG, "requestAudioFocus(GAIN_TRANSIENT_MAY_DUCK) -> $result")
    }

    private companion object {
        const val TAG = "TtsPlayer"
    }
}