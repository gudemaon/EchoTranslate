# EchoTranslate V0.1.0 测试报告

- **版本**：0.1.0（versionCode 1）
- **报告时间**：2026-12-10 23:50（JST）
- **冻结基线**：Phase 06-FIX 完成态（人工验收 10/10 通过），功能与 UI 自本报告起冻结
- **构建环境**：JDK 21（`D:\az\jbr`）· Gradle 9.4.1 · AGP 9.2.1 · Kotlin 2.2.10 · Compose BOM 2026.02.01

## 1. 最终构建（V0.1.0 冻结构建）

| 项 | 值 |
|---|---|
| 命令 | `gradlew.bat clean assembleDebug testDebugUnitTest`（全新干净构建） |
| 结果 | **BUILD SUCCESSFUL in 16s**（43 个任务全部执行） |
| 产物 | `app/build/outputs/apk/debug/app-debug.apk` |
| 大小 | 12,069,117 字节（约 11.5 MiB） |
| 签名 | debug 签名（V0.1 未配置 release 签名密钥） |
| aapt 校验 | `package=com.example.echotranslate versionCode=1 versionName=0.1.0`，minSdk 26 / targetSdk 36 / compileSdk 36 |

## 2. 单元测试：23/23 通过（本次冻结构建实跑）

结果来源：`app/build/test-results/testDebugUnitTest/*.xml`（2026-12-10 23:47 JST 干净构建产物，failures=0 errors=0 skipped=0）。

| 测试类 | 断言数 | 结果 | 覆盖内容 |
|---|---|---|---|
| `ExampleUnitTest` | 1 | ✅ | 工程脚手架自检 |
| `MiniMaxLanguageBoostTest` | 4 | ✅ | `languageBoostFor`：ZH→Chinese / EN→English / JA→Japanese / null→auto |
| `ServicePresetTest` | 11 | ✅ | 服务商选项集、Base URL 归一化与反查、applyPreset 填默认值/清 API Key/清音色、custom 只清密钥、内置音色映射 |
| `SpeechErrorMessageTest` | 7 | ✅ | ASR 错误码→用户提示文案映射 |

instrumented 测试（`app/src/androidTest/`：`ExampleInstrumentedTest`、`SpeechRecognizerLifecycleTest`、`TtsPlaybackInstrumentedTest`）**不在本次冻结验证范围**；如需运行请使用保数据方式 `adb install -r -t` + `am instrument`（`connectedDebugAndroidTest` 会卸载应用与数据）。

## 3. 性能实测（真实数据，未伪造）

场景：短句「文本输入 → 翻译 → TTS 合成 → 播放」全链路，emulator-5554（1080×2400），设备预置 DeepSeek 翻译 + MiniMax `speech-2.8-turbo` TTS。计时语义：total = 发起翻译 → 开始播放；asr 仅语音输入有值（文本输入为 null，故下表无该列）。

| 轮次 | 链路 | LLM | TTS | 播放准备 | **总计** | 备注 |
|---|---|---|---|---|---|---|
| Phase 05-A #1 | 英→日 | 1863 ms | 1782 ms | 40 ms | **3705 ms** | 译文 17 字符，MP3 62,772 B |
| Phase 05-A #2 | 英→日 | 1732 ms | 1331 ms | 51 ms | **3118 ms** | 译文 12 字符，MP3 36,276 B |
| Phase 05-FIX | 中→日 | 2092 ms | 1733 ms | 55 ms | **3889 ms** | `language_boost=Japanese` 被服务端接受，MP3 63,924 B |

- **目标 2~5 s：三轮全部达标**（3.1~3.9 s）。
- DeepSeek `thinking:{type:disabled}` 参数被端点直接接受（无 400/422 回退日志），单请求 1.7~2.1 s 完成。
- 播放链路完整：MediaFocusControl 请求焦点 → 播放 → 自然结束释放焦点，无崩溃。
- 截图佐证：`docs/screenshots/result_timings.png`（耗时行「翻译 1.9s · 合成 1.8s · 播放准备 40ms · 总计 3.7s」）、`docs/screenshots/result_timings_zhja.png`（中→日，「翻译 2.1s · 合成 1.7s · 播放准备 55ms · 总计 3.9s」）。

## 4. 设备与交互实测（Phase 06-FIX，2026-12-10）

- **安装与数据保留**：真机 47294fcc（Redmi 23117RK66C / MIUI）与 emulator-5554（API 37）均 `adb install -r` Success，**未卸载**——用户配置 / API Key / 缓存 MP3 保留（实测旧配置 deepseek-v4-pro / api.minimaxi.com / speech-2.8-turbo 原样显示）。
- **真机**：启动无崩溃（logcat 无 AndroidRuntime E 级）；首页渲染正确（截图 `shots/phase06fix_home.png`，即 `docs/screenshots/home_device.png`）。
- **emulator 交互冒烟**：
  - 短按（<400 ms）→ 无会话残留、用法提示 Snackbar 出现 = 误触过滤生效；迟到的识别回调被 `cancelledByUser` 守卫吞掉；
  - 长按（1200 ms）→ 识别会话启动；识别服务断连时显示「识别失败：识别服务连接中断，请重试」并回到 Idle；
  - 设置页：服务商下拉 ×2 在位（TTS 无 DeepSeek 项）；音色芯片 女声/男声/自定义；点「男声」→ 高级设置 Voice ID 填 `male-qn-qingse`（芯片→状态接线正确）；TTS 切 OpenAI → Base URL/Model 自动切换、voiceId 清空；未保存改动 + force-stop 重启后已存配置完好。
- **深浅色主题**：`cmd uimode night yes|no` 实时切换两屏正常、配置不丢（Phase 04-FIX 验证，UI 此后未变）。

## 5. 未覆盖项（如实列出，V0.2 待补）

1. **ASR 全链路**（说话→识别→翻译→朗读）未端到端实测：emulator 无识别服务且无法注入麦克风音频；真机 MIUI 门控 shell 输入注入（`INJECT_EVENTS`，开发者选项「USB 调试（安全设置）」），需用户手动开启后复验。代码路径（长按状态机、看门狗、计时结算）已就绪并有单测覆盖纯函数部分。
2. **TTS 实际发音语言**（日语汉字是否按日语朗读）需人工听觉确认——请求参数已确认正确送达且服务端接受。
3. **OpenAI 兼容 TTS 协议**路径未真机实测一次。
4. **语言切换取消在途翻译任务**路径未实测（需真人在翻译进行中切语言；代码路径为 cancel + `CancellationException` 重抛）。

## 6. 结论

**V0.1.0 冻结构建通过**：干净构建成功、单测 23/23、性能达标（3.1~3.9 s）、真机/模拟器安装与交互冒烟通过。已知缺口集中于 ASR 真机音频链路与人工听感确认，均不阻塞交付。
