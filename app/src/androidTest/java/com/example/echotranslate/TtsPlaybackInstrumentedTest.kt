package com.example.echotranslate

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.echotranslate.audio.TtsPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 用应用缓存里已有的 MP3（/data/data/.../cache/tts/tts_latest.mp3）做端到端播放验证，
 * 不调用任何网络 API、不清应用数据。
 *
 * 验证 Phase 02-FIX-F 的播放链路：MediaPlayer 初始化 → prepare → start →
 * 播放回调（onStart / onCompletion / onError）→ 重播。
 * 播放器必须在主线程创建与播放（与 App 内一致，回调也投递到主线程）。
 */
@RunWith(AndroidJUnit4::class)
class TtsPlaybackInstrumentedTest {

    private val inst get() = InstrumentationRegistry.getInstrumentation()

    private fun cachedMp3(): File {
        val file = File(inst.targetContext.cacheDir, "tts/tts_latest.mp3")
        assertTrue(
            "缓存音频不存在或过小，无法验证播放: ${file.absolutePath} (${file.length()} bytes)",
            file.exists() && file.length() > 1000
        )
        return file
    }

    @Test
    fun playCachedMp3FiresStartAndCompletion() {
        val file = cachedMp3()
        val started = CountDownLatch(1)
        val completed = CountDownLatch(1)
        val error = AtomicReference<String?>(null)

        inst.runOnMainSync {
            val player = TtsPlayer(inst.targetContext)
            player.onStart = { started.countDown() }
            player.onCompletion = { completed.countDown() }
            player.onError = { error.set(it) }
            player.play(file)
        }

        assertTrue("onStart 未在 10s 内触发（error=${error.get()}）", started.await(10, TimeUnit.SECONDS))
        assertTrue("播放未播完（error=${error.get()}）", completed.await(10, TimeUnit.SECONDS))
        assertNull("不应有播放错误，实际: ${error.get()}", error.get())
    }

    @Test
    fun replayAfterCompletionPlaysAgain() {
        val file = cachedMp3()
        // 两次播放各自一个 latch：CountDownLatch(2) 无法「先等第一次」
        val firstDone = CountDownLatch(1)
        val secondDone = CountDownLatch(1)
        val count = java.util.concurrent.atomic.AtomicInteger(0)
        val error = AtomicReference<String?>(null)
        var player: TtsPlayer? = null

        inst.runOnMainSync {
            player = TtsPlayer(inst.targetContext).apply {
                onCompletion = {
                    if (count.incrementAndGet() == 1) firstDone.countDown()
                    else secondDone.countDown()
                }
                onError = { error.set(it) }
                play(file)
            }
        }
        assertTrue("第一次播放未播完（error=${error.get()}）", firstDone.await(10, TimeUnit.SECONDS))

        inst.runOnMainSync { player?.play(file) }
        assertTrue("重播未播完（error=${error.get()}）", secondDone.await(10, TimeUnit.SECONDS))
        assertNull("不应有播放错误，实际: ${error.get()}", error.get())
    }

    @Test
    fun missingFileReportsErrorWithoutStart() {
        val started = CountDownLatch(1)
        val error = AtomicReference<String?>(null)
        val ghost = File(inst.targetContext.cacheDir, "tts/__not_exist__.mp3")
        assertTrue(ghost.delete() || !ghost.exists())

        inst.runOnMainSync {
            val player = TtsPlayer(inst.targetContext)
            player.onStart = { started.countDown() }
            player.onError = { error.set(it) }
            player.play(ghost)
        }

        assertTrue("文件不存在时不应触发 onStart", !started.await(2, TimeUnit.SECONDS))
        assertEquals("音频文件不存在", error.get())
    }
}