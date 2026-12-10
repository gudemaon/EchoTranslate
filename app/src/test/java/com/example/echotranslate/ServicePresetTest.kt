package com.example.echotranslate

import com.example.echotranslate.data.ModelConfig
import com.example.echotranslate.data.ServicePreset
import com.example.echotranslate.data.TtsConfig
import com.example.echotranslate.data.TtsProtocol
import com.example.echotranslate.data.VoiceCatalog
import com.example.echotranslate.data.applyPreset
import com.example.echotranslate.data.presetForChatUrl
import com.example.echotranslate.data.presetForTtsUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 06-FIX：服务商预设与音色目录单元测试。
 * 覆盖：下拉选项组成（翻译不含 MiniMax / TTS 不含 DeepSeek）、
 * URL→预设反查（含 /v1 与结尾斜杠归一化）、应用预设的字段填写，
 * 以及「切换服务商必须清空 API Key（TTS 另清音色）」这一核心约束。
 */
class ServicePresetTest {

    // ── 下拉选项组成 ──

    @Test
    fun chatOptions_excludeMinimax_includeCustom() {
        val options = ServicePreset.chatOptions()
        assertTrue(options.contains(ServicePreset.DEEPSEEK))
        assertTrue(options.contains(ServicePreset.OPENAI))
        assertTrue(options.contains(ServicePreset.SILICONFLOW))
        assertTrue(options.contains(ServicePreset.CUSTOM))
        // MiniMax 原生聊天接口非 OpenAI 兼容，不得出现在翻译下拉
        assertFalse(options.contains(ServicePreset.MINIMAX))
        assertEquals(ServicePreset.CUSTOM, options.last())
    }

    @Test
    fun ttsOptions_excludeDeepseek_includeMinimax() {
        val options = ServicePreset.ttsOptions()
        assertTrue(options.contains(ServicePreset.MINIMAX))
        assertTrue(options.contains(ServicePreset.OPENAI))
        assertTrue(options.contains(ServicePreset.SILICONFLOW))
        assertTrue(options.contains(ServicePreset.CUSTOM))
        // DeepSeek 无语音合成接口，不得出现在 TTS 下拉
        assertFalse(options.contains(ServicePreset.DEEPSEEK))
    }

    // ── URL → 预设反查 ──

    @Test
    fun presetForChatUrl_exact_and_normalized() {
        assertEquals(ServicePreset.DEEPSEEK, presetForChatUrl("https://api.deepseek.com/v1"))
        // 结尾斜杠 / 缺 /v1 / 首尾空白，归一化后都命中同一预设
        assertEquals(ServicePreset.DEEPSEEK, presetForChatUrl("https://api.deepseek.com"))
        assertEquals(ServicePreset.DEEPSEEK, presetForChatUrl(" https://api.deepseek.com/v1/ "))
        assertEquals(ServicePreset.OPENAI, presetForChatUrl("https://api.openai.com/v1"))
        assertEquals(ServicePreset.SILICONFLOW, presetForChatUrl("https://api.siliconflow.cn/v1"))
        // 未命中 = 自定义
        assertEquals(ServicePreset.CUSTOM, presetForChatUrl("http://127.0.0.1:8000/v1"))
        assertEquals(ServicePreset.CUSTOM, presetForChatUrl(""))
    }

    @Test
    fun presetForTtsUrl_exact_and_normalized() {
        assertEquals(ServicePreset.MINIMAX, presetForTtsUrl("https://api.minimaxi.com"))
        assertEquals(ServicePreset.MINIMAX, presetForTtsUrl("https://api.minimaxi.com/"))
        assertEquals(ServicePreset.OPENAI, presetForTtsUrl("https://api.openai.com/v1"))
        assertEquals(ServicePreset.SILICONFLOW, presetForTtsUrl("https://api.siliconflow.cn/v1"))
        assertEquals(ServicePreset.CUSTOM, presetForTtsUrl("http://192.168.1.5:8000/v1"))
    }

    // ── applyPreset：字段填写 ──

    @Test
    fun applyChatPreset_fillsUrlAndModel() {
        val config = ModelConfig(
            baseUrl = "https://old.example.com/v1",
            apiKey = "sk-old",
            modelId = "old-model"
        )
        val result = config.applyPreset(ServicePreset.DEEPSEEK)
        assertEquals("https://api.deepseek.com/v1", result.baseUrl)
        assertEquals("deepseek-chat", result.modelId)
    }

    @Test
    fun applyTtsPreset_fillsUrlModelAndProtocol() {
        val config = TtsConfig(
            baseUrl = "https://old.example.com",
            apiKey = "sk-old",
            modelId = "old",
            voiceId = "old-voice",
            protocol = TtsProtocol.OPENAI
        )
        val result = config.applyPreset(ServicePreset.MINIMAX)
        assertEquals("https://api.minimaxi.com", result.baseUrl)
        assertEquals("speech-2.8-turbo", result.modelId)
        assertEquals(TtsProtocol.MINIMAX, result.protocol)
    }

    // ── applyPreset：清空密钥（核心约束：切换服务商不得误用旧密钥）──

    @Test
    fun applyChatPreset_clearsApiKey() {
        val config = ModelConfig(
            baseUrl = "https://api.deepseek.com/v1",
            apiKey = "sk-secret",
            modelId = "deepseek-chat"
        )
        val result = config.applyPreset(ServicePreset.OPENAI)
        assertEquals("", result.apiKey)
        assertEquals("https://api.openai.com/v1", result.baseUrl)
        assertEquals("gpt-4o-mini", result.modelId)
    }

    @Test
    fun applyTtsPreset_clearsApiKeyAndVoice() {
        val config = TtsConfig(
            baseUrl = "https://api.minimaxi.com",
            apiKey = "sk-secret",
            modelId = "speech-2.8-turbo",
            voiceId = "female-shaonv",
            protocol = TtsProtocol.MINIMAX
        )
        val result = config.applyPreset(ServicePreset.OPENAI)
        assertEquals("", result.apiKey)
        assertEquals("", result.voiceId)
        assertEquals(TtsProtocol.OPENAI, result.protocol)
    }

    @Test
    fun applyCustomPreset_onlyClearsSecrets() {
        // 自定义地址：不改已填 URL/模型，只清 Key（TTS 另清音色）
        val chat = ModelConfig(
            baseUrl = "http://127.0.0.1:8000/v1",
            apiKey = "sk-x",
            modelId = "local"
        ).applyPreset(ServicePreset.CUSTOM)
        assertEquals("http://127.0.0.1:8000/v1", chat.baseUrl)
        assertEquals("local", chat.modelId)
        assertEquals("", chat.apiKey)

        val tts = TtsConfig(
            baseUrl = "http://127.0.0.1:8000/v1",
            apiKey = "sk-x",
            voiceId = "v1"
        ).applyPreset(ServicePreset.CUSTOM)
        assertEquals("http://127.0.0.1:8000/v1", tts.baseUrl)
        assertEquals("", tts.apiKey)
        assertEquals("", tts.voiceId)
    }

    // ── 音色目录 ──

    @Test
    fun voiceCatalog_mapsMinimaxAndOpenai() {
        assertEquals("female-shaonv", VoiceCatalog.femaleVoice(ServicePreset.MINIMAX))
        assertEquals("male-qn-qingse", VoiceCatalog.maleVoice(ServicePreset.MINIMAX))
        assertEquals("nova", VoiceCatalog.femaleVoice(ServicePreset.OPENAI))
        assertEquals("onyx", VoiceCatalog.maleVoice(ServicePreset.OPENAI))
    }

    @Test
    fun voiceCatalog_noMappingForOthers() {
        assertNull(VoiceCatalog.femaleVoice(ServicePreset.SILICONFLOW))
        assertNull(VoiceCatalog.maleVoice(ServicePreset.CUSTOM))
        assertEquals(emptyList<String>(), VoiceCatalog.builtInVoices(ServicePreset.SILICONFLOW))
        assertEquals(
            listOf("female-shaonv", "male-qn-qingse"),
            VoiceCatalog.builtInVoices(ServicePreset.MINIMAX)
        )
    }
}