package com.example.echotranslate

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ClipEntry
import androidx.core.content.ContextCompat
import com.example.echotranslate.audio.SpeechRecognizerHelper
import com.example.echotranslate.audio.TtsAudioStore
import com.example.echotranslate.audio.TtsPlayer
import com.example.echotranslate.data.ModelConfig
import com.example.echotranslate.data.SettingsStore
import com.example.echotranslate.data.TranslateLang
import com.example.echotranslate.data.TtsConfig
import com.example.echotranslate.remote.ApiException
import com.example.echotranslate.remote.ConnectionTestResult
import com.example.echotranslate.remote.DeepSeekClient
import com.example.echotranslate.remote.MiniMaxTtsClient
import com.example.echotranslate.ui.settings.SettingsScreen
import com.example.echotranslate.ui.theme.EchoTranslateTheme
import com.example.echotranslate.ui.translate.AudioUiState
import com.example.echotranslate.ui.translate.MicUiState
import com.example.echotranslate.ui.translate.TranslateScreen
import com.example.echotranslate.ui.translate.TranslateTimings
import com.example.echotranslate.ui.translate.TranslateUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "EchoTranslate"

/** Phase 06-FIX：长按判定阈值（ms）——低于该时长的松开视为误触，取消本轮识别。 */
private const val MIC_MIN_HOLD_MS = 400L

/** Phase 06-FIX：最终识别结果看门狗（ms）——松开后超时无结果则取消会话，防止 UI 卡死。 */
private const val MIC_STOP_TIMEOUT_MS = 6000L

class MainActivity : ComponentActivity() {

    private lateinit var store: SettingsStore
    private lateinit var deepSeekClient: DeepSeekClient
    private lateinit var ttsClient: MiniMaxTtsClient
    private lateinit var audioStore: TtsAudioStore
    private lateinit var ttsPlayer: TtsPlayer
    private lateinit var speechHelper: SpeechRecognizerHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = SettingsStore(applicationContext)
        deepSeekClient = DeepSeekClient()
        ttsClient = MiniMaxTtsClient()
        audioStore = TtsAudioStore(applicationContext)
        ttsPlayer = TtsPlayer(this)
        speechHelper = SpeechRecognizerHelper(this)
        setContent {
            EchoTranslateTheme {
                EchoTranslateApp(store, deepSeekClient, ttsClient, audioStore, ttsPlayer, speechHelper)
            }
        }
    }

    override fun onStop() {
        // 离开前台：取消进行中的识别，释放麦克风（回前台后需重新长按；
        // 若正处于"松开等待结果"，MainActivity 的看门狗会把状态收回 Idle）
        speechHelper.cancel()
        super.onStop()
    }

    override fun onDestroy() {
        speechHelper.destroy()
        ttsPlayer.release()
        super.onDestroy()
    }
}

@Composable
private fun EchoTranslateApp(
    store: SettingsStore,
    deepSeekClient: DeepSeekClient,
    ttsClient: MiniMaxTtsClient,
    audioStore: TtsAudioStore,
    ttsPlayer: TtsPlayer,
    speechHelper: SpeechRecognizerHelper
) {
    var settings by remember { mutableStateOf(store.load()) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var translateState by remember { mutableStateOf<TranslateUiState>(TranslateUiState.Idle) }
    var audioState by remember { mutableStateOf<AudioUiState>(AudioUiState.Idle) }
    var audioPlaying by remember { mutableStateOf(false) }
    // Phase 05-A：本轮链路真实耗时（译文下方展示）与重复请求守卫
    var timings by remember { mutableStateOf<TranslateTimings?>(null) }
    var translateJob by remember { mutableStateOf<Job?>(null) }
    val timingCtx = remember { TimingContext() }
    // 语音识别（Phase 03）：输入文本上提到这一层，识别成功后写回输入框并自动翻译
    var input by remember { mutableStateOf("") }
    var micState by remember { mutableStateOf<MicUiState>(MicUiState.Idle) }
    // Phase 06-FIX：「松开等待最终结果」看门狗——超时未出结果则取消会话，防止 UI 卡在识别中
    var micStopWatchdog by remember { mutableStateOf<Job?>(null) }
    // noinspection SpellCheckingInspection（snackbar 为 Material3 标准术语，非拼写错误）
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current

    /**
     * Phase 05-A：链路中断（TTS 失败 / 播放失败）——把耗时结算到当前时刻，
     * 播放准备环节留空；正常路径由 ttsPlayer.onStart 回调结算。
     */
    fun settlePartialTimings(stage: String) {
        val totalMs = SystemClock.elapsedRealtime() - timingCtx.runStartMs
        timings = TranslateTimings(
            asrMs = timingCtx.asrMs,
            llmMs = timingCtx.llmMs,
            ttsMs = timingCtx.ttsMs,
            prepMs = null,
            totalMs = totalMs
        )
        Log.i(
            TAG,
            "timing($stage): llm=${timingCtx.llmMs}ms tts=${timingCtx.ttsMs}ms total=${totalMs}ms"
        )
    }

    // 播放器回调 → 界面状态
    LaunchedEffect(ttsPlayer) {
        ttsPlayer.onStart = {
            audioPlaying = true
            // Phase 05-A：播放准备计时——真正出声这一刻结算本轮耗时
            if (timingCtx.playing) {
                timingCtx.playing = false
                val now = SystemClock.elapsedRealtime()
                val prepMs = now - timingCtx.prepStartMs
                val totalMs = now - timingCtx.runStartMs
                timings = TranslateTimings(
                    asrMs = timingCtx.asrMs,
                    llmMs = timingCtx.llmMs,
                    ttsMs = timingCtx.ttsMs,
                    prepMs = prepMs,
                    totalMs = totalMs
                )
                Log.i(
                    TAG,
                    "timing: asr=${timingCtx.asrMs}ms llm=${timingCtx.llmMs}ms " +
                        "tts=${timingCtx.ttsMs}ms prep=${prepMs}ms total=${totalMs}ms"
                )
            }
        }
        ttsPlayer.onCompletion = { audioPlaying = false }
        ttsPlayer.onError = { message ->
            audioPlaying = false
            audioState = AudioUiState.Error(message)
            // 播放环节失败：结算到此刻的耗时（播放准备记为未完成）
            if (timingCtx.playing) {
                timingCtx.playing = false
                settlePartialTimings("播放失败")
            }
        }
    }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    // ---- 语音识别（Phase 03）----

    /** 开始监听：识别语言 = 当前源语言。立即切到监听态，静音时 UI 也有反馈。 */
    fun startSpeechRecognition() {
        micState = MicUiState.Listening("")
        // Phase 06-FIX：清掉上一轮可能残留的看门狗
        micStopWatchdog?.cancel()
        micStopWatchdog = null
        // Phase 05-A：ASR 计时起点（识别结果到达时结算）
        timingCtx.asrStartMs = SystemClock.elapsedRealtime()
        speechHelper.start(settings.sourceLang)
        Log.i(TAG, "speech recognition started: ${settings.sourceLang}")
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSpeechRecognition()
        } else {
            // 权限被拒：给出去系统设置开启的指引，不反复弹窗
            notify("麦克风权限被拒绝，可在系统设置 → 应用信息 → 权限中开启")
        }
    }

    /**
     * Phase 06-FIX：麦克风按钮按下（长按录音开始）。
     * - 会话进行中（Listening / Finalizing）：忽略，防止重复识别；
     * - 无权限：弹申请，授权后开始识别；
     * - 其余：立即开始监听（识别在按住期间进行，松开即出结果）。
     */
    fun onMicPressStart() {
        if (micState is MicUiState.Listening || micState is MicUiState.Finalizing) {
            Log.i(TAG, "onMicPressStart: 识别进行中，忽略重复按下")
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startSpeechRecognition()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    /**
     * Phase 06-FIX：麦克风按钮松开（[holdMs] 为按住时长，毫秒）。
     * - 短按（< [MIC_MIN_HOLD_MS]）：视为误触——取消本轮并提示用法；
     *   取消后的迟到回调由识别器 cancelledByUser 守卫吞掉，不会误触发翻译；
     * - 长按松开：请求最终识别结果，到达后自动翻译朗读；
     *   同时启动看门狗，超时未出结果则取消会话，防止 UI 卡在「识别中」。
     */
    fun onMicPressEnd(holdMs: Long) {
        val inSession =
            micState is MicUiState.Listening || micState is MicUiState.Finalizing
        if (!inSession) {
            // 无会话（如权限弹窗刚被授权前的短按）：仅短按给用法提示
            if (holdMs < MIC_MIN_HOLD_MS) {
                notify("长按麦克风说话，松开自动翻译并朗读")
            }
            return
        }
        if (holdMs < MIC_MIN_HOLD_MS) {
            speechHelper.cancel()
            micState = MicUiState.Idle
            micStopWatchdog?.cancel()
            micStopWatchdog = null
            Log.i(TAG, "mic short press (${holdMs}ms): 视为误触，取消本轮")
            notify("长按麦克风说话，松开自动翻译并朗读")
            return
        }
        micState = MicUiState.Finalizing
        Log.i(TAG, "mic released after ${holdMs}ms: 请求最终识别结果")
        speechHelper.stop()
        micStopWatchdog?.cancel()
        micStopWatchdog = scope.launch {
            delay(MIC_STOP_TIMEOUT_MS)
            if (micState is MicUiState.Listening || micState is MicUiState.Finalizing) {
                Log.w(TAG, "识别结果超时：取消会话")
                speechHelper.cancel()
                micState = MicUiState.Idle
                notify("识别响应超时，请重新长按麦克风说话")
            }
        }
    }

    fun updateLanguages(source: TranslateLang, target: TranslateLang) {
        settings = settings.copy(sourceLang = source, targetLang = target)
        store.saveLanguages(source, target)
        // 语言变了：上一次的译文、语音与耗时统计作废，重置
        // Phase 05-FIX：取消进行中的翻译——否则旧语言对的任务会在切换完成后到达，
        // 覆盖已重置的状态并播放旧目标语言的音频（复用错误音频的漏洞）
        translateJob?.cancel()
        translateJob = null
        Log.i(TAG, "language switched ${source}->${target}: 取消进行中的翻译任务")
        ttsPlayer.stop()
        audioPlaying = false
        translateState = TranslateUiState.Idle
        audioState = AudioUiState.Idle
        timings = null
        timingCtx.playing = false
        // 进行中的识别也取消，避免继续按旧语言识别
        // （Phase 06-FIX：连 Finalizing——已松开等待最终结果——一起覆盖）
        if (micState is MicUiState.Listening || micState is MicUiState.Finalizing) {
            speechHelper.cancel()
            micState = MicUiState.Idle
        }
    }

    fun copyTranslation() {
        val state = translateState
        if (state is TranslateUiState.Success) {
            scope.launch {
                clipboard.setClipEntry(
                    ClipEntry(ClipData.newPlainText("译文", state.text))
                )
            }
            notify("已复制译文")
        }
    }

    fun replayAudio() {
        val state = audioState
        if (state is AudioUiState.Ready) {
            Log.i(TAG, "replay requested: ${state.path}")
            // 请求播放即置 playing：prepare 窗口期 UI 不显示「语音已生成」
            audioPlaying = true
            ttsPlayer.play(File(state.path))
        }
    }

    /**
     * 发起翻译；成功后自动合成译文语音并播放（未配置 TTS 则跳过）。
     * Phase 05-A：全程记录真实耗时（[asrMs] 仅语音输入时由识别回调传入）；
     * 上一轮未完成时忽略重复请求，避免并发重复调用翻译接口。
     */
    fun runTranslate(rawInput: String, asrMs: Long? = null) {
        val text = rawInput.trim()
        if (text.isEmpty()) return
        val config = settings.translation
        if (config.baseUrl.isBlank() || config.modelId.isBlank()) {
            translateState =
                TranslateUiState.Error("请先在设置中配置翻译模型的 Base URL 与 Model ID")
            return
        }
        val running = translateJob
        if (running != null && running.isActive) {
            Log.i(TAG, "runTranslate: 上一轮翻译仍在进行，忽略重复请求")
            return
        }
        ttsPlayer.stop()
        audioPlaying = false
        audioState = AudioUiState.Idle
        timings = null
        // 本轮计时起点 = 发起翻译（总耗时记到这里 → 开始播放）
        timingCtx.runStartMs = SystemClock.elapsedRealtime()
        timingCtx.asrMs = asrMs
        timingCtx.llmMs = null
        timingCtx.ttsMs = null
        timingCtx.playing = false
        translateJob = scope.launch {
            translateState = TranslateUiState.Loading
            val translated = try {
                val tLlm = SystemClock.elapsedRealtime()
                val result = deepSeekClient.translate(
                    config,
                    settings.sourceLang,
                    settings.targetLang,
                    text
                )
                timingCtx.llmMs = SystemClock.elapsedRealtime() - tLlm
                result
            } catch (e: CancellationException) {
                // Phase 05-FIX：语言切换取消的任务不当错误处理，不覆盖已重置的状态
                throw e
            } catch (e: ApiException) {
                translateState = TranslateUiState.Error(e.message ?: "翻译失败")
                return@launch
            } catch (e: Exception) {
                translateState = TranslateUiState.Error("翻译失败：${e.message}")
                return@launch
            }
            translateState = TranslateUiState.Success(translated)
            Log.i(TAG, "translate ok: ${translated.length} chars, llm=${timingCtx.llmMs}ms")

            val ttsConfig = settings.tts
            // API Key 可选：无 Key 的本地服务同样可合成
            if (ttsConfig.baseUrl.isBlank() || ttsConfig.modelId.isBlank()) {
                audioState = AudioUiState.NotConfigured
                // 无 TTS：总耗时 = 翻译耗时
                val totalMs = SystemClock.elapsedRealtime() - timingCtx.runStartMs
                timings = TranslateTimings(
                    asrMs = timingCtx.asrMs,
                    llmMs = timingCtx.llmMs,
                    ttsMs = null,
                    prepMs = null,
                    totalMs = totalMs
                )
                Log.i(TAG, "timing(no tts): llm=${timingCtx.llmMs}ms total=${totalMs}ms")
                return@launch
            }
            audioState = AudioUiState.Generating
            try {
                val tTts = SystemClock.elapsedRealtime()
                // Phase 05-FIX：传入目标语言——MiniMax 原生协议据此映射 language_boost
                // （修复日语汉字被以中文发音朗读）；OpenAI 兼容协议忽略该参数
                val mp3 = ttsClient.synthesize(ttsConfig, translated, settings.targetLang)
                timingCtx.ttsMs = SystemClock.elapsedRealtime() - tTts
                Log.i(TAG, "tts synthesized: ${mp3.size} bytes, tts=${timingCtx.ttsMs}ms")
                ttsPlayer.stop()
                // Phase 05-A：MP3 写盘移到 IO 线程（原先在主线程写文件）
                val file = withContext(Dispatchers.IO) { audioStore.save(mp3) }
                audioState = AudioUiState.Ready(file.absolutePath)
                // 请求播放即置 playing：prepare 窗口期 UI 不显示「语音已生成」，
                // 播放真正结束/出错时由回调改回，保证状态与实际播放一致
                audioPlaying = true
                // 播放准备计时起点：TtsPlayer.onStart（真正出声）时结算
                timingCtx.prepStartMs = SystemClock.elapsedRealtime()
                timingCtx.playing = true
                ttsPlayer.play(file)
            } catch (e: CancellationException) {
                // Phase 05-FIX：语言切换取消的任务不当错误处理
                throw e
            } catch (e: ApiException) {
                audioState = AudioUiState.Error(e.message ?: "语音合成失败")
                settlePartialTimings("语音合成失败")
            } catch (e: Exception) {
                audioState = AudioUiState.Error("语音合成失败：${e.message}")
                settlePartialTimings("语音合成失败")
            }
        }
    }

    // 识别回调 → partial 实时展示；最终结果写回输入框并自动翻译
    // （翻译成功后的合成与播放由 runTranslate 内部完成）
    // Phase 06-FIX：partial 仅在 Listening 时更新（松开后的迟到 partial 忽略）；
    // onResult / onError 先清看门狗，避免结果到达后又被超时误判
    LaunchedEffect(speechHelper) {
        speechHelper.onPartialResult = { partial ->
            if (micState is MicUiState.Listening) {
                micState = MicUiState.Listening(partial)
            }
        }
        speechHelper.onResult = { text ->
            micStopWatchdog?.cancel()
            micStopWatchdog = null
            micState = MicUiState.Idle
            input = text
            // Phase 05-A：ASR 耗时 = 开始监听 → 识别结果到达
            val asrMs = SystemClock.elapsedRealtime() - timingCtx.asrStartMs
            Log.i(TAG, "speech recognized: ${text.length} chars, asr=${asrMs}ms -> auto translate")
            runTranslate(text, asrMs)
        }
        speechHelper.onError = { message ->
            micStopWatchdog?.cancel()
            micStopWatchdog = null
            micState = MicUiState.Idle
            Log.w(TAG, "speech recognition error: $message")
            notify("识别失败：$message")
        }
    }

    /** 设置页「测试连接」：翻译模型。 */
    suspend fun testTranslation(config: ModelConfig): ConnectionTestResult = try {
        deepSeekClient.testConnection(config)
        ConnectionTestResult.Success("连接成功，翻译模型响应正常")
    } catch (e: ApiException) {
        ConnectionTestResult.Failure(e.message ?: "连接失败")
    } catch (e: Exception) {
        ConnectionTestResult.Failure("测试失败：${e.message}")
    }

    /** 设置页「测试连接」：TTS 模型。 */
    suspend fun testTts(config: TtsConfig): ConnectionTestResult = try {
        ttsClient.testConnection(config)
        ConnectionTestResult.Success("连接成功，语音接口响应正常")
    } catch (e: ApiException) {
        ConnectionTestResult.Failure(e.message ?: "连接失败")
    } catch (e: Exception) {
        ConnectionTestResult.Failure("测试失败：${e.message}")
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        // Phase 04：inset 由各屏幕自行处理（翻译页底部动作条需要延伸到屏幕底边），
        // Scaffold 不再统一消费 safeDrawing，避免双重 padding。
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        BackHandler(enabled = showSettings) { showSettings = false }

        if (showSettings) {
            SettingsScreen(
                settings = settings,
                onSave = { translation: ModelConfig, tts: TtsConfig ->
                    try {
                        store.saveModels(translation, tts)
                        settings = settings.copy(translation = translation, tts = tts)
                        notify("设置已保存")
                    } catch (e: IllegalStateException) {
                        notify("密钥保存失败：${e.message}")
                    }
                },
                onTestTranslation = { config -> testTranslation(config) },
                onTestTts = { config -> testTts(config) },
                onBack = { showSettings = false },
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            TranslateScreen(
                settings = settings,
                input = input,
                onInputChange = { input = it },
                onSourceLangChange = { lang ->
                    // 与目标语言相同则视为交换
                    val target =
                        if (lang == settings.targetLang) settings.sourceLang else settings.targetLang
                    updateLanguages(lang, target)
                },
                onTargetLangChange = { lang ->
                    val source =
                        if (lang == settings.sourceLang) settings.targetLang else settings.sourceLang
                    updateLanguages(source, lang)
                },
                onSwapLangs = { updateLanguages(settings.targetLang, settings.sourceLang) },
                onOpenSettings = { showSettings = true },
                onTranslate = { runTranslate(it) },
                onCopyTranslation = { copyTranslation() },
                onReplayAudio = { replayAudio() },
                onMicPressStart = { onMicPressStart() },
                onMicPressEnd = { holdMs -> onMicPressEnd(holdMs) },
                micState = micState,
                translateState = translateState,
                audioState = audioState,
                audioPlaying = audioPlaying,
                timings = timings,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}

/**
 * Phase 05-A：一轮翻译链路的计时上下文。
 * 由 remember 持有、跨重组稳定；只在主线程读写（UI 回调与协程都在主线程结算）。
 */
private class TimingContext {
    /** 开始识别监听的时刻（elapsedRealtime，ms）。 */
    var asrStartMs = 0L

    /** 发起翻译的时刻（总耗时起点）。 */
    var runStartMs = 0L

    /** 请求播放（音频文件就绪）的时刻（播放准备起点）。 */
    var prepStartMs = 0L

    /** 是否处于「已请求播放、等待出声」窗口：TtsPlayer.onStart 回调据此结算。 */
    var playing = false

    /** 识别耗时；仅语音输入时记录，文本翻译为 null。 */
    var asrMs: Long? = null

    /** 翻译（LLM）耗时。 */
    var llmMs: Long? = null

    /** 语音合成（TTS）耗时。 */
    var ttsMs: Long? = null
}