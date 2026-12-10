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

[简介](#-简介) · [功能](#-功能亮点) · [安装](#-安装) · [配置参考](#-配置参考) · [架构](#-架构) · [开发](#-开发与构建) · [故障排查](#-故障排查) · [FAQ](#-常见问题)

</div>

---

## 📌 简介

本插件是一个 [Salt Player for Windows](https://saltplayer.com) 的**创意工坊模组（Spmod）**，
把正在播放的歌曲歌词渲染到 Windows 任务栏的空闲区域（开始按钮与系统托盘之间）。

设计目标：**看得清、动得美、零打扰**——逐字歌词精确到字，音频频谱跟着真实声音律动，
全部样式可调，全程本地运行、零网络请求。

| 维度 | 说明 |
|---|---|
| 歌词渲染 | 逐字时间戳渲染、AMLL 式长音强调、已唱/未唱双色、双行（翻译/预告） |
| 音频可视化 | WASAPI 回环采集 + 2048 点 FFT，1~9 根柱，峰值帽 / 辉光 / 渐变可开关 |
| 取色 | 莫奈动态取色（封面莫奈 / 渐变莫奈），色彩随专辑封面派生 |
| 多屏 | 副屏任务栏独立显示（beta），热插拔自适应 |
| 字体 | 内置 **MiSans VF**（可变字体）为默认，排版参数按它调校；可换系统字体 |
| 交互 | 点击封面 / 歌词 / 频谱控制播放；左右拖动切歌、上下拖动切歌（均可配方向），带切歌动画 |
| 本地化 | 简体中文 / 繁體中文 / English / 日本語 / 跟随系统 |
| 隐私 | 完全本地，零网络请求（详见[安全与权限](#-安全与权限)） |

---

## 🆕 v1.14.1 更新摘要

| 类别 | 内容 |
|---|---|
| 字体 | 内置 **MiSans VF**（可变字体）为默认字体，排版按它调校；仍可自定义系统字体 |
| 交互 | 点击封面 / 歌词 / 频谱控制播放；**左右拖动切歌**（右滑上一首、左滑下一首）、**上下拖动切歌**（上滑下一首、下滑上一首），带切歌动画 |
| 配置 | 配置文件带版本号，升级自动清理已移除功能的旧键；改设置即时生效 |
| 修复 | 「设置改了没反应」、封面圆角被写成小数、手势在屏幕任意位置误触发、推屏与换歌动画叠加 |
| 动画 | 推屏 / 省略号动画平滑化；静止帧跳过 + 帧耗时诊断 |
| 质量 | 渲染结构不变量、配置契约、文档一致性测试，全部进 CI |

> 完整逐版记录见 [CHANGELOG.md](docs/CHANGELOG.md)。

## ✨ 功能亮点

### 📖 逐字歌词
- **逐字时间戳渲染**：逐字解析内嵌逐字标签（Enhanced / TTML / YRC / LRC 逐字扩展），字级高亮零漂移
- **长音强调（AMLL 式）**：长音字微放大 + 辉光 + 提亮；同高绘制 + 严丝合缝裁剪，零重影
- **双行显示**：翻译 / 下一句 / 自动 / 不显示；开启「风味日语罗马音」后固定三排——左边「罗马音 / 原文」上下双排，右边译文单独一排，间距可调
- **扫描动效**：已唱歌词轻微上浮；背景胶囊随歌词长短自动伸缩（约 120ms 平滑过渡）
- **四级歌词来源**：给当前歌曲手动指定的文件 → 内嵌标签（FLAC / MP3 / MP4 等）→ 同目录 `.lrc` → 播放器逐行回调，自动兜底；可在「歌词来源」里切换内嵌 / lrc 优先；GBK 编码兼容
- **风味日语罗马音**：假名逐字注音到对应字上方，歌词自带 TTML ruby 时直接用它；省略号部分有点亮式卡拉 OK 提示
- **双语模糊对齐**：译文行数与原文不同（只翻副歌、一句拆两句）时按最近时间戳配对，配不上才保持单行

### 📊 实时音频频谱
- **真实频谱分析**：WASAPI 回环采集 + 2048 点 Hann 窗 FFT（Parseval 归一化），40Hz–16kHz 九段对数频段
- **电平映射**：不对称 AGC（跟上强音 250ms / 跟下弱音 4s）+ 软肩压缩（`1−e^(−rel^1.2)`）——瞬态有冲劲、稳态不顶满
- **显示弹道**：起 28/s、落 9/s 的不对称指数平滑（VU 表手感）；峰值帽按重力回落（0.45/s）
- **进程级回环**（Windows 11）：只采集播放器的声音——通知音、网页视频不会搅动频谱
- **三级降级**：进程级回环 → 全局回环 → 模拟律动，永不黑屏
- **可变柱数**：1~9 根柱（9 个对数频段智能聚合），峰值帽 / 辉光 / 渐变均为独立开关
- **四种样式**：经典柱状 / 胶囊 / 圆点 / 波形（Catmull-Rom 平滑曲线），柱宽可调

### 🎨 莫奈取色与动效
- **封面取色**：歌词与频谱颜色随专辑封面派生（封面莫奈 / 渐变莫奈），封面切换交叉淡化
- **五种配色**：跟随主题（默认）/ 白→紫渐变 / 封面取色 / 莫奈 / 自定义
- **动效系统**：入场/出场/切换三态动画，时长与缓动曲线可调

### 🖥️ 多屏支持（beta）
- 外接显示器的任务栏同样显示歌词；开关、位置、微调独立设置并持久化
- 热插拔自动识别，跟随播放器所在屏

### 🔤 内置 MiSans VF

- **默认字体就是 MiSans VF**：字体文件内置于插件（嵌入式使用，未修改），
  换机器、没装字体也保持一致；排版参数（字重、行高、描边、逐字墨迹）都按它调校
- **仍可自定义字体**：设置里输入任意系统字体名即可替换，但**自定义字体不保证观感与默认一致**
- 字体由小米提供，本软件使用了 MiSans 字体（[hyperos.mi.com/font](https://hyperos.mi.com/font)）；
  许可说明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)

### 🧩 配置体系
- **十三组 59 项设置（98 个控件）**，按「启动 / 点击与手势 / 来源 / 窗口 / 动画 / 字体 / 字幕 / 背景 / 颜色 / 封面 / 频谱 / 副屏 / 工具」细分；滑块旁可直接输入精确数值
- **更新自动清理**：配置文件带隐藏版本号，插件升级后自动删除已移除功能的旧键
- **设置搜索窗**：关键词即时过滤，直达目标项
- 即时生效：配色、排版、动效改动无需重启
- **导出 / 导入设置**：整份备份成纯文本（`key=value`），换机器或重装后一键恢复
- **点一下就能控制播放**：封面 / 歌词 / 频谱三块区域可分别配置为「暂停继续 / 上一首 / 下一首」；
  默认「不响应」保持点击穿透，配置后只在画了内容的像素上响应，空白处仍穿透、不挡任务栏
- **左右滑动手势**：在歌词区域按住左键左右拖动即可切歌——向右滑上一首、向左滑下一首（方向与动作可配），
  触发时先给一个甩动反馈，新歌词到达后旧内容滑出、新内容从反方向滑入；
  手势开启时点击切换默认暂停（互斥），可用「启用点击切换」单独控制


### ⚡ 性能与无障碍
- **动画帧率档位**：自动跟随屏幕刷新率 / 30 / 60 / 120 fps
- **低性能模式**：帧率封顶 30、帧尾不自旋，并关闭省电无关的装饰动效（见下方“静止帧跳过”一条；文字与排版不变）
- **减少动效**：跟随 Windows「显示动画」设置，关掉即瞬切
- **脏矩形重绘**：稳定帧只重画逐字扫描/频谱所在的区域，背景与封面保留上一帧像素
- **动画统一 vblank 对齐**：换句滚动、淡入淡出、手势推屏统一等 DWM 合成拍再绘制，不再与刷新率拍频
- **切歌动画样式**：手势切歌可选推屏 / 淡入淡出 / 缩放 / 上推四种过渡
- **主题预设**：布局 / 字体 / 背景 / 封面 / 频谱存成命名主题，支持导入导出分享
- **空闲零绘制**：完全不可见时不再重画画布、也不再调 `UpdateLayeredWindow`
- **静止帧跳过**：画面没变且没有动画（例如暂停但歌词还亮着）时整帧跳过重绘与推帧；
  诊断信息里能看到最近平均/峰值帧耗时与跳过帧数
- **低性能模式**同时关闭：省略号光晕/弹跳、频谱辉光、封面取色过渡、背景收缩平滑
- **诊断按钮**：设置 → 通用 → 「复制诊断信息」，把最近事件时序复制到剪贴板（只读内存，不落盘、不上传）

---

## 📦 安装

### 方式一：Steam 创意工坊（推荐）
1. 订阅 [任务栏歌词 · 增强版](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315)
2. 启动 Salt Player → **创意工坊 → 模组管理** → 启用「任务栏歌词 · 增强版」

### 方式二：手动导入
1. 从 [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) 下载
   `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod`
2. Salt Player → 设置 → 创意工坊 → 模组管理 → **导入模组** → 选择 `.spmod` → 启用

> ⚠️ **首次启用需重启 Salt Player**。重启后会请求「曲库读取」权限（读取首曲封面与内嵌歌词）。
> 请勿与本地导入版同时启用，会来源冲突。

---

## 🚀 使用

1. 启用模组后播放任意歌曲，歌词即显示在任务栏上
2. 设置入口：**设置 → 创意工坊 → 任务栏歌词 · 增强版**（支持搜索）
3. 切歌 / 暂停 / 进度拖动即时响应，专辑封面随歌曲自动更新

---

## ⚙️ 配置参考

### 配置总览

| 组 | 配置文件 | 内容 |
|---|---|---|
| 通用（启动与位置） | `general.json` | 语言 / 显示位置 / 无播放隐藏 / 无歌词提示 / 水平·垂直微调 |
| 点击与手势 | `general.json` | 点击总开关；点封面 / 歌词 / 频谱的动作；左右滑动的动作与触发距离 |
| 歌词来源 | `general.json` | 内嵌 / 同名 lrc / 只用内嵌；给当前歌曲手动指定歌词文件 |
| 窗口与布局 | `display.json` | 宽度占比 / 固定宽度 / 整体缩放 / 第二行模式 |
| 动画与性能 | `display.json` | 动画帧率 / 低性能模式 |
| 字体 | `typography.json` | 字体 / 字号 / 加粗 / 笔画补偿 / 对齐 |
| 字幕与时间 | `typography.json` | 逐字扫描 / 逐字节奏 / 歌词偏移 / 风味日语罗马音 / 译文间距 / 专属偏移按钮 |
| 背景 | `appearance.json` | 背景开关·透明度·颜色 / 背景尺寸·圆角·边框 / 背景随歌词收缩 |
| 文字颜色与阴影 | `appearance.json` | 配色模式 / 自定义颜色 / 文字阴影 |
| 封面 | `cover.json` | 开关 / 位置 / 大小 / 间距 / 圆角 |
| 可视化（频谱条） | `viz.json` | 开关 / 实时音频 / 位置 / 样式 / 柱宽 / 柱数 / 灵敏度 / 大小 / 配色 / 辉光 / 峰值帽 |
| 副屏（外接屏） | `secondary.json` | 开关 / 显示位置 / 水平·垂直微调 |
| 工具与备份 | `tools.json` | 重启 / 状态 / 复制诊断 / 复制歌词 / 搜索设置 / 导出·导入设置 / 重置 |

> 说明：多个组可以共用同一个配置文件（例如「通用」与「歌词来源」都在 `general.json`），
> 分组只影响设置页的排布，不影响存储。

### 重点配置项

| 配置键 | 说明 | 默认 |
|---|---|---|
| `general.anchor` | 显示位置：`left` / `center` / `right` | center |
| `general.autoHideWhenNoPlayback` | 无播放时隐藏窗口 | 开 |
| `display.widthPercent` | 窗口占任务栏空闲区的宽度百分比 | 100 |
| `display.secondLine` | 第二行：`none` / `next` / `translation` / `auto` | auto |
| `display.frameRate` | 动画帧率：`auto` / `30` / `60` / `120` | auto |
| `display.lowPerformance` | 低性能模式（帧率封顶 30、不做交叠淡化） | 关 |
| `typography.fontSize` | 字号（逻辑像素，96 DPI 基准） | 14 |
| `typography.textGammaPercent` | 笔画补偿（100 = 不补偿） | 130 |
| `typography.wordScanning` | 逐字扫描动画 | 开 |
| `appearance.foregroundMode` | 配色：`system` / `dark` / `light` / `custom` / `monet` / `monet-gradient` | system |
| `cover.size` | 封面大小（背景高度的百分比） | 80 |
| `viz.bars` | 频谱条数量（1–9） | 4 |

> 完整 **66 项设置**（13 组 / 102 个控件）见「设置」界面；用**设置搜索**可关键词直达。

---

## 🏗️ 架构

### 模块职责

| 包 | 职责 |
|---|---|
| `PluginRuntime` | 生命周期、每屏渲染线程、进度/逐字/频谱状态机、配置版本迁移与清理 |
| `config` | 59 项配置的读取、校验、持久化，以及配置版本迁移 / 旧键清理 |
| `cover` | 图像加载、缩略图、封面缓存（三态失效） |
| `lyrics` | 播放状态机、逐行/逐字解析、三级歌词源、歌词存储 |
| `render` | 布局 / 度量 / 绘图 / 推帧、动效引擎、频谱、莫奈取色、Win32 封装 |
| `secondary` | 副屏任务栏布局与持久化（beta） |

### 渲染管线

```
PluginRuntime（每屏一条渲染线程，跟随显示器刷新率 60–120fps）
   │  逐行选择器 + 转场/逐字/长音/频谱状态机
   │  文本度量（FontMetrics，按行缓存 + LRU 宽度缓存）
   ▼
   │  点击/手势：PointerGesture（10ms 轮询） + HitRegions（上一帧命中区域）
   │  诊断：FrameStats（平均/峰值帧耗时、绘制与跳过帧数）
   ▼
LyricsPainter（离屏合成：双行已唱遮罩 / 背景胶囊 / 频谱条 / 封面；内置 MiSans VF）
   │  BufferedImage 掩膜缓存（尺寸/状态变化才重建；安静段跳过渐变）
   ▼
TaskbarLayerWindow（WS_EX_LAYERED 分层窗口推帧（写入 DIB 后 UpdateLayeredWindow），亮度自适应闪避，
                  Win+P / 热插拔 / 底色变化自动重建）
```

### 频谱采集链路与协议

```
spectrum-helper.exe（.NET Framework 4 小助手，MIT，随包分发、运行时自动编译）
  ① 进程级回环（Win11+）：只采集播放器自己的声音
  ② 全局回环（任意 Windows）：系统混音
  ③ 模拟律动（无采集条件）：内置正弦律动
   │
   │  stdout 协议：
   │    "READY"                       就绪
   │    "0.12,0.45,0.31,..."          每 2048 采样一行，9 个对数频段电平（0..1）
   │    "0,0,0,0"                     静音超 150ms 复位
   ▼
RealSpectrumSource（9 槽缓冲 + VU 弹道平滑）
   ▼
VizLevels（9 段按对数切片聚合为 N 柱）
   ▼
VizBars（渐变柱身 + 峰值帽 + 可选辉光）
```

### 线程与生命周期
- **渲染线程**：每屏一条（主线程负责与插件系统通信与配置事件）
- **采集进程**：`spectrum-helper.exe` 随插件启动/停止，宿主退出或管道关闭自动收尾
- **状态机**：进度、逐字、转场、频谱各自独立，互不阻塞；配置变更走同一队列即时生效

---

## 🔧 开发与构建

### 环境要求
| 依赖 | 版本 |
|---|---|
| JDK | **25+**（Temurin） |
| Gradle | 9.8.0（Wrapper 自带） |
| 操作系统 | Windows 10 / 11 x64 |
- 三层验证（单元测试 / 渲染结构不变量 / 像素基线）的分工与运行方式见 [docs/TESTING.md](docs/TESTING.md)
- 文档与代码的一致性由 `DocsConsistencyTest` 把关：README 里的键名、测试数量、格式声明都会自动核对

### 构建与测试

```powershell
# 构建（含单元测试）
.\gradlew.bat test plugin

# 仅测试
.\gradlew.bat test

# 产物
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- **475 项测试**：歌词解析（LRC / YRC / 双语配对 / BOM 与容错编码）、容器解析（mp3·flac·m4a·ogg·opus·ape·wv·aiff·dsf·wav）、布局与度量、缓存三态、
  色调映射、频谱聚合、配置往返与**契约测试**、副屏持久化、**渲染结构不变量**等
- GitHub Actions 每次 push / PR 自动构建打包

### 发布流程与版本策略
1. 修改代码并补测试 → `test plugin` 全绿
2. **递增版本号**（`build.gradle.kts` 的 `version`，每次打包必递增）
3. 更新 `docs/CHANGELOG.md`
4. 提交推送 → GitHub Release（附 `.spmod`）→ Steam 工坊同步

版本号 `x.y.z`：`y` 为功能版本，`z` 为修复版本；对 `1.20.x` 的支持随 Salt Player 主版本演进。

---

## 🔒 安全与权限

- **权限沙箱**：仅 `library-read`（曲库读取；配置由宿主代写）
- **无网络**：不请求网络权限，零网络请求；`spectrum-helper.cs` 只读本机音频与文件
- **进程边界**：频谱小助手为独立进程，随宿主退出，可在任务管理器独立结束
- **数据**：所有解析与渲染本地完成，不收集、不上传任何数据

---

## 📊 性能

- 渲染默认跟随屏幕刷新率；可降到 30fps，低性能模式再封顶 30fps
- 分层窗口推帧：自下而上写入 DIB 后 `UpdateLayeredWindow`，整体透明度交给 DWM 合成
- 文本度量按行缓存、文本宽度 LRU、掩膜缓存，仅尺寸/状态变化时重建
- **完全不可见时不重画也不推图**：暂停/播放结束后不再每 33ms 重绘整张画布
- 静音段短柱走纯色快路径；频段聚合零拷贝
- 频谱小助手 CPU 占用 <1%（i5 级别、44.1kHz 实测）

---

## 🧯 故障排查

| 症状 | 原因 | 处理 |
|---|---|---|
| 歌词不显示 | 权限未授予 / 无歌词源 | 重启并授权「曲库读取」；确认内嵌歌词或 `.lrc` |
| 频谱不动 / 显示「模拟律动」 | 无 .NET4 / 采集被拦 | 更新系统（.NET4 自带）；放行助手或改「模拟律动」 |
| 任务栏被推到屏幕中间 | 水平边距不足 | 调大「水平边距」保持任务栏居中 |
| 与别的歌词插件冲突 | 多插件争用任务栏 | 只启用一个 |
| 逐字对不上 | 歌词无逐字时间戳 | 换用带逐字标签的歌词；或用普通逐行模式 |
| 副屏不显示 | beta 限制 | 检查副屏开关与播放器所在屏 |
| 切歌时歌词卡一下才出现 | 旧版把换曲误判成引擎扰动（1.2.44 已修） | 升级到最新版（v1.14.x）；若仍有，点「复制诊断信息」把时序发出来 |
| 封面只显示中间一块 | 旧版把内存上限当成了裁剪边长（1.2.40 已修） | 升级到最新版 |

---

## ❓ 常见问题

**Q：支持哪些系统？**
Windows 10 / 11 x64，需要 Salt Player for Windows 1.20.x。

**Q：实时音频可视化首次要等几秒？**
首次使用会用系统自带 C# 编译器生成小助手（一次性，约 1–3 秒），之后直接复用。

**Q：会收集数据吗？**
不会。零网络请求、零上传，详见[安全与权限](#-安全与权限)。

---

## 🤝 贡献指南

1. Fork → 建分支（`feat/xxx` 或 `fix/xxx`）→ 提 PR
2. PR 前请保证 `.\gradlew.bat test plugin` 全绿，并补充/更新测试
3. Bug 报告请附：Salt Player 版本、Windows 版本、复现步骤、期望行为
4. 新增配置项需：默认值、说明文案（四语）、配套测试

---

## 📄 许可证

本项目采用 **MIT** 许可证（见 [LICENSE](LICENSE)）。
第三方版权与声明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)；
更新记录见 [CHANGELOG.md](docs/CHANGELOG.md)。

---

## 🙏 致谢

- 基于社区原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改，特此致谢原作者
- 任务栏嵌入方案、设置体系与歌词视觉参数参考/复刻自 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）
- 频谱样式、逐字动效与长音强调的设计思路参考 [GaBoron/SPW-island（灵动词岛）](https://github.com/GaBoron/SPW-island)（GPL-3.0）与 [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics)——仅作风格与算法思路参考，代码均为独立实现
- 频谱条质感配方（峰值帽 / 渐变 / 可变柱数）参考 [karlstav/cava](https://github.com/karlstav/cava)（MIT）
- 莫奈取色思路参考 Material You 动态配色（Google）
- 感谢 [Salt Player](https://saltplayer.com) 与 [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）