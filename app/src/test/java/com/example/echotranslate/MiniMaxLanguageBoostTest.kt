package com.example.echotranslate

import com.example.echotranslate.data.TranslateLang
import com.example.echotranslate.remote.MiniMaxTtsClient
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Phase 05-FIX：MiniMax language_boost 映射的纯函数测试。
 * 目标语言必须映射为 Chinese/English/Japanese（不再固定 auto，
 * 否则日语译文中的汉字会被以中文发音朗读）。
 */
class MiniMaxLanguageBoostTest {

    @Test
    fun chinese_mapsToChineseBoost() {
        assertEquals("Chinese", MiniMaxTtsClient.languageBoostFor(TranslateLang.ZH))
    }

    @Test
    fun english_mapsToEnglishBoost() {
        assertEquals("English", MiniMaxTtsClient.languageBoostFor(TranslateLang.EN))
    }

    @Test
    fun japanese_mapsToJapaneseBoost() {
        assertEquals("Japanese", MiniMaxTtsClient.languageBoostFor(TranslateLang.JA))
    }

    @Test
    fun nullTargetLang_fallsBackToAuto() {
        assertEquals("auto", MiniMaxTtsClient.languageBoostFor(null))
    }
}
