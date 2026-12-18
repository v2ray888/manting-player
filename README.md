# 慢听 ManTing

现代简约风格的 Android 本地 / 在线音乐播放器。纯 Kotlin + Jetpack Compose + Media3 (ExoPlayer)，
内置**自研纯 Kotlin DSP 音效链**（26 款一键音效、10 段参量均衡器、11 项进阶参数），
支持洛雪音乐（LX Music）脚本规范的 `.js` 自定义音源、JSON 模板音源、M3U/PLS 播放列表与音频直链。

- 包名：`com.manting.player`
- 当前版本：**1.10.6**
- 最低系统：Android 8.0（API 26），目标 API 35
- 安装包为 debug 签名，可直接侧载

---

## 一、功能总览

| 模块 | 说明 |
| --- | --- |
| 音乐库 | 读取本机 MediaStore 音频（mp3 / flac / m4a / wav / ogg 等）；全部 / 收藏 / 最近播放三个视图；最近播放带相对时间；入口卡片显示收藏与最近首数 |
| 我的歌单 | 自建歌单：新建、重命名、删除、加歌、移除单曲、播放全部 / 随机播放；歌曲「更多」菜单里可直接加入或当场新建歌单 |
| 搜索 | 在线优先：按关键词向当前音源搜索；也可切本地按曲名 / 歌手 / 专辑过滤；风格频道把关键词交给搜索页 |
| 音效 | 26 款一键音效（精选 8 / 风格 9 / 车机 9）+ 10 段竖滑均衡器 + 11 项进阶参数；实时显示 DSP 运行状态 |
| 音源 | 多种导入方式：JSON / JS 文件、粘贴 JSON、远程 JSON 链接、JS 音源链接、粘贴 JS 脚本、M3U/PLS/JSON 播放列表、音频直链、恢复示例；支持 128k / 320k / flac 音质切换与单源启停 |
| 正在播放 | 模糊封面氛围背景、封面 / 歌词切换、进度拖动、随机 / 上一首 / 播放暂停 / 下一首 / 循环、收藏、快捷音效弹层、播放队列弹层 |
| 歌词 | 逐级回退：内置歌词 → 本地同名 `.lrc` → 当前音源（JS / JSON）→ LRCLIB 在线歌词库 → 手动粘贴；逐行高亮、点击行跳转、自动滚动、±0.5s 对齐微调、本地缓存 |
| 手势 | 播放页整页左右滑切歌、下滑收起；主页左右滑切换四个页签；歌单页右滑返回 |
| 后台播放 | Media3 `MediaSessionService` 前台服务，通知栏 / 锁屏 / 蓝牙按键控制；音频焦点与耳机拔出暂停；队列与进度持久化 |
| 设置 | 主题三选一（跟随系统 / 深色 / 浅色）、重新扫描、重置音效、关于与开源致谢 |

设计语言：深色底 `#0B0C0F` + 青柠强调色 `#C8F560`，Material 3 圆角卡片、底部 4 Tab + 悬浮迷你播放器。

---

## 二、音效系统

### 1. 信号链

```
PCM → 10 段参量 EQ（双向 Biquad）→ 低频搁架 + 谐波激励 → 中高频临场提升
    → 立体声宽度 / 对侧延时串音（M/S）→ Freeverb 立体声混响
    → 三段压缩 + 自动补偿增益 → 软饱和（warmth）→ 软限幅 → 输出增益
```

全部在 `BaseAudioProcessor` 里逐帧处理，接入 Media3 的 `AudioProcessorChain`；
`DefaultAudioSink` 开启 float 输出，兼容 8 / 16 / 24 / 32 bit 与 float、单声道扩宽、多声道下混。

### 2. 预设分组

- **精选**：智能音效、汽水空间、汽水·深度、360环绕、超重低音、清澈人声、3D音效、HiFi现场
- **风格**：动感电音、摇滚现场、老霸道（标准 / 厚重 / 温暖）、复古唱片、民谣、影院、夜间
- **车机**：法拉利、劳斯莱斯、兰博基尼、保时捷、奔驰、迈巴赫、宾利、宝马M、特斯拉

「汽水空间」与「汽水·深度」是一组实验：挖掉 250–500Hz 的浑浊、柔化 4k–8k 的刺、
把乐器推向两侧、人声交给混响尾巴，模拟流媒体平台「模拟全景声」的听感。
深度版进一步加深中频凹陷与混响，代价是几乎听不清词。

### 3. 系统级兜底

个别在线音源（尤其是 JS 直链流）会绕过 `AudioProcessorChain`，自研链拿不到音频块。
`dsp/SystemFx.kt` 用系统 `AudioEffect`（Equalizer / BassBoost / Virtualizer / PresetReverb /
LoudnessEnhancer）挂在 `audioSessionId` 上做输出端兜底：心跳每秒判定，自研链 3 秒拿不到音频块即开启，
恢复后自动关闭，避免双重处理。

---

## 三、在线音源

- **JS 自定义源**：兼容洛雪音乐脚本规范的 `musicUrl` / `lyric` / `pic` 等动作，在 QuickJS 中执行
- **JSON 模板**：用 `url` + JsonPath 描述搜索 / 播放 / 歌词接口，不必写代码
- **播放列表**：M3U / PLS / JSON 链接导入
- **音频直链**：单曲地址直接加入队列

本仓库**不内置任何音源脚本或第三方平台地址**。内置音源通过 `local.properties` 注入
（`pinned.js.url` / `pinned.js.name`），该文件已在 `.gitignore` 中，未配置时不显示任何内置音源。

---

## 四、工程结构

```
app/src/main/java/com/manting/player/
├── data/       Track / Playlist / Store / LibraryRepository / Lrc / LrcRemote / ArtworkLoader
├── dsp/        DspEngine / Biquad / FreeverbStereo / EffectParams / Presets / SystemFx
├── js/         LxRuntime（QuickJS）/ LxModels
├── online/     SourceEngine / LxSearch / OnlineSource / JsonPath
├── player/     PlaybackService / DspAudioProcessor / DspController / DspStats
└── ui/         AppRoot / MainViewModel
    ├── components/  Common（TrackRow 等）/ Swipe（整页手势）
    └── screens/     Library / Playlist / Search / Effects / Sources / Player / Chart / Settings
```

---

## 五、构建与测试

需要 JDK 17 与 Android SDK 35。

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

单元测试 113 项，覆盖 LRC 解析、Biquad 频响、DSP 引擎音频特性、音效参数约束、
音源引擎与 JSON 路径、DSP 处理器格式兼容等。产物在 `app/build/outputs/apk/debug/`。

---

## 六、已知限制

- 播放页音效依赖 Media3 的 `AudioProcessorChain`，个别音源流的处理路径不完全可控，因此有系统级兜底
- 在线音源的可用性取决于脚本 / 接口本身，仓库不附带任何音源
- 音效听感以真机为准，仓库内参数是迭代过程中的一版快照

## 七、致谢

Jetpack Compose · Media3 · QuickJS-Android · Freeverb（Jezar at Dreampoint 的经典算法）。

本项目仅用于个人学习与自用，仓库内不含任何音乐内容。