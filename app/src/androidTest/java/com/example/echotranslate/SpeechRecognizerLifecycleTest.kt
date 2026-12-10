package com.example.echotranslate

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.echotranslate.audio.SpeechRecognizerHelper
import com.example.echotranslate.data.TranslateLang
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 语音识别生命周期测试（Phase 03）：创建 → start → 回调 → cancel → destroy 全路径不崩溃。
 *
 * - 无识别服务的设备：start() 直接走 onError「未检测到识别服务」分支；
 * - 有识别服务的设备（如本模拟器）：真正开始监听，测试在超时前主动 cancel，
 *   cancel 后不应再收到错误回调（cancelledByUser 守卫）。
 * 识别器必须在主线程创建（回调投递到创建线程的 Looper）。
 */
@RunWith(AndroidJUnit4::class)
class SpeechRecognizerLifecycleTest {

    @Test
    fun helperStartCancelDestroy_noCrash() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context: Context = inst.targetContext
        var helper: SpeechRecognizerHelper? = null
        var errorMessage: String? = null
        var resultText: String? = null

        inst.runOnMainSync {
            val h = SpeechRecognizerHelper(context)
            h.onError = { errorMessage = it }
            h.onResult = { resultText = it }
            h.start(TranslateLang.ZH)
            helper = h
        }
        // 给系统回调一点时间（服务缺失分支立即返回；真实监听分支等待用户/系统结束）
        inst.waitForIdleSync()
        Thread.sleep(1200)
        inst.waitForIdleSync()

        inst.runOnMainSync { helper?.cancel() }
        inst.waitForIdleSync()
        inst.runOnMainSync { helper?.destroy() }
        inst.waitForIdleSync()

        // 主断言：全程无崩溃。若有回调，消息必须非空（可读错误或被守卫吞掉的空串都不应出现）
        errorMessage?.let { assertTrue("错误消息不应为空", it.isNotBlank()) }
        resultText?.let { assertTrue("识别结果不应为空", it.isNotBlank()) }
    }
}