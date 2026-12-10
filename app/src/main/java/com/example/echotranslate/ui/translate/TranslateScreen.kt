package com.example.echotranslate.ui.translate

import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.echotranslate.data.AppSettings
import com.example.echotranslate.data.TranslateLang
import kotlin.math.PI
import kotlin.math.sin

/**
 * 翻译页（Phase 04 日系极简重设计）。
 * 界面状态由外部传入；网络请求、语音识别与音频播放逻辑一律在 MainActivity，本文件只改视觉与交互层。
 * 布局：上方为可滚动内容（字标 / 语言选择 / 原文卡片 / 译文结果），
 * 下方为固定位置的动作条（翻译按钮 + 麦克风按钮）；监听反馈条出现在动作条上方，
 * 因此麦克风按钮位置在监听开始/结束、键盘开合时保持稳定。
 */
@Composable
fun TranslateScreen(
    settings: AppSettings,
    input: String,
    onInputChange: (String) -> Unit,
    onSourceLangChange: (TranslateLang) -> Unit,
    onTargetLangChange: (TranslateLang) -> Unit,
    onSwapLangs: () -> Unit,
    onOpenSettings: () -> Unit,
    onTranslate: (String) -> Unit,
    onCopyTranslation: () -> Unit,
    onReplayAudio: () -> Unit,
    onMicPressStart: () -> Unit,
    onMicPressEnd: (holdMs: Long) -> Unit,
    micState: MicUiState,
    translateState: TranslateUiState,
    audioState: AudioUiState,
    audioPlaying: Boolean,
    timings: TranslateTimings? = null,
    modifier: Modifier = Modifier
) {
    val currentMic = micState
    // Phase 06-FIX：Finalizing（已松开、等待最终识别结果）也算"识别进行中"：
    // 反馈条 / 脉冲环 / 翻译按钮禁用保持一致，避免中间态被误操作
    val listening = currentMic is MicUiState.Listening || currentMic is MicUiState.Finalizing
    val colorScheme = MaterialTheme.colorScheme
    var sourceExpanded by remember { mutableStateOf(false) }
    var targetExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
    ) {
        // ── 可滚动内容 ──
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 136.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 字标 + 设置入口（Phase 04-FIX：标题区收紧）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "EchoTranslate",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "文本翻译 · 语音朗读",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons_Menu,
                        contentDescription = "打开设置",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // 语言选择：源语言 ⇄ 目标语言（Phase 04-FIX：整行压缩）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LangSelector(
                    label = "源语言",
                    selected = settings.sourceLang,
                    onSelect = onSourceLangChange,
                    expanded = sourceExpanded,
                    onExpandedChange = { sourceExpanded = it },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onSwapLangs) {
                    Icon(
                        imageVector = Icons_Swap,
                        contentDescription = "交换语言",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                LangSelector(
                    label = "目标语言",
                    selected = settings.targetLang,
                    onSelect = onTargetLangChange,
                    expanded = targetExpanded,
                    onExpandedChange = { targetExpanded = it },
                    modifier = Modifier.weight(1f)
                )
            }

            // 原文卡片
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surface,
                border = BorderStroke(1.dp, colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "原文",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (input.isNotEmpty()) {
                            Text(
                                text = "${input.length} 字",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    BasicTextField(
                        value = input,
                        onValueChange = onInputChange,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        decorationBox = { innerTextField ->
                            // Phase 04-FIX：输入区给到 ~5 行高度，首页不再只剩一行框
                            Box(modifier = Modifier.fillMaxWidth().heightIn(min = 108.dp)) {
                                if (input.isEmpty()) {
                                    Text(
                                        text = "输入要翻译的内容…",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            }

            // 翻译结果区（Phase 04-FIX：Idle 增加空状态卡片，填充首页留白）
            when (val state = translateState) {
                TranslateUiState.Idle -> EmptyResultCard()
                TranslateUiState.Loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colorScheme.primary
                    )
                    Text(
                        text = "翻译中…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                is TranslateUiState.Success -> TranslationResultCard(
                    text = state.text,
                    timings = timings,
                    audioState = audioState,
                    audioPlaying = audioPlaying,
                    onCopy = onCopyTranslation,
                    onReplay = onReplayAudio
                )
                is TranslateUiState.Error -> Text(
                    text = state.message,
                    color = colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            // 页脚说明
            Text(
                text = "长按麦克风说话，松开自动翻译并朗读；识别语言跟随源语言（中 / 英 / 日）",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        // ── 固定底部：监听反馈条 + 动作条 ──
        Column(modifier = Modifier.align(Alignment.BottomCenter)) {
            if (listening) {
                ListeningFeedback(
                    partial = (currentMic as? MicUiState.Listening)?.partial.orEmpty(),
                    finalizing = currentMic is MicUiState.Finalizing
                )
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                color = colorScheme.surface,
                border = BorderStroke(1.dp, colorScheme.outlineVariant)
            ) {
                // Phase 04-FIX：动作条降高（翻译钮 44dp + 内边距 8dp），麦克风相对更突出
                Row(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { onTranslate(input) },
                        enabled = input.isNotBlank() &&
                            translateState != TranslateUiState.Loading &&
                            !listening,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary,
                            disabledContainerColor = colorScheme.surfaceVariant,
                            disabledContentColor = colorScheme.onSurfaceVariant
                        )
                    ) {
                        Text("翻译")
                    }
                    MicButton(
                        state = currentMic,
                        onPressStart = onMicPressStart,
                        onPressEnd = onMicPressEnd
                    )
                }
            }
        }
    }
}

/** 语言选择器：发丝线描边的圆角块，点按弹出下拉菜单（替代 OutlinedTextField 模板感）。 */
@Composable
private fun LangSelector(
    label: String,
    selected: TranslateLang,
    onSelect: (TranslateLang) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onExpandedChange(!expanded) },
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = selected.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = Icons_ChevronDown,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) }
        ) {
            TranslateLang.entries.forEach { lang ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = lang.label,
                            style = if (lang == selected) {
                                MaterialTheme.typography.bodyMedium.copy(
                                    color = colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            } else {
                                MaterialTheme.typography.bodyMedium
                            }
                        )
                    },
                    onClick = {
                        onSelect(lang)
                        onExpandedChange(false)
                    }
                )
            }
        }
    }
}

/** 监听反馈条：均衡器竖条动画 + 实时部分识别文本。出现在动作条上方，不移动麦克风按钮。
 *  Phase 06-FIX：[finalizing] = 已松开、等待最终识别结果，提示语相应变化。 */
@Composable
private fun ListeningFeedback(partial: String, finalizing: Boolean = false) {
    val colorScheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "eq")
    val durations = intArrayOf(420, 560, 480, 640, 500)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            for (i in durations.indices) {
                val barHeight by transition.animateFloat(
                    initialValue = 5f,
                    targetValue = 16f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = durations[i]),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "eqBar$i"
                )
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = barHeight.dp)
                        .background(
                            color = colorScheme.primary,
                            shape = RoundedCornerShape(1.5.dp)
                        )
                )
            }
        }
        Text(
            text = when {
                finalizing -> "识别中…"
                partial.isBlank() -> "正在聆听，请说话…"
                else -> partial
            },
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 麦克风按钮：空闲 = 抹茶容器底 + 麦克风图标；监听中 = 主色底 + 停止图标，外围双脉冲环。
 *  Phase 04-FIX：动作条降高后圆钮保持 54dp（大于翻译钮），空闲加一圈淡主色描边突出。
 *  Phase 06-FIX：长按录音交互——按下立即开始监听，松开回传按住时长（毫秒）；
 *  短按误触过滤与重复识别防护由 MainActivity 判定。 */
@Composable
private fun MicButton(
    state: MicUiState,
    onPressStart: () -> Unit,
    onPressEnd: (holdMs: Long) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val listening = state is MicUiState.Listening || state is MicUiState.Finalizing
    // pointerInput(Unit) 不随重组重启（否则长按中途重组会打断手势），回调用 rememberUpdatedState 持有
    val pressStartState = rememberUpdatedState(onPressStart)
    val pressEndState = rememberUpdatedState(onPressEnd)
    Box(
        modifier = Modifier.size(58.dp),
        contentAlignment = Alignment.Center
    ) {
        if (listening) {
            val transition = rememberInfiniteTransition(label = "micPulse")
            val progress by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(2000), RepeatMode.Restart),
                label = "pulse"
            )
            PulseRing(progress = progress, color = colorScheme.primary)
            PulseRing(progress = (progress + 0.5f) % 1f, color = colorScheme.primary)
        }
        Box(
            modifier = Modifier
                .size(54.dp)
                .background(
                    color = if (listening) colorScheme.primary else colorScheme.primaryContainer,
                    shape = CircleShape
                )
                .border(
                    width = 1.dp,
                    color = if (listening) {
                        Color.Transparent
                    } else {
                        colorScheme.primary.copy(alpha = 0.35f)
                    },
                    shape = CircleShape
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        // 按下立即开始监听（识别在按住期间进行，松开即出结果）
                        pressStartState.value()
                        val startMs = SystemClock.uptimeMillis()
                        var ended = false
                        while (!ended) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            // 松开或指针被系统取消都算结束
                            if (change == null || !change.pressed) ended = true
                        }
                        pressEndState.value(SystemClock.uptimeMillis() - startMs)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (listening) Icons_MicStop else Icons_Mic,
                contentDescription = if (listening) "识别中" else "按住说话",
                tint = if (listening) colorScheme.onPrimary else colorScheme.onPrimaryContainer,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/** 脉冲环：从按钮边缘向外扩散并淡出（sin 包络保证出现/消失无跳变）。Phase 04-FIX 收敛幅度更轻量。 */
@Composable
private fun PulseRing(progress: Float, color: Color) {
    Box(
        modifier = Modifier
            .size(54.dp)
            .graphicsLayer {
                alpha = (sin(progress * PI) * 0.28f).toFloat()
                scaleX = 1f + progress * 0.6f
                scaleY = scaleX
            }
            .background(color = color, shape = CircleShape)
    )
}

/** 译文空状态卡片：尚未翻译时以发丝线虚位提示引导输入，填充首页中部留白。 */
@Composable
private fun EmptyResultCard() {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "译文将显示在这里",
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurfaceVariant
            )
            Text(
                text = "输入原文或长按麦克风说话，翻译与朗读会自动完成",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                textAlign = TextAlign.Center
            )
        }
    }
}

/** 译文结果卡片：文本 + 复制 + 重播 + 语音状态 + 耗时统计（Phase 05-A）。 */
@Composable
private fun TranslationResultCard(
    text: String,
    timings: TranslateTimings?,
    audioState: AudioUiState,
    audioPlaying: Boolean,
    onCopy: () -> Unit,
    onReplay: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "译文",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCopy, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons_Copy,
                        contentDescription = "复制译文",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onReplay,
                    enabled = audioState is AudioUiState.Ready,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons_Replay,
                        contentDescription = "重播语音",
                        tint = if (audioState is AudioUiState.Ready) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = colorScheme.onSurface
            )
            // Phase 05-A：译文下方简洁展示本轮真实耗时（只列实际发生的环节）
            timings?.let { TimingsRow(it) }
            AudioStatusRow(audioState, audioPlaying)
        }
    }
}

/** 耗时统计一行（Phase 05-A）：识别 / 翻译 / 合成 / 播放准备 / 总计，null 环节不展示。 */
@Composable
private fun TimingsRow(timings: TranslateTimings) {
    val colorScheme = MaterialTheme.colorScheme
    val parts = buildList {
        timings.asrMs?.let { add("识别 ${formatDuration(it)}") }
        timings.llmMs?.let { add("翻译 ${formatDuration(it)}") }
        timings.ttsMs?.let { add("合成 ${formatDuration(it)}") }
        timings.prepMs?.let { add("播放准备 ${formatDuration(it)}") }
        timings.totalMs?.let { add("总计 ${formatDuration(it)}") }
    }
    if (parts.isEmpty()) return
    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.labelSmall,
        color = colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
    )
}

/** 耗时格式化：<1s 显示毫秒，≥1s 保留一位小数（手拼避免区域设置的小数点差异）。 */
private fun formatDuration(ms: Long): String {
    if (ms < 1_000) return "${ms}ms"
    val tenths = (ms + 50) / 100
    return "${tenths / 10}.${tenths % 10}s"
}

/** 语音状态一行：未配置 / 生成中 / 播放中 / 已就绪 / 出错。 */
@Composable
private fun AudioStatusRow(audioState: AudioUiState, playing: Boolean) {
    val colorScheme = MaterialTheme.colorScheme
    when (audioState) {
        AudioUiState.Idle -> Unit
        AudioUiState.NotConfigured -> Text(
            text = "未配置 TTS，跳过语音朗读",
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant
        )
        AudioUiState.Generating -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
                color = colorScheme.primary
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "正在生成语音…",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
        }
        is AudioUiState.Ready -> Text(
            text = if (playing) "正在播放" else "语音已生成，可点击重播",
            style = MaterialTheme.typography.bodySmall,
            color = if (playing) {
                colorScheme.primary
            } else {
                colorScheme.onSurfaceVariant
            }
        )
        is AudioUiState.Error -> Text(
            text = audioState.message,
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.error
        )
    }
}

// ---- 手绘图标（material-icons-core 无 copy / replay / mic / swap，且不引入 icons-extended 依赖） ----

/** 复制图标：后层 L 形轮廓 + 前层方框（方框中心子路径反向绕向，Union 后中间镂空）。 */
private val Icons_Copy: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Copy",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(16f, 1f)
            horizontalLineTo(4f)
            curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f)
            verticalLineTo(17f)
            horizontalLineTo(4f)
            verticalLineTo(3f)
            horizontalLineTo(16f)
            verticalLineTo(1f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(19f, 5f)
            horizontalLineTo(8f)
            curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f)
            verticalLineTo(21f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f)
            horizontalLineTo(19f)
            curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f)
            verticalLineTo(7f)
            curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f)
            close()
            moveTo(19f, 21f)
            horizontalLineTo(8f)
            verticalLineTo(7f)
            horizontalLineTo(19f)
            verticalLineTo(21f)
            close()
        }
    }.build()
}

/** 重播图标：逆时针圆弧 + 指向圆心的箭头。 */
private val Icons_Replay: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Replay",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 5f)
            verticalLineTo(1f)
            lineTo(7f, 6f)
            lineTo(12f, 11f)
            verticalLineTo(7f)
            curveTo(15.31f, 7f, 18f, 9.69f, 18f, 13f)
            curveTo(18f, 16.31f, 15.31f, 19f, 12f, 19f)
            curveTo(8.69f, 19f, 6f, 16.31f, 6f, 13f)
            horizontalLineTo(4f)
            curveTo(4f, 17.42f, 7.58f, 21f, 12f, 21f)
            curveTo(16.42f, 21f, 20f, 17.42f, 20f, 13f)
            curveTo(20f, 8.58f, 16.42f, 5f, 12f, 5f)
            close()
        }
    }.build()
}

/** 麦克风图标（Material 标准 mic 造型：竖直胶囊 + U 形支架 + 底座）。 */
private val Icons_Mic: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Mic",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 14f)
            curveTo(13.66f, 14f, 15f, 12.66f, 15f, 11f)
            verticalLineTo(5f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
            curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f)
            verticalLineTo(11f)
            curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(17f, 11f)
            curveTo(17f, 13.76f, 14.76f, 16f, 12f, 16f)
            curveTo(9.24f, 16f, 7f, 13.76f, 7f, 11f)
            horizontalLineTo(5f)
            curveTo(5f, 14.53f, 7.61f, 17.43f, 11f, 17.92f)
            verticalLineTo(21f)
            horizontalLineTo(13f)
            verticalLineTo(17.92f)
            curveTo(16.39f, 17.43f, 19f, 14.53f, 19f, 11f)
            horizontalLineTo(17f)
            close()
        }
    }.build()
}

/** 停止图标：圆角方块（监听中 / 等待最终结果中的视觉标识）。 */
private val Icons_MicStop: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "MicStop",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(8f, 6f)
            horizontalLineTo(16f)
            curveTo(17.1f, 6f, 18f, 6.9f, 18f, 8f)
            verticalLineTo(16f)
            curveTo(18f, 17.1f, 17.1f, 18f, 16f, 18f)
            horizontalLineTo(8f)
            curveTo(6.9f, 18f, 6f, 17.1f, 6f, 16f)
            verticalLineTo(8f)
            curveTo(6f, 6.9f, 6.9f, 6f, 8f, 6f)
            close()
        }
    }.build()
}

/** 菜单图标（三横杠，设置入口）。 */
private val Icons_Menu: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Menu",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(4f, 5.25f)
            horizontalLineTo(20f)
            verticalLineTo(6.75f)
            horizontalLineTo(4f)
            close()
            moveTo(4f, 11.25f)
            horizontalLineTo(20f)
            verticalLineTo(12.75f)
            horizontalLineTo(4f)
            close()
            moveTo(4f, 17.25f)
            horizontalLineTo(20f)
            verticalLineTo(18.75f)
            horizontalLineTo(4f)
            close()
        }
    }.build()
}

/** 下拉箭头：小三角。 */
private val Icons_ChevronDown: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ChevronDown",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6f, 9f)
            lineTo(12f, 15f)
            lineTo(18f, 9f)
            close()
        }
    }.build()
}

/** 交换语言图标：上箭头向右、下箭头向左的双横线箭头。 */
private val Icons_Swap: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Swap",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            // 上层：横线 + 右箭头
            moveTo(4f, 7.25f)
            horizontalLineTo(16f)
            verticalLineTo(8.75f)
            horizontalLineTo(4f)
            close()
            moveTo(15.5f, 4.5f)
            lineTo(20.5f, 8f)
            lineTo(15.5f, 11.5f)
            close()
            // 下层：横线 + 左箭头
            moveTo(8f, 15.25f)
            horizontalLineTo(20f)
            verticalLineTo(16.75f)
            horizontalLineTo(8f)
            close()
            moveTo(8.5f, 12.5f)
            lineTo(3.5f, 16f)
            lineTo(8.5f, 19.5f)
            close()
        }
    }.build()
}