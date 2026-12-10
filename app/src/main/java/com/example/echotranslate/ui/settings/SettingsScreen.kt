package com.example.echotranslate.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.echotranslate.data.AppSettings
import com.example.echotranslate.data.ModelConfig
import com.example.echotranslate.data.ServicePreset
import com.example.echotranslate.data.TtsConfig
import com.example.echotranslate.data.TtsProtocol
import com.example.echotranslate.data.VoiceCatalog
import com.example.echotranslate.data.applyPreset
import com.example.echotranslate.data.presetForChatUrl
import com.example.echotranslate.data.presetForTtsUrl
import com.example.echotranslate.remote.ConnectionTestResult
import kotlinx.coroutines.launch

/**
 * 模型设置页（Phase 04 日系极简重设计）：翻译模型与 TTS 模型各自的
 * Base URL / API Key / Model ID（TTS 另有 Voice ID）。
 * 仅改视觉与交互层；保存/测试连接的逻辑与回调保持原样。
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSave: (ModelConfig, TtsConfig) -> Unit,
    onTestTranslation: suspend (ModelConfig) -> ConnectionTestResult,
    onTestTts: suspend (TtsConfig) -> ConnectionTestResult,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var translation by remember(settings.translation) { mutableStateOf(settings.translation) }
    var tts by remember(settings.tts) { mutableStateOf(settings.tts) }
    val colorScheme = MaterialTheme.colorScheme
    // Phase 06-FIX：服务商下拉的当前项——由 Base URL 反查预设派生；
    // 自定义地址 / 未命中任何预设 → 显示「自定义地址」。
    val selectedChatPreset = remember(translation.baseUrl) { presetForChatUrl(translation.baseUrl) }
    val selectedTtsPreset = remember(tts.baseUrl) { presetForTtsUrl(tts.baseUrl) }
    val openAiTts = tts.protocol == TtsProtocol.OPENAI
    // Phase 06-FIX：音色区派生——已存 Voice ID → 女声 / 男声 / 自定义 三选一
    val femaleVoiceId = VoiceCatalog.femaleVoice(selectedTtsPreset)
    val maleVoiceId = VoiceCatalog.maleVoice(selectedTtsPreset)
    val voiceChoice = when (tts.voiceId) {
        femaleVoiceId -> VoiceChoice.FEMALE
        maleVoiceId -> VoiceChoice.MALE
        else -> VoiceChoice.CUSTOM
    }
    // Phase 06-FIX：高级设置折叠开关（音色区「自定义」入口会展开它）
    var advancedExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
    ) {
        // 顶栏：返回 + 衬线标题
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = colorScheme.onSurface
                )
            }
            Column {
                Text(
                    "设置",
                    style = MaterialTheme.typography.titleLarge,
                    color = colorScheme.onSurface
                )
                Text(
                    "模型与接口配置",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Phase 04-FIX：说明精简为一句（协议细节已在各卡片副题中）
            Text(
                "API Key 经 Android Keystore 加密保存在本机；留空则按无鉴权本地服务处理。",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )

            // ── 翻译模型卡片 ──
            SectionCard(title = "翻译模型", subtitle = "LLM 文本翻译 · OpenAI 兼容 /chat/completions") {
                // Phase 06-FIX：服务商下拉——选中即自动填写 Base URL / Model ID 并清空 API Key
                ServiceDropdown(
                    label = "服务商",
                    options = ServicePreset.chatOptions(),
                    selected = selectedChatPreset,
                    onSelect = { preset ->
                        // 重复点选当前服务商 = 不变（也覆盖自定义地址手改 URL 的场景）；
                        // 切换服务商一律清空 API Key——防止旧服务商密钥被误用到新服务商
                        if (preset != selectedChatPreset) {
                            translation = translation.applyPreset(preset)
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                ConfigField(
                    label = "Base URL",
                    value = translation.baseUrl,
                    placeholder = "https://api.deepseek.com/v1",
                    onChange = { translation = translation.copy(baseUrl = it) }
                )
                Spacer(Modifier.height(10.dp))
                ConfigField(
                    label = "API Key",
                    value = translation.apiKey,
                    placeholder = "sk-…",
                    onChange = { translation = translation.copy(apiKey = it) },
                    masked = true
                )
                Spacer(Modifier.height(10.dp))
                ConfigField(
                    label = "Model ID",
                    value = translation.modelId,
                    placeholder = "deepseek-chat",
                    onChange = { translation = translation.copy(modelId = it) }
                )
                Spacer(Modifier.height(12.dp))
                ConnectionTestButton(config = translation, onTest = onTestTranslation)
            }

            // ── 语音合成卡片 ──
            SectionCard(title = "语音合成（TTS）", subtitle = "译文语音朗读 · 按所选协议请求对应端点") {
                // Phase 06-FIX：服务商下拉取代原「TTS 协议」分段选择器——
                // 协议由服务商决定（MiniMax 原生 / OpenAI 兼容），不再单独暴露
                ServiceDropdown(
                    label = "服务商",
                    options = ServicePreset.ttsOptions(),
                    selected = selectedTtsPreset,
                    onSelect = { preset ->
                        if (preset != selectedTtsPreset) {
                            // 切换服务商：自动填写 Base URL / 协议 / 模型，
                            // 并清空 API Key 与音色（两者都与服务商绑定，不得跨服务商误用）
                            tts = tts.applyPreset(preset)
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                ConfigField(
                    label = "Base URL",
                    value = tts.baseUrl,
                    placeholder = if (openAiTts) "https://api.openai.com/v1" else "https://api.minimaxi.com",
                    onChange = { tts = tts.copy(baseUrl = it) }
                )
                Spacer(Modifier.height(10.dp))
                ConfigField(
                    label = "API Key（可留空）",
                    value = tts.apiKey,
                    placeholder = "sk-…",
                    onChange = { tts = tts.copy(apiKey = it) },
                    masked = true
                )
                Spacer(Modifier.height(10.dp))
                ConfigField(
                    label = "Model ID",
                    value = tts.modelId,
                    placeholder = if (openAiTts) "tts-1" else "speech-2.8-turbo",
                    onChange = { tts = tts.copy(modelId = it) }
                )
                Spacer(Modifier.height(12.dp))
                ConnectionTestButton(config = tts, onTest = onTestTts)
            }

            // ── 音色区 ──（Phase 06-FIX：默认仅男声/女声，按服务商映射到具体 Voice ID）
            SectionCard(title = "音色", subtitle = "朗读音色 · 按服务商映射系统音色") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VoiceChip(
                        label = "女声",
                        selected = voiceChoice == VoiceChoice.FEMALE,
                        enabled = femaleVoiceId != null,
                        onClick = { femaleVoiceId?.let { tts = tts.copy(voiceId = it) } },
                        modifier = Modifier.weight(1f)
                    )
                    VoiceChip(
                        label = "男声",
                        selected = voiceChoice == VoiceChoice.MALE,
                        enabled = maleVoiceId != null,
                        onClick = { maleVoiceId?.let { tts = tts.copy(voiceId = it) } },
                        modifier = Modifier.weight(1f)
                    )
                    VoiceChip(
                        label = "自定义",
                        selected = voiceChoice == VoiceChoice.CUSTOM,
                        enabled = true,
                        onClick = { advancedExpanded = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (femaleVoiceId == null && maleVoiceId == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "该服务商暂无内置音色映射；可展开下方「高级设置」填写自定义 Voice ID。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            // ── 高级设置 ──（Phase 06-FIX：自定义音色等进阶配置，默认收起）
            SectionCard(title = "高级设置", subtitle = "自定义音色等进阶配置") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { advancedExpanded = !advancedExpanded }
                        .padding(vertical = 2.dp)
                ) {
                    Text(
                        "自定义音色（Voice ID）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (advancedExpanded) "收起" else "展开",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                if (advancedExpanded) {
                    Spacer(Modifier.height(10.dp))
                    ConfigField(
                        label = "Voice ID（留空用服务商默认音色）",
                        value = tts.voiceId,
                        placeholder = if (openAiTts) "例如 alloy" else "例如 female-tianmei",
                        onChange = { tts = tts.copy(voiceId = it) }
                    )
                    if (femaleVoiceId != null || maleVoiceId != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            buildString {
                                append("内置音色：")
                                femaleVoiceId?.let { append("女声 $it") }
                                if (femaleVoiceId != null && maleVoiceId != null) append(" · ")
                                maleVoiceId?.let { append("男声 $it") }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 固定底部保存区：不随内容滚动，与首页动作条一致；
        // Phase 04-FIX：按钮高度 48dp + 文字不裁切（labelLarge 行高 20sp < 48dp），
        // 配合滚动区 weight(1f) 保证任何导航栏/键盘状态下完整可见。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Button(
                onClick = { onSave(translation, tts) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Text("保存设置")
            }
        }
    }
}

/** 分区卡片：发丝线描边圆角容器 + 标题/副标题。 */
@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/**
 * 单个配置字段：小标签 + 下划线输入框（替代 OutlinedTextField 的模板感）。
 * [masked] 为 true 时默认密码遮罩显示，尾部带「显示/隐藏」切换按钮。
 */
@Composable
private fun ConfigField(
    label: String,
    value: String,
    placeholder: String,
    onChange: (String) -> Unit,
    masked: Boolean = false
) {
    var revealed by remember { mutableStateOf(false) }
    val colorScheme = MaterialTheme.colorScheme
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = colorScheme.onSurface
                ),
                cursorBrush = SolidColor(colorScheme.primary),
                visualTransformation = if (masked && !revealed) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                decorationBox = { innerTextField ->
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            )
                        }
                        innerTextField()
                    }
                }
            )
            if (masked) {
                TextButton(onClick = { revealed = !revealed }) {
                    Text(
                        if (revealed) "隐藏" else "显示",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        // 发丝线（静态；光标颜色即焦点反馈）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colorScheme.outlineVariant)
        )
    }
}

/**
 * 服务商下拉（Phase 06-FIX）：沿用语言选择器的交互形态——
 * 发丝线描边圆角块，点按弹出 DropdownMenu。
 * 选中回调由调用方 applyPreset：自动填写 Base URL / 协议 / 模型，
 * 并清空 API Key（TTS 另清音色），防止跨服务商误用旧密钥。
 */
@Composable
private fun ServiceDropdown(
    label: String,
    options: List<ServicePreset>,
    selected: ServicePreset,
    onSelect: (ServicePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val colorScheme = MaterialTheme.colorScheme
    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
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
                    imageVector = Icons_DropdownChevron,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { preset ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = preset.label,
                            style = if (preset == selected) {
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
                        expanded = false
                        onSelect(preset)
                    }
                )
            }
        }
    }
}

/** 音色选项 chip（Phase 06-FIX）：小圆角按钮，选中态主色描边；不可用时降透明度。 */
@Composable
private fun VoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            colorScheme.primary.copy(alpha = 0.08f)
        } else {
            colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            when {
                selected -> colorScheme.primary
                enabled -> colorScheme.outlineVariant
                else -> colorScheme.outlineVariant.copy(alpha = 0.4f)
            }
        )
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                selected -> colorScheme.primary
                enabled -> colorScheme.onSurface
                else -> colorScheme.onSurface.copy(alpha = 0.38f)
            },
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp)
        )
    }
}

/** 音色区选项（Phase 06-FIX）：由已存 Voice ID 派生，决定哪个 chip 高亮。 */
private enum class VoiceChoice(val label: String) {
    FEMALE("女声"),
    MALE("男声"),
    CUSTOM("自定义")
}

/** 下拉箭头（手绘，与翻译页图标风格一致）。 */
private val Icons_DropdownChevron: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "DropdownChevron",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            // 向下折线：V 形，两条斜边 + 底部收口
            moveTo(6.7f, 9.3f)
            lineTo(8.1f, 7.9f)
            lineTo(12f, 11.8f)
            lineTo(15.9f, 7.9f)
            lineTo(17.3f, 9.3f)
            lineTo(12f, 14.6f)
            close()
        }
    }.build()
}

/**
 * 「测试连接」按钮：用当前（未保存的）输入直接发起一次真实请求，
 * 显示服务端返回结果；配置变化后结果自动清空。（逻辑与 Phase 03 一致）
 */
@Composable
private fun <C> ConnectionTestButton(
    config: C,
    onTest: suspend (C) -> ConnectionTestResult
) {
    var testing by remember(config) { mutableStateOf(false) }
    var result by remember(config) { mutableStateOf<ConnectionTestResult?>(null) }
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = {
                if (!testing) {
                    testing = true
                    scope.launch {
                        result = try {
                            onTest(config)
                        } catch (e: Exception) {
                            ConnectionTestResult.Failure("测试失败：${e.message}")
                        } finally {
                            testing = false
                        }
                    }
                }
            },
            enabled = !testing,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = colorScheme.primary
            ),
            border = BorderStroke(1.dp, colorScheme.outline)
        ) {
            if (testing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text("测试中…")
            } else {
                Text("测试连接")
            }
        }
        val r = result
        if (r != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = r.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (r is ConnectionTestResult.Success) {
                    colorScheme.primary
                } else {
                    colorScheme.error
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}