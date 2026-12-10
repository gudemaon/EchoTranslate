package com.example.echotranslate.data

import android.content.Context

/** 翻译支持的语言（本轮固定中/英/日）。 */
enum class TranslateLang(val tag: String, val label: String) {
    ZH("zh", "中文"),
    EN("en", "English"),
    JA("ja", "日本語")
}

/** 翻译模型的接口配置（DeepSeek /chat/completions）。 */
data class ModelConfig(
    val baseUrl: String = "",
    val apiKey: String = "",
    val modelId: String = ""
)

/** 语音合成接口协议：MiniMax 原生 /t2a_v2 或 OpenAI 兼容 /audio/speech。 */
enum class TtsProtocol(val label: String) {
    MINIMAX("MiniMax 原生"),
    OPENAI("OpenAI 兼容")
}

/** 语音合成模型的接口配置；[protocol] 决定走 MiniMax 原生还是 OpenAI 兼容请求格式。 */
data class TtsConfig(
    val baseUrl: String = "",
    val apiKey: String = "",
    val modelId: String = "",
    val voiceId: String = "",
    val protocol: TtsProtocol = TtsProtocol.MINIMAX
)

/** 应用的全部用户配置。 */
data class AppSettings(
    val sourceLang: TranslateLang = TranslateLang.ZH,
    val targetLang: TranslateLang = TranslateLang.EN,
    val translation: ModelConfig = ModelConfig(),
    val tts: TtsConfig = TtsConfig()
)

/**
 * 基于 SharedPreferences 的轻量配置持久化。
 * API Key 不以明文落盘：写入前经 Android Keystore（[KeyCipher]）加密，
 * 读取时解密；旧版本的明文 Key 在加载时自动迁移为密文。
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("echotranslate", Context.MODE_PRIVATE)

    private val cipher = KeyCipher()

    fun load(): AppSettings {
        val translation = ModelConfig(
            baseUrl = prefs.getString(KEY_TRANS_URL, "").orEmpty(),
            apiKey = cipher.decrypt(prefs.getString(KEY_TRANS_KEY, "").orEmpty()).orEmpty(),
            modelId = prefs.getString(KEY_TRANS_MODEL, "").orEmpty()
        )
        val tts = TtsConfig(
            baseUrl = prefs.getString(KEY_TTS_URL, "").orEmpty(),
            apiKey = cipher.decrypt(prefs.getString(KEY_TTS_KEY, "").orEmpty()).orEmpty(),
            modelId = prefs.getString(KEY_TTS_MODEL, "").orEmpty(),
            voiceId = prefs.getString(KEY_TTS_VOICE, "").orEmpty(),
            protocol = prefs.getString(KEY_TTS_PROTOCOL, null)
                ?.let { parseProtocol(it) } ?: TtsProtocol.MINIMAX
        )
        // 旧版明文 Key 自动迁移为密文（Keystore 不可用时保留原值，不破坏已有配置）
        migrateLegacyKey(KEY_TRANS_KEY, translation.apiKey)
        migrateLegacyKey(KEY_TTS_KEY, tts.apiKey)
        return AppSettings(
            sourceLang = prefs.getString(KEY_SOURCE, null)?.let { parseLang(it) }
                ?: TranslateLang.ZH,
            targetLang = prefs.getString(KEY_TARGET, null)?.let { parseLang(it) }
                ?: TranslateLang.EN,
            translation = translation,
            tts = tts
        )
    }

    fun saveLanguages(source: TranslateLang, target: TranslateLang) {
        prefs.edit()
            .putString(KEY_SOURCE, source.name)
            .putString(KEY_TARGET, target.name)
            .apply()
    }

    /** 保存模型配置；API Key 加密后写入。 */
    fun saveModels(translation: ModelConfig, tts: TtsConfig) {
        prefs.edit()
            .putString(KEY_TRANS_URL, translation.baseUrl)
            .putString(KEY_TRANS_KEY, cipher.encrypt(translation.apiKey))
            .putString(KEY_TRANS_MODEL, translation.modelId)
            .putString(KEY_TTS_URL, tts.baseUrl)
            .putString(KEY_TTS_KEY, cipher.encrypt(tts.apiKey))
            .putString(KEY_TTS_MODEL, tts.modelId)
            .putString(KEY_TTS_VOICE, tts.voiceId)
            .putString(KEY_TTS_PROTOCOL, tts.protocol.name)
            .apply()
    }

    /** 把旧版明文 Key 就地升级为密文。 */
    private fun migrateLegacyKey(prefsKey: String, plainValue: String) {
        if (plainValue.isEmpty()) return
        val stored = prefs.getString(prefsKey, "").orEmpty()
        if (cipher.isEncrypted(stored)) return
        try {
            prefs.edit().putString(prefsKey, cipher.encrypt(plainValue)).apply()
        } catch (_: IllegalStateException) {
            // Keystore 不可用：保留原值，保证旧配置仍可用
        }
    }

    private fun parseLang(name: String): TranslateLang? =
        TranslateLang.entries.firstOrNull { it.name == name }

    private fun parseProtocol(name: String): TtsProtocol? =
        TtsProtocol.entries.firstOrNull { it.name == name }

    private companion object {
        const val KEY_SOURCE = "source_lang"
        const val KEY_TARGET = "target_lang"
        const val KEY_TRANS_URL = "translation_base_url"
        const val KEY_TRANS_KEY = "translation_api_key"
        const val KEY_TRANS_MODEL = "translation_model_id"
        const val KEY_TTS_URL = "tts_base_url"
        const val KEY_TTS_KEY = "tts_api_key"
        const val KEY_TTS_MODEL = "tts_model_id"
        const val KEY_TTS_VOICE = "tts_voice_id"
        const val KEY_TTS_PROTOCOL = "tts_protocol"
    }
}