# EchoTranslate 回声翻译

**版本 0.1.0（V0.1 冻结版）** · Android · Kotlin + Jetpack Compose

一款日系极简风格的**语音/文本翻译**应用：按住麦克风说一句话（或直接输入文本），自动识别 → 翻译（中 / 英 / 日）→ 合成语音 → 自动朗读译文。自带 API Key 设计：翻译与语音合成服务商可任选（DeepSeek / OpenAI / 硅基流动 / MiniMax / 自定义），密钥经 **Android Keystore 加密**仅存本机。

![首页（真机）](docs/screenshots/home_device.png) ![设置：音色与高级设置](docs/screenshots/settings_voice_advanced.png)

## 功能

- **语音输入**：长按麦克风说话，松开自动翻译并朗读；短按（<400 ms）视为误触并提示用法；识别中有 6 s 看门狗防 UI 卡死；识别语言跟随源语言。
- **文本输入**：原文卡片直接输入，点「翻译」或回车触发。
- **翻译**：中 / 英 / 日三语互译，源/目标语言一键交换；译文卡片带复制、重播按钮。
- **语音朗读**：翻译完成自动播放译文；支持重播；女声/男声内置音色芯片，高级设置可自定义 Voice ID。
- **耗时透明**：译文下方实时显示「识别 / 翻译 / 合成 / 播放准备 / 总计」耗时行。
- **设置**：翻译与 TTS 各一个服务商下拉（选中自动填 Base URL / 协议 / 模型；切换服务商清空 API Key 防误用）；连接测试按钮；深浅色双主题实时跟随系统。
- **安全**：API Key 仅进 Authorization 请求头、不落日志；本地存储走 AES-256-GCM（密钥在 Android Keystore 硬件层）。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 / UI | Kotlin 2.2.10 · Jetpack Compose（BOM 2026.02.01）· Material 3 |
| 构建 | Gradle 9.4.1 · AGP 9.2.1 · JDK 21 |
| 平台 | minSdk 26（Android 8.0）· targetSdk 36 · compileSdk 36 |
| 网络 | `HttpURLConnection`（连接池复用，无第三方网络库）· kotlinx-coroutines |
| 语音 | Android `SpeechRecognizer`（系统 ASR）· `MediaPlayer`（译文播放） |
| 存储 | SharedPreferences + `KeyCipher`（AndroidKeyStore AES-256-GCM） |
| 翻译后端 | OpenAI 兼容 Chat Completions（DeepSeek / OpenAI / 硅基流动 / 自定义） |
| TTS 后端 | MiniMax 原生协议 + OpenAI 兼容 `/audio/speech`（MiniMax / OpenAI / 硅基流动 / 自定义） |

无第三方运行时依赖（仅 androidx 官方库），APK 约 11.5 MiB。

## 架构

单 Activity + Compose 多屏幕，单向数据流：UI 状态集中在 `TranslateUiState`，回调在 `MainActivity` 统一接线。

```
ui/translate/TranslateScreen.kt      Compose 首页（语言选择/原文卡/译文卡/长按麦克风）
ui/settings/SettingsScreen.kt        设置页（服务商下拉/字段/音色/连接测试）
ui/theme/{Color,Type,Theme}.kt       和纸·抹茶·墨 双主题配色与字阶
audio/SpeechRecognizerHelper.kt      系统 ASR 封装（start/stop/cancel + 迟到回调守卫）
audio/TtsPlayer.kt                   MediaPlayer 播放 + 音频焦点
remote/HttpJson.kt                   JSON over HTTP 底座（连接复用）
remote/DeepSeekClient.kt             翻译客户端（thinking 关闭 + 400/422 回退 + max_tokens 控制）
remote/MiniMaxTtsClient.kt           TTS 客户端（language_boost 按目标语言映射）
data/SettingsStore.kt                配置持久化（SharedPreferences）
data/KeyCipher.kt                    API Key 加解密（AndroidKeyStore AES-256-GCM）
data/ServicePreset.kt                服务商预设（URL 反查为唯一事实源，applyPreset 清密钥）
data/VoiceCatalog.kt                 内置音色映射（MiniMax/OpenAI 女声/男声 Voice ID）
MainActivity.kt                      权限/生命周期/长按状态机/计时/任务取消接线
```

数据流：`麦克风/文本 → SpeechRecognizerHelper → MainActivity.runTranslate → DeepSeekClient(翻译) → MiniMaxTtsClient(合成, MP3 写盘在 IO 线程) → TtsPlayer(自动播放)`，全程 `SystemClock.elapsedRealtime()` 计时并回显 UI。

## 运行方法

### 构建

要求：JDK 21、Android SDK（Platform 36 + Build-Tools，`local.properties` 指向 SDK）。

```powershell
$env:JAVA_HOME='D:\az\jbr'   # 任一 JDK 21
cd E:\EchoTranslate
.\gradlew.bat assembleDebug            # 产出 app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat testDebugUnitTest        # 单元测试（23/23）
```

### 安装与首启

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk   # -r 覆盖安装，保留已有配置
```

1. 首启授予**麦克风**权限（运行时动态申请）。
2. 右上角进入设置：填翻译服务商（如 DeepSeek：Base URL `https://api.deepseek.com/v1`、模型 `deepseek-chat`、API Key）与 TTS 服务商（如 MiniMax），可点「测试」验证连接，保存。
3. 回到首页：**长按麦克风**说话，松开即自动翻译并朗读；或输入文本点「翻译」。

> 说明：V0.1 为 debug 签名内部交付版；`usesCleartextTraffic=true` 是为兼容本机/局域网无鉴权服务而设，公网服务商均走 HTTPS。

## 测试

- 单元测试 **23/23 通过**（V0.1.0 冻结构建实跑，干净构建 BUILD SUCCESSFUL）。
- 短句全链路实测 **3.1~3.9 s**（目标 2~5 s 达标，真实数据）；真机/模拟器安装、交互冒烟、深浅色主题均通过。
- 完整数据、设备记录与未覆盖项见 **[TEST_REPORT.md](TEST_REPORT.md)**；截图见 [docs/screenshots/](docs/screenshots/)（含索引 [INDEX.md](docs/screenshots/INDEX.md)）。

## 安全与隐私

- API Key 只进请求 Authorization 头，不写入 URL/请求体/日志；落盘经 AndroidKeyStore AES-256-GCM 加密。
- 仓库不含任何密钥、签名文件与私有配置（`.gitignore` 已覆盖 `local.properties`、构建产物、日志、转储与 `*.jks/*.keystore/*.pem` 等）。
- 权限仅 `INTERNET` + `RECORD_AUDIO`（后者运行时申请）；无定位、无读取存储、无后台服务。

## 版本状态

**V0.1.0 已冻结**（2026-12-10）：功能与 UI 以 Phase 06-FIX 人工验收 10/10 通过态为基线，本轮之后不再变更。已知缺口（ASR 真机音频链路实测、TTS 发音人工听感确认、OpenAI 兼容 TTS 真机验证）如实记录于 [TEST_REPORT.md](TEST_REPORT.md) 第 5 节，留待 V0.2。
