package com.example.echotranslate.ui.translate

/** 翻译请求的界面状态。 */
sealed interface TranslateUiState {
    /** 还没翻译过。 */
    data object Idle : TranslateUiState

    /** 正在请求翻译接口。 */
    data object Loading : TranslateUiState

    /** 翻译成功，携带译文。 */
    data class Success(val text: String) : TranslateUiState

    /** 翻译失败，携带可读错误信息。 */
    data class Error(val message: String) : TranslateUiState
}

/**
 * 一轮「翻译 → 播放」链路的真实耗时（毫秒，Phase 05-A）。
 *
 * - [asrMs]：语音识别耗时，仅语音输入时记录（文本翻译为 null，不展示）；
 * - [llmMs]：翻译接口耗时；
 * - [ttsMs]：语音合成接口耗时；
 * - [prepMs]：播放准备耗时（从请求播放到真正出声）；
 * - [totalMs]：总耗时 = 发起翻译 → 开始播放；未配置 TTS 或链路中断时记到结束/失败时刻。
 *
 * 字段为 null 表示该环节未发生或未完成，界面只展示实际发生的环节。
 */
data class TranslateTimings(
    val asrMs: Long? = null,
    val llmMs: Long? = null,
    val ttsMs: Long? = null,
    val prepMs: Long? = null,
    val totalMs: Long? = null
)

/** 麦克风语音识别（Phase 03）的界面状态。 */
sealed interface MicUiState {
    /** 没在监听。 */
    data object Idle : MicUiState

    /** 正在监听；[partial] 为实时部分识别文本（可能为空）。 */
    data class Listening(val partial: String) : MicUiState

    /** Phase 06-FIX：已松开（长按结束），等待最终识别结果。 */
    data object Finalizing : MicUiState
}

/** 译文语音（TTS）的界面状态。 */
sealed interface AudioUiState {
    /** 尚未生成语音。 */
    data object Idle : AudioUiState

    /** 未配置 TTS，跳过朗读。 */
    data object NotConfigured : AudioUiState

    /** 正在向 TTS 接口请求音频。 */
    data object Generating : AudioUiState

    /** 音频已生成，[path] 为本地 MP3 文件路径。 */
    data class Ready(val path: String) : AudioUiState

    /** 语音生成或播放失败，携带可读错误信息。 */
    data class Error(val message: String) : AudioUiState
}