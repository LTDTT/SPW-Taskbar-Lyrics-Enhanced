<div align="center">

# 任务栏歌词 · 增强版

![任务栏歌词 · 增强版](docs/assets/banner.png)

**把 Salt Player 的歌词显示到 Windows 任务栏上——逐字歌词、实时音频频谱、Apple Music 式动效。**

[![Release](https://img.shields.io/github/v/release/LTDTT/SPW-Taskbar-Lyrics-Enhanced?include_prereleases&label=Release)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![CI](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml/badge.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml)
![JDK](https://img.shields.io/badge/JDK-25%2B-orange)
![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

语言：**简体中文** · [English](docs/i18n/README.en.md) · [繁體中文](docs/i18n/README.zh-TW.md) · [日本語](docs/i18n/README.ja.md)

[简介](#-简介) · [更新摘要](#-v1258最终版更新摘要) · [功能](#-功能亮点) · [安装](#-安装与使用) · [配置](#-配置体系) · [架构](#-架构) · [开发](#-开发与构建) · [排查](#-故障排查) · [维护](#-维护与归档) · [FAQ](#-常见问题)

</div>

---

> [!IMPORTANT]
> **最终版 / 停止维护**
>
> **v1.25.8 是本项目计划内的最后一个版本。** 功能已相对完善，513 项测试全部通过；
> 项目**停止后续维护**——不再跟进 Salt Player / Workshop API 更新，也不再新增功能。
> 源码、历史 Release 与文档保持可获取；下文「维护与归档」说明了兼容性边界与自行构建方式。

---

## 📌 简介

本插件是一个 [Salt Player for Windows](https://saltplayer.com) 的**创意工坊模组（Spmod）**，
把正在播放的歌曲歌词渲染到 Windows 任务栏的空闲区域（开始按钮与系统托盘之间）。

设计目标：**看得清、动得美、零打扰**——逐字歌词精确到字，音频频谱跟着真实声音律动，
全部样式可调，全程本地运行、零网络请求。

| 维度 | 说明 |
|---|---|
| 歌词渲染 | 逐字时间戳、AMLL 式长音强调、已唱/未唱双色、双行（翻译/下一句）、日语风味罗马音 |
| 音频可视化 | WASAPI 回环采集 + 2048 点 FFT；1~9 根柱；峰值帽 / 辉光 / 渐变独立开关；四种样式 |
| 取色 | 封面莫奈 / 渐变莫奈；黑白与灰度封面自动使用**单色莫奈** |
| 多语言 | 中日英使用内置 MiSans VF；韩文 / 西里尔 / 泰文等**按行回退**系统字体 |
| 交互 | 点击封面 / 歌词 / 频谱控制播放；左右拖 / 上下拖切歌；四种切歌动画样式 |
| 多屏 | 副屏任务栏独立显示（beta），热插拔自适应 |
| 配置 | 13 组 / 68 项设置 / 105 个控件；配置版本迁移、主题预设、导入导出 |
| 隐私 | 完全本地，零网络请求（见[安全与权限](#-安全与权限)） |

---

## 🆕 v1.25.8（最终版）更新摘要

| 类别 | 内容 |
|---|---|
| 多语言 | 韩文 / 西里尔 / 泰文等歌词**按行回退**系统字体显示；中日英仍用内置 MiSans VF |
| 取色 | 黑白 / 灰度封面改用**单色莫奈**（按封面亮度派生中性灰阶），不再残留上一首颜色 |
| 架构 | 渲染器拆分为 `FrameLoop` / `WindowHost` / `FrameClock` 与一组纯函数策略，行为不变 |
| 质量 | 像素级视觉回归（12 张基线）进 CI；测试 466 → 513 全绿 |
| 修复 | 开启「风味日语罗马音」后主行被误判为放不下而出现「…」；无字级单元的整行罗马音未计入左侧块宽 |
| 修复（1.25.2） | 逐字罗马音改以主行实际左缘为锚点：居中 / 右对齐与换句过渡时不再与歌词错位 |
| 修复（1.25.3） | 换句过渡时旧行被套进当前行的列宽重新居中 / 右对齐，出现整体缩进；改为每行按自身宽度规划 |
| 修复（1.25.4） | 一行里出现 MiSans 缺字形的 `・` / `〜` / 半角假名时整行日语回退到系统字体；改为显示层等价规范化（`・`→`•`、`〜`→`～`、半角假名→全角） |
| 修复（1.25.5） | 开启风味罗马音且有译文时，文本对齐只作用于译文、原歌词不动；改为整组（罗马音 / 原文 / 译文）一起按对齐方式对齐 |
| 修复（1.25.6） | 回退字体缓存按脚本块复用，♪ 与 emoji 等不同缺字可能共用错误字体；自定义字体不再做显示层规范化 |
| 修复（1.25.7） | 逐字扫描不再每帧重启 60ms 追赶（省 ~43ms）；截断行平滑 70ms→20ms；新增「换句动画」档位与「逐字提前量」 |
| 优化（1.25.8） | 逐字扫描改为「低通 + 速度前馈」平滑：保持零延迟的同时让速度变化有柔和过渡 |
| 状态 | **最终版，停止后续维护** |

**513 项测试**全部通过（含像素基线、配置契约、文档一致性）。

> 完整逐版记录见 [CHANGELOG.md](docs/CHANGELOG.md)，本版发行说明见 [docs/release/1.25.8.md](docs/release/1.25.8.md)。

---

## ✨ 功能亮点

### 📖 逐字歌词

- **逐字时间戳渲染**：解析 Enhanced LRC / TTML / YRC / QQ 逐字扩展 / LRC 逐字，字级高亮零漂移；
- **长音强调（AMLL 式）**：长音字微放大 + 辉光 + 提亮，同高绘制、严丝合缝裁剪，零重影；
- **双行显示**：翻译 / 下一句 / 自动 / 不显示；开启「风味日语罗马音」后固定三排；
- **扫描动效**：已唱部分轻微上浮；背景胶囊随歌词长短平滑伸缩；
- **四级歌词来源**：手动指定文件 → 内嵌标签（FLAC / MP3 / MP4 等）→ 同目录 `.lrc` → 播放器逐行回调，
  自动兜底；可在「歌词来源」里调整优先级；兼容 GBK；
- **双语模糊对齐**：译文行数与原文不同（只翻副歌、一句拆两句）时按最近时间戳配对。

### 📊 实时音频频谱

- **真实频谱**：WASAPI 回环采集 + 2048 点 Hann 窗 FFT（Parseval 归一化），40Hz–16kHz 九段对数频段；
- **电平映射**：不对称 AGC（跟强音 250ms / 跟弱音 4s）+ 软肩压缩——瞬态有冲劲、稳态不顶满；
- **显示弹道**：起 28/s、落 9/s 的不对称指数平滑；峰值帽按重力回落；
- **进程级回环**（Windows 11）：只采集播放器的声音，通知音、网页视频不会搅动频谱；
- **三级降级**：进程级回环 → 全局回环 → 模拟律动，永不黑屏；
- **四种样式**：经典柱状 / 胶囊 / 圆点 / 波形，柱数与柱宽可调。

### 🎨 取色与动效

- **封面取色**：歌词、边框、频谱颜色随封面派生（封面莫奈）；支持多档渐变（渐变莫奈）；
- **单色莫奈**：纯黑 / 纯白 / 灰度封面按平均亮度派生中性灰阶，黑白封面也有层次，
  且不会沿用上一首的彩色；
- **配色模式**：跟随主题 / 亮色 / 暗色 / 自定义 / 封面莫奈 / 渐变莫奈；
- **动画**：入场 / 出场 / 换句 / 切歌均有过渡；切歌可选**推屏 / 淡入淡出 / 缩放**，
  垂直手势固定使用上推动画。

### 🖱️ 点击与手势

- **点击**：封面 / 歌词 / 频谱三块区域分别配置为「暂停继续 / 上一首 / 下一首」，默认不响应；
  未配置时窗口保持点击穿透，空白处不挡任务栏；
- **左右拖动**：右滑上一首、左滑下一首（方向与动作可配），触发后先甩动反馈再推屏；
- **上下拖动**：上滑下一首、下滑上一首，固定上推动画，触发距离更短；
- **互斥保护**：手势开启时不会误判为点击；拖动过程中指针移出矮窗口仍能完成手势。

### 🖥️ 多屏支持（beta）

- 外接显示器任务栏同样显示歌词，开关、位置、微调独立设置并持久化；
- 热插拔自动识别，跟随播放器所在屏。

### 🔤 内置 MiSans VF 与多语言

- **默认字体**：内置 MiSans VF（可变字体，嵌入式使用、未修改），排版参数按它调校；
- **缺字回退**：内置字体不含韩文 / 西里尔 / 泰文等字形时，按行回退到能显示该脚本的系统字体
  （优先 Malgun Gothic / Noto 系列，再扫描系统字体目录），结果按文本与脚本缓存；
- **自定义字体**：设置里输入任意系统字体名即可替换，但自定义字体不保证观感一致；
- 字体许可与声明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

### ⚡ 性能与无障碍

- **动画帧率**：自动跟随屏幕刷新率 / 30 / 60 / 120 fps；
- **低性能模式**：帧率封顶 30、关闭装饰动效（文字与排版不变）；
- **减少动效**：跟随 Windows「显示动画」设置，关掉即瞬切；
- **动画统一 vblank 对齐**：换句滚动、淡入淡出、切歌推屏统一等 DWM 合成拍再绘制；
- **脏矩形重绘**：稳定帧只重画逐字扫描 / 频谱所在区域，背景与封面保留上一帧像素；
- **静止帧跳过 / 空闲零绘制**：画面没变且无动画时整帧跳过，完全不可见时不再重绘推帧；
- **诊断**：设置 → 工具与备份 →「复制诊断信息」，包含帧耗时、歌词来源、字体回退、拦截计数等。

---

## 📦 安装与使用

### 方式一：Steam 创意工坊（推荐）

1. 订阅 [任务栏歌词 · 增强版](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315)；
2. 启动 Salt Player → **创意工坊 → 模组管理** → 启用「任务栏歌词 · 增强版」。

### 方式二：手动导入

1. 从 [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) 下载
   `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod`；
2. Salt Player → 设置 → 创意工坊 → 模组管理 → **导入模组** → 选择 `.spmod` → 启用。

> ⚠️ 首次启用需重启 Salt Player，并授予「曲库读取」权限（读取封面与内嵌歌词）。
> 不要同时启用 Steam 订阅版与本地导入版，会来源冲突。

### 基本使用

1. 播放任意歌曲，歌词出现在任务栏；
2. 设置入口：**设置 → 创意工坊 → 任务栏歌词 · 增强版**（支持关键词搜索）；
3. 切歌、暂停、拖动进度即时响应，封面随歌曲更新；
4. 在歌词上左右 / 上下拖动可切歌；设置里可开启点击控制。

---

## ⚙️ 配置体系

### 分组与配置文件

| 组 | 配置文件 | 内容 |
|---|---|---|
| 通用与位置 | `general.json` | 语言 / 显示位置 / 无播放隐藏 / 无歌词提示 / 水平·垂直微调 |
| 窗口与布局 | `display.json` | 宽度占比 / 固定宽度 / 整体缩放 / 第二行模式 |
| 字体与文字 | `typography.json` | 字体 / 字号 / 加粗 / 笔画补偿 / 对齐 / 逐字扫描 / 歌词偏移 / 罗马音 |
| 背景与颜色 | `appearance.json` | 背景开关 / 透明度 / 尺寸 / 圆角 / 边框 / 配色模式 / 文字阴影 |
| 文字颜色与阴影 | `appearance.json` | 自定义颜色、阴影参数 |
| 封面 | `cover.json` | 开关 / 位置 / 大小 / 间距 / 圆角 |
| 可视化与频谱 | `viz.json` | 开关 / 实时音频 / 位置 / 样式 / 柱宽 / 柱数 / 灵敏度 / 大小 / 配色 / 辉光 / 峰值帽 |
| 歌词来源 | `general.json` | 内嵌 / 同名 lrc / 手动文件 |
| 字幕与时间 | `typography.json` | 逐字扫描 / 节奏自适应 / 偏移 / 罗马音 / 译文间距 |
| 动画与性能 | `display.json` | 动画帧率 / 低性能模式 |
| 点击与手势 | `general.json` | 点击开关 / 三个区域动作 / 左右·上下滑动动作 / 触发距离 / 切歌动画样式 |
| 副屏任务栏 | `secondary.json` | 开关 / 位置 / 微调 |
| 工具与备份 | `tools.json` | 重启 / 状态 / 复制诊断 / 复制歌词 / 搜索设置 / 主题预设 / 导出导入 / 重置 |

> 多个分组可以共用同一个配置文件（如「通用」与「歌词来源」都在 `general.json`），
> 分组只影响设置页排布，不影响存储。

### 配置迁移与健壮性

- **版本号**：配置文件内带隐藏键 `general.configVersion`；插件升级后按版本决定迁移与清理；
- **旧键清理**：只清理已知分组里已移除功能的键，保留宿主或未来版本写入的其它数据；
- **改名映射**：`ConfigMigration.RENAMED_KEYS` 支持把旧键值搬到新键，搬迁后再执行清理，避免改名丢设置；
- **原子写入**：清理时先写临时文件再原子替换，避免宿主读到半截 JSON；
- **降级保护**：安装回旧版本时不会删除新版本写入的键；
- **主题预设**：布局 / 字体 / 背景 / 封面 / 频谱可保存为命名主题，支持导入导出；
- **整份备份**：全部设置可导出为 `key=value` 文本，导入时按默认值类型转换并夹紧数值范围。

### 重点配置项

| 配置键 | 说明 | 默认 |
|---|---|---|
| `general.anchor` | 显示位置：`left` / `center` / `right` | center |
| `general.autoHideWhenNoPlayback` | 无播放时隐藏窗口 | 开 |
| `display.widthPercent` | 窗口占任务栏空闲区的宽度百分比 | 100 |
| `display.secondLine` | 第二行：`none` / `next` / `translation` / `auto` | auto |
| `display.frameRate` | 动画帧率：auto / 30 / 60 / 120 | auto |
| `typography.fontSize` | 字号（96 DPI 基准的逻辑像素） | 14 |
| `typography.wordScanning` | 逐字扫描动画 | 开 |
| `appearance.foregroundMode` | 配色：system / light / dark / custom / monet / monet-gradient | system |
| `cover.size` | 封面大小（背景高度百分比） | 80 |
| `viz.style` | 频谱样式：bars / pills / dots / wave | bars |
| `general.swipeAnimation` | 左右滑切歌动画：slide / fade / zoom | slide |
| `display.lineChangeAnimation` | 换句动画：normal / quick / off | normal |
| `typography.wordLeadMs` | 逐字提前量（毫秒，正=提前亮） | 0 |

> 完整 **68 项设置**（13 组 / 105 个控件）见设置界面；用「设置搜索」可关键词直达。

---

## 🏗️ 架构

### 组件职责

| 组件 | 职责 |
|---|---|
| `TaskbarLyricsPlugin` | 插件入口：配置加载与迁移 → 字体预加载 → `PluginRuntime.attach` |
| `PluginRuntime` | 生命周期、各屏渲染器管理、配置快照与轮询、诊断出口 |
| `LyricsStore` | 播放状态与位置时钟、歌词解析结果、换曲状态机、歌单/封面缓存协调 |
| `FrameLoop` | 每屏帧循环：构建帧、换句过渡、推屏编排、显隐、帧节拍、状态文本 |
| `WindowHost` | 窗口生命周期：任务栏扫描与认领、几何计算、建窗/重建/拆除、推帧、消息泵 |
| `FrameClock` | 帧等待、歌词事件提前唤醒、停止广播、最后 1ms 自旋收尾 |
| `LyricsPainter` | Java2D 绘制：布局、掩膜缓存、扫描/长音、脏区绘制、命中区域、字体回退 |
| `PushPolicy` / `PushRenderer` | 推屏状态机（纯函数 + 测试）与动画合成（快照/甩动/四种样式） |
| `ClickWatcher` / `GestureActionResolver` | 指针轮询、全屏与窗口守卫、手势识别；手势 → 动作映射 |
| `DirtyRegion` / `RepaintPolicy` / `AnimationPolicy` / `FramePacing` / `VisibilityPolicy` | 帧循环决策（纯函数，均有测试） |
| `config` | 配置读写、版本迁移、改名映射、备份、主题预设、极简 JSON |
| `ui` | 设置搜索窗、主题预设窗（Swing 自建窗口，宿主设置页无法插入自定义控件） |
| `Win32` / `TaskbarLayerWindow` | JNA 封装；`WS_EX_LAYERED` 分层窗口 + `UpdateLayeredWindow` 推帧 |

### 一帧的数据流

```
宿主回调 ──► LyricsStore（播放/位置/歌词/封面）
                 │ contentSnapshot()
                 ▼
FrameLoop.buildFrame ──► LyricsFrame + key
                 │
                 ├─ advance()：是否起换句过渡（LineTransition）
                 ├─ PushPolicy：推屏状态机（IDLE → NUDGE → PUSH）
                 ├─ PushRenderer：合成动画帧（快照 + 甩动 + 样式）
                 └─ LyricsPainter：绘制（稳定帧可走脏区）
                 ▼
WindowHost.pushFrame ──► TaskbarLayerWindow.UpdateLayeredWindow
```

### 线程模型

- **每屏一条渲染线程**：所有 Win32 调用都在创建窗口的线程上执行（消息泵 + 推帧）；
- **点击监听线程**：每屏一条，10ms/20ms 轮询鼠标，向渲染线程投递推屏请求（volatile 顺序写入）；
- **配置轮询**：宿主变更通知即时生效；无通知时按 250ms（可见）/ 2s（完全不可见）兜底重读；
- **频谱采集**：独立小助手进程，随插件启停，宿主退出或管道关闭自动收尾；
- **歌词解析**：独立线程池，解析结果通过不可变快照发布给渲染线程。

### 推屏动画状态机

```
IDLE ──(手势请求)──► NUDGE（甩动反馈，等新歌）
                        │ nudgeStep
                        ├─ 新歌到达且甩动结束 ──► PUSH（420ms，冻结新歌首帧）
                        └─ 超时 / 歌曲未变 / 画面淡出 ──► IDLE
PUSH ──(进度 1.0)──► IDLE（记录停留歌曲，供排队推屏衔接）
```

- 推屏忙时请求不丢弃：动画结束后从"画布上停留的歌曲"继续推下一段；
- 开始推屏只释放甩动临时图，**旧页面快照保留**用于合成（重构期曾因此回归一次，已加测试）；
- 稳定帧才走脏区重绘；过渡帧与过渡结束后的第一帧整帧重绘，避免残留。

### 字体与取色管线

```
MiSans VF（内置） ──可显示?──► 直接绘制
        │否
        ▼
按行选择系统字体：AWT allFonts → 字体目录文件扫描（AWT 看不到的 GDI 字体）
        │  按文本 / 脚本块 LRU 缓存（含负结果）
        ▼
LyricsPainter 用该行字体绘制，中日英行仍用 MiSans

封面 ──► 12 色相族投票 → 主色相 → accent / lyric / deep / gradient
        │无彩色（黑白/灰度）
        ▼
单色莫奈：按平均亮度派生中性灰阶（含渐变端点）
```

### 项目结构

```
src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/
├── TaskbarLyricsPlugin.kt      # 插件入口
├── PluginRuntime.kt            # 生命周期 / 配置快照 / 诊断
├── HostCapabilities.kt         # 宿主 API 能力探测（isPlaying 等）
├── Diag.kt / I18n.kt           # 诊断计数、界面文案
├── lyrics/                     # 播放状态、解析、选择器、缓存
├── render/                     # 帧循环、绘图、动画、字体、取色、Win32 封装
├── config/                     # 设置、迁移、备份、主题预设、MiniJson
├── actions/                    # 点击动作与工具按钮
└── ui/                         # 设置搜索窗、主题预设窗
src/main/java/.../render/       # Win32 / TaskbarLayerWindow（JNA）
src/main/resources/             # preference_config.json、字体、GBK 表
src/test/                       # 513 项测试 + golden 基线
docs/                           # CHANGELOG、测试说明、架构、重构记录、发行说明
```

### 测试策略

| 层级 | 内容 | 运行环境 |
|---|---|---|
| 纯逻辑单测 | 手势、推屏策略、位置时钟、配置迁移/契约、主题、字体回退 | 全部平台 |
| 渲染结构不变量 | 与字体无关的几何/层级断言 | CI 必跑 |
| 像素基线 | `RenderGoldenTest` 12 个场景，使用内置 MiSans VF（确定性强） | CI 必跑 |
| 文档一致性 | 测试数量、设置数量与 README 声明一致 | CI 必跑 |

更新像素基线：`.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true`。

> 像素基线固定在 **JDK 26** 的光栅化结果上（CI 与作者机器一致；字节码目标 25）。单独升级 CI 的 JDK 会造成抗锯齿差异，需要重新生成并提交基线。

---

## 🔧 开发与构建

### 环境要求

| 依赖 | 版本 |
|---|---|
| JDK | **25+**（Temurin；CI 使用 JDK 26） |
| Gradle | 9.8.0（Wrapper 自带） |
| 操作系统 | Windows 10 / 11 x64 |
| 宿主 | Salt Player for Windows 1.20.x |
| Workshop API | `0.1.0-dev25`（编译期依赖） |

### 构建与测试

```powershell
# 构建（含单元测试与插件打包）
.\gradlew.bat test plugin

# 仅测试
.\gradlew.bat test

# 产物
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- GitHub Actions 在每次 push / PR 自动构建、跑全部测试并校验 `.spmod` 清单；
- 校验脚本：`.github\scripts\verify-spmod.ps1 -SpmodPath <jar> -ExpectedVersion <ver>`；
- 三层验证细节见 [docs/TESTING.md](docs/TESTING.md)，架构与重构记录见
  [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)、[docs/refactor/](docs/refactor/)。

### 版本与分支

- 版本号 `x.y.z`：`y` 为功能版本，`z` 为修复版本；
- 每次打包必须递增版本号；发版时打 `vX.Y.Z` tag，由 Release 工作流构建并附带 SHA256。

---

## 📊 性能与占用

| 指标 | 说明 |
|---|---|
| 帧耗时 | 稳定帧通常 <1ms（逐字扫描时约 1–3ms），推屏动画约 1–4ms/帧（取决于机器） |
| 空闲 | 完全不可见时不重绘、不推帧；暂停且画面静止时整帧跳过 |
| 内存 | 内置字体约 20MB；封面缓存、文本掩膜、宽度缓存均有上限 |
| 频谱 | 小助手进程 CPU 占用 <1%（i5 级别、44.1kHz 实测） |
| 启动 | 插件 attach 时后台预加载字体，减少首帧等待 |

---

## 🔒 安全与权限

- **权限**：仅 `library-read`（曲库读取），配置由宿主代写；
- **无网络**：不申请网络权限，零网络请求；频谱助手只读本机音频与文件；
- **进程边界**：频谱助手为独立进程，随宿主退出，可单独结束；
- **数据**：解析与渲染全部本地完成，不收集、不上传任何数据。

---

## 🧯 故障排查

| 症状 | 原因 | 处理 |
|---|---|---|
| 歌词不显示 | 权限未授予 / 无歌词源 | 重启并授权「曲库读取」；确认内嵌歌词或 `.lrc` |
| 韩文 / 泰文显示成方框 | 系统没有对应字体或回退失败 | 安装对应语言字体（如 Malgun Gothic / Noto Sans）；诊断信息可见字体回退结果 |
| 频谱不动 / 显示模拟律动 | 无 .NET4 / 采集被拦 | 更新系统；放行助手或改用模拟律动 |
| 覆盖色不像封面 | 封面为黑白 / 灰度 | 使用单色莫奈（属预期行为） |
| 任务栏被推到屏幕中间 | 水平边距不足 | 调大水平边距 |
| 与别的歌词插件冲突 | 多插件争用任务栏 | 只启用一个 |
| 逐字对不上 | 歌词无逐字时间戳 | 换带逐字标签的歌词，或使用逐行模式 |
| 副屏不显示 | beta 限制 | 检查副屏开关与播放器所在屏 |

> 反馈问题时请附：Salt Player 版本、Windows 版本、复现步骤，以及设置 → 工具与备份 →
> 「复制诊断信息」的内容（只读内存，不落盘、不上传）。

---

## ❓ 常见问题

**支持哪些系统？**
Windows 10 / 11 x64，需要 Salt Player for Windows 1.20.x。最终版按 Workshop API dev25 构建，
不保证与未来宿主版本兼容。

**会收集数据吗？**
不会。零网络请求、零上传。

**实时音频可视化首次要等几秒？**
首次会用系统自带 C# 编译器生成小助手（一次性，约 1–3 秒），之后复用。

**为什么最终版停止维护？**
功能和稳定性已相对完善；作者将项目归档，源码与历史版本保持可获取。

---

## 🧾 维护与归档

本项目**已停止维护**，以下是归档后仍需要了解的信息：

- **兼容性边界**：最后一版按 Salt Player 1.20.x（Workshop API `0.1.0-dev25`）构建；
  宿主升级后接口变化可能让插件失效，需要自行适配；
- **自行构建**：仓库包含完整源码与 Wrapper，按「开发与构建」一节即可产出 `.spmod`；
  需要自行处理 `spw-workshop-api` 版本与宿主匹配；
- **Issue / PR**：归档后可能不再处理，请优先自行排查或 Fork；
- **已知限制**：
  - 不做 GPU 渲染（Java2D CPU 光栅化），极高分辨率下帧耗时随像素增长；
  - 日语罗马音依赖歌词自带 ruby / 静态规则，无完整汉字读音词典；
  - 多语言按**行**回退，同一行混排（如韩英混排）会统一使用回退字体；
  - 不提供在线歌词搜索，保持零网络请求；
- **历史产物**：Release 页面保留全部 `.spmod` 与 SHA256，可随时回退旧版本。

---

## 🙏 致谢

- 基于社区原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改；
- 任务栏嵌入方案、设置体系与视觉参数参考 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）；
- 频谱样式、逐字动效与长音强调的设计思路参考
  [GaBoron/SPW-island（灵动词岛）](https://github.com/GaBoron/SPW-island)（GPL-3.0）与
  [AMLL](https://github.com/Steve-xmh/applemusic-like-lyrics)——仅作风格与算法思路参考，代码均为独立实现；
- 频谱质感配方参考 [karlstav/cava](https://github.com/karlstav/cava)（MIT）；
- 莫奈取色思路参考 Material You 动态配色（Google）；
- 感谢 [Salt Player](https://saltplayer.com) 与
  [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）；
- 内置 MiSans 字体由小米提供，嵌入式使用，见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

---

## 📄 许可证

本项目采用 **MIT** 许可证（见 [LICENSE](LICENSE)）。
第三方版权与声明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)；
更新记录见 [CHANGELOG.md](docs/CHANGELOG.md)。
