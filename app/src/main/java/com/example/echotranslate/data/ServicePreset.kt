package com.example.echotranslate.data

/**
 * 服务商预设（Phase 06-FIX）：设置页「服务商」下拉的选项。
 *
 * 翻译与 TTS 各自列出**该链路已适配协议**的服务商：
 * - 翻译：仅 OpenAI 兼容 /chat/completions（DeepSeek / OpenAI / 硅基流动 / 自定义）；
 *   MiniMax 原生聊天接口并非 OpenAI 兼容格式，不在翻译下拉中。
 * - TTS：MiniMax 原生 /t2a_v2 与 OpenAI 兼容 /audio/speech 两种已适配协议
 *   （MiniMax / OpenAI / 硅基流动 / 自定义）；DeepSeek 无语音合成接口，不在 TTS 下拉中。
 *
 * 选择预设后由 [applyPreset] 自动填写 Base URL / Model ID（TTS 另含协议），
 * 并**清空 API Key**——密钥按服务商隔离，切换后不得误用旧服务商的密钥。
 * 音色同理清空（Voice ID 与服务商/模型绑定），由音色选择区重新映射。
 */
enum class ServicePreset(
    val label: String,
    /** 「自定义地址」入口：不自动填写任何字段，仅清空旧密钥。 */
    val custom: Boolean = false,
    /** 翻译（OpenAI 兼容 chat）默认 Base URL；null = 不适用。 */
    val chatBaseUrl: String? = null,
    /** 翻译默认 Model ID；null = 不适用或不自动填写。 */
    val chatModelId: String? = null,
    /** TTS 默认 Base URL；null = 不适用。 */
    val ttsBaseUrl: String? = null,
    /** TTS 协议；null = 不适用。 */
    val ttsProtocol: TtsProtocol? = null,
    /** TTS 默认 Model ID；null = 不自动填写（由用户按服务商文档填写）。 */
    val ttsModelId: String? = null
) {
    DEEPSEEK(
        label = "DeepSeek",
        chatBaseUrl = "https://api.deepseek.com/v1",
        chatModelId = "deepseek-chat"
    ),
    OPENAI(
        label = "OpenAI",
        chatBaseUrl = "https://api.openai.com/v1",
        chatModelId = "gpt-4o-mini",
        ttsBaseUrl = "https://api.openai.com/v1",
        ttsProtocol = TtsProtocol.OPENAI,
        ttsModelId = "tts-1"
    ),
    MINIMAX(
        label = "MiniMax",
        ttsBaseUrl = "https://api.minimaxi.com",
        ttsProtocol = TtsProtocol.MINIMAX,
        ttsModelId = "speech-2.8-turbo"
    ),
    SILICONFLOW(
        label = "硅基流动",
        chatBaseUrl = "https://api.siliconflow.cn/v1",
        chatModelId = "deepseek-ai/DeepSeek-V3",
        // 硅基流动为 OpenAI 兼容网关；TTS 按 /audio/speech 兼容协议接入，
        // 模型 ID 随平台上线情况变化，不自动填写（高级设置中自定义）。
        ttsBaseUrl = "https://api.siliconflow.cn/v1",
        ttsProtocol = TtsProtocol.OPENAI,
        ttsModelId = null
    ),
    CUSTOM(
        label = "自定义地址",
        custom = true
    );

    companion object {
        /** 翻译下拉选项：有 OpenAI 兼容 chat 地址的预设 + 自定义（保持声明顺序，自定义在末尾）。 */
        fun chatOptions(): List<ServicePreset> =
            entries.filter { it.chatBaseUrl != null || it.custom }

        /** TTS 下拉选项：有语音合成协议的预设 + 自定义。 */
        fun ttsOptions(): List<ServicePreset> =
            entries.filter { it.ttsProtocol != null || it.custom }
    }
}

/** 归一化 URL 用于预设匹配：忽略首尾空白、结尾斜杠与 /v1 后缀差异。 */
private fun normalizeUrl(url: String): String {
    var s = url.trim().trimEnd('/')
    if (s.endsWith("/v1")) s = s.removeSuffix("/v1").trimEnd('/')
    return s
}

/** 按 Base URL 反查翻译预设（下拉当前选中项的展示依据）；未命中 = 自定义。 */
fun presetForChatUrl(baseUrl: String): ServicePreset =
    ServicePreset.entries.firstOrNull {
        it.chatBaseUrl != null && normalizeUrl(it.chatBaseUrl) == normalizeUrl(baseUrl)
    } ?: ServicePreset.CUSTOM

/** 按 Base URL 反查 TTS 预设；未命中 = 自定义。 */
fun presetForTtsUrl(baseUrl: String): ServicePreset =
    ServicePreset.entries.firstOrNull {
        it.ttsBaseUrl != null && normalizeUrl(it.ttsBaseUrl) == normalizeUrl(baseUrl)
    } ?: ServicePreset.CUSTOM

/**
 * 把服务商预设应用到翻译配置：填写默认 Base URL / Model ID；
 * 清空 API Key（防止误用旧服务商的密钥）。「自定义地址」不改已填内容，仅清 Key。
 */
fun ModelConfig.applyPreset(preset: ServicePreset): ModelConfig =
    if (preset.custom) {
        copy(apiKey = "")
    } else {
        copy(
            baseUrl = preset.chatBaseUrl.orEmpty(),
            apiKey = "",
            modelId = preset.chatModelId.orEmpty()
        )
    }

/**
 * 把服务商预设应用到 TTS 配置：填写默认 Base URL / Model ID / 协议；
 * 清空 API Key 与音色（两者都与服务商绑定，不得跨服务商误用）。
 * 「自定义地址」不改已填内容，仅清 Key 与音色。
 */
fun TtsConfig.applyPreset(preset: ServicePreset): TtsConfig =
    if (preset.custom) {
        copy(apiKey = "", voiceId = "")
    } else {
        copy(
            baseUrl = preset.ttsBaseUrl.orEmpty(),
            apiKey = "",
            modelId = preset.ttsModelId.orEmpty(),
            voiceId = "",
            protocol = preset.ttsProtocol ?: protocol
        )
    }