package com.example.echotranslate.remote

import com.example.echotranslate.data.TranslateLang
import com.example.echotranslate.data.TtsConfig
import com.example.echotranslate.data.TtsProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * 统一语音合成客户端：按 [TtsConfig.protocol] 分支——
 * - [TtsProtocol.MINIMAX]：MiniMax 原生 /t2a_v2（JSON 响应，data.audio 为 Hex 音频）
 * - [TtsProtocol.OPENAI]：OpenAI 兼容 /audio/speech（响应体即二进制音频）
 *
 * API Key 可选：为空时不发送 Authorization 头，支持无鉴权的局域网本地服务
 * （cleartext 已在 Manifest 全局放开，http:// 地址可直接使用）。
 */
class MiniMaxTtsClient {

    /**
     * 合成 [text]，返回 MP3 字节；具体请求/解析格式由 [TtsConfig.protocol] 决定。
     *
     * Phase 05-FIX：[targetLang] 为译文的目标语言——MiniMax 原生协议据此映射
     * language_boost（Chinese/English/Japanese），修复日语汉字被以中文发音朗读；
     * OpenAI 兼容协议不发送该参数（标准接口无此字段，保持兼容）。
     */
    suspend fun synthesize(
        config: TtsConfig,
        text: String,
        targetLang: TranslateLang? = null
    ): ByteArray =
        withContext(Dispatchers.IO) {
            requireConfig(config)
            when (config.protocol) {
                TtsProtocol.MINIMAX -> synthesizeMiniMax(config, text, targetLang)
                TtsProtocol.OPENAI -> synthesizeOpenAi(config, text)
            }
        }

    /** 连接测试：合成一句短文本，验证配置与网络可用。 */
    suspend fun testConnection(config: TtsConfig) {
        // 测试句固定为中文 → language_boost 显式映射 Chinese（Phase 05-FIX，不依赖 auto 识别）
        synthesize(config, "你好，这是一条语音合成连接测试。", TranslateLang.ZH)
    }

    private fun requireConfig(config: TtsConfig) {
        if (config.baseUrl.isBlank()) throw ApiException("请先在设置中配置语音合成模型的 Base URL")
        if (config.modelId.isBlank()) throw ApiException("请先在设置中配置语音合成模型的 Model ID")
    }

    /**
     * MiniMax 原生 /t2a_v2：按官方格式构造请求——
     * model / text / stream=false / output_format=hex / language_boost，
     * voice_id 必须嵌在 voice_setting 内（顶层 voice_id 会被服务端忽略，
     * 导致 2013 invalid params, empty field），audio_setting 指定音频参数。
     * 先检查 base_resp，再解码 Hex 音频。
     */
    private fun synthesizeMiniMax(
        config: TtsConfig,
        text: String,
        targetLang: TranslateLang?
    ): ByteArray {
        // 官方 API 必填 voice_setting.voice_id；为空时服务端必报 2013，
        // 这里先行拦截并给出明确提示（不硬编码任何默认音色）。
        if (config.voiceId.isBlank()) {
            throw ApiException("请先在设置中填写 Voice ID（MiniMax 原生协议必填）")
        }
        val body = JSONObject().apply {
            put("model", config.modelId.trim())
            put("text", text)
            put("stream", false)
            // Phase 05-FIX：language_boost 按译文目标语言映射，不再固定 auto——
            // auto 检测会把日语译文中的汉字按中文发音朗读（本轮修复的根因）
            put("language_boost", languageBoostFor(targetLang))
            put("output_format", "hex")
            put(
                "voice_setting",
                JSONObject().apply {
                    put("voice_id", config.voiceId.trim())
                    put("speed", 1.0)
                    put("vol", 1.0)
                    put("pitch", 0)
                }
            )
            put(
                "audio_setting",
                JSONObject().apply {
                    put("sample_rate", 32000)
                    put("bitrate", 128000)
                    put("format", "mp3")
                    put("channel", 1)
                }
            )
        }
        val raw = HttpJson.post(
            url = ttsEndpoint(config.baseUrl),
            apiKey = config.apiKey.trim(),
            body = body,
            readTimeoutMs = 120_000
        )
        return parseMiniMaxAudio(raw)
    }

    /**
     * OpenAI 兼容 /audio/speech：请求 model/input/voice，响应体直接是音频二进制。
     * Phase 05-FIX：此协议**不发送** language_boost——OpenAI 标准接口没有该参数，
     * 发送可能引发兼容性问题；语言发音由服务端/模型自行处理。
     */
    private fun synthesizeOpenAi(config: TtsConfig, text: String): ByteArray {
        val body = JSONObject().apply {
            put("model", config.modelId.trim())
            put("input", text)
            put("response_format", "mp3")
            if (config.voiceId.isNotBlank()) {
                put("voice", config.voiceId.trim())
            }
        }
        return HttpJson.postBinary(
            url = openAiSpeechEndpoint(config.baseUrl),
            apiKey = config.apiKey.trim(),
            body = body,
            readTimeoutMs = 120_000
        )
    }

    /** 解析 MiniMax 响应：base_resp.status_code 必须为 0；data.audio 为 Hex 编码的 MP3。 */
    private fun parseMiniMaxAudio(raw: String): ByteArray {
        val obj = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            throw ApiException("无法解析语音合成响应", e)
        }
        val baseResp = obj.optJSONObject("base_resp")
        val code = baseResp?.optInt("status_code", -1) ?: -1
        if (code != 0) {
            val msg = baseResp?.optString("status_msg").orEmpty().ifBlank { "未知错误" }
            throw ApiException("语音合成服务出错（$code）：$msg")
        }
        val hex = obj.optJSONObject("data")?.optString("audio").orEmpty()
        if (hex.isBlank()) throw ApiException("语音合成服务返回音频为空")
        return hexToBytes(hex)
    }

    internal companion object {
        /**
         * 把用户配置的 Base URL 规范化为 MiniMax /v1/t2a_v2 端点：
         * - 已以 /t2a_v2 结尾 → 原样使用
         * - 以 /v1 结尾 → 追加 /t2a_v2
         * - 其他 → 追加 /v1/t2a_v2
         */
        fun ttsEndpoint(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            if (base.isEmpty()) throw ApiException("语音合成模型的 Base URL 为空")
            return when {
                base.endsWith("/t2a_v2") -> base
                base.endsWith("/v1") -> "$base/t2a_v2"
                else -> "$base/v1/t2a_v2"
            }
        }

        /**
         * 把用户配置的 Base URL 规范化为 OpenAI 兼容 /audio/speech 端点：
         * - 已以 /audio/speech 结尾 → 原样使用
         * - 以 /v1 结尾 → 追加 /audio/speech
         * - 其他 → 追加 /v1/audio/speech
         */
        fun openAiSpeechEndpoint(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            if (base.isEmpty()) throw ApiException("语音合成模型的 Base URL 为空")
            return when {
                base.endsWith("/audio/speech") -> base
                base.endsWith("/v1") -> "$base/audio/speech"
                else -> "$base/v1/audio/speech"
            }
        }

        /**
         * Phase 05-FIX：译文目标语言 → MiniMax language_boost 值。
         * 中/英/日一一对应 Chinese/English/Japanese；
         * null（未知目标语言，防御性兜底）才回落 auto。
         */
        fun languageBoostFor(targetLang: TranslateLang?): String = when (targetLang) {
            TranslateLang.ZH -> "Chinese"
            TranslateLang.EN -> "English"
            TranslateLang.JA -> "Japanese"
            null -> "auto"
        }

        /** 把 Hex 字符串解码为字节（MP3 音频数据）。 */
        fun hexToBytes(hex: String): ByteArray {
            val clean = hex.trim()
            if (clean.length % 2 != 0) {
                throw ApiException("音频数据格式异常（Hex 字符数为奇数）")
            }
            return ByteArray(clean.length / 2) { i ->
                val high = Character.digit(clean[2 * i], 16)
                val low = Character.digit(clean[2 * i + 1], 16)
                if (high < 0 || low < 0) {
                    throw ApiException("音频数据格式异常（包含非 Hex 字符）")
                }
                ((high shl 4) + low).toByte()
            }
        }
    }
}