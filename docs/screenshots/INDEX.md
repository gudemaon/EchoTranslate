# 截图索引（V0.1.0 交付集）

本目录为 V0.1.0 交付截图整理集；原始文件与过程取证转储（uiautomator dump 等）保留在 `shots/`（`PROJECT_CONTEXT.md` 引用的历史路径不变）。

| 交付文件 | 原始文件（shots/） | 拍摄时间 | 内容 |
|---|---|---|---|
| `home_device.png` | `phase06fix_home.png` | 2026-12-10 23:32 | **真机 47294fcc 首页（当前 UI）**：长按麦克风页脚、空态卡、麦克风钮 |
| `home_light.png` | `home_light.png` | 2026-12-10 17:14 | 模拟器首页·浅色（04-FIX 态；页脚文案后于 06-FIX 改为长按描述） |
| `home_dark.png` | `home_dark.png` | 2026-12-10 17:16 | 模拟器首页·深色 |
| `settings_light.png` | `settings_light.png` | 2026-12-10 17:15 | 设置页·浅色（04-FIX 态；06-FIX 新增服务商下拉/音色区，见下行） |
| `settings_dark.png` | `settings_dark.png` | 2026-12-10 17:16 | 设置页·深色 |
| `settings_keyboard_dark.png` | `settings_kbd_dark.png` | 2026-12-10 17:16 | 设置页键盘弹开态：保存按钮不裁切（adjustResize 验证） |
| `settings_voice_advanced.png` | `phase06fix_emu_voice.png` | 2026-12-10 23:40 | **设置页当前态**：服务商下拉、音色芯片（女声/男声/自定义）、高级设置 Voice ID |
| `result_timings.png` | `phase05a_result.png` | 2026-12-10 17:43 | 译文卡+耗时行「翻译 1.9s · 合成 1.8s · 播放准备 40ms · 总计 3.7s」 |
| `result_timings_zhja.png` | `phase05fix_result.png` | 2026-12-10 18:01 | 中→日链路：译文「こんにちは、…」+耗时行「总计 3.9s」 |

过程取证（不在交付集内）：`shots/phase06fix_emu_*.xml`（uiautomator dump，Phase 06-FIX 交互冒烟证据）、`shots/p06_*.png`、`shots/phase06_initial.png`、`shots/settings_light2.png`（04-FIX 前旧中间态，保存按钮裁切证据）。
