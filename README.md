<div align="center">

# 任务栏歌词 · 增强版

![任务栏歌词 · 增强版](docs/banner-v1.1.0.png)

**把 Salt Player 的歌词显示到 Windows 任务栏上——逐字歌词、实时音频频谱、Apple Music 式动效。**

[![Release](https://img.shields.io/github/v/release/LTDTT/SPW-Taskbar-Lyrics-Enhanced?include_prereleases&label=Release)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![CI](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml/badge.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml)
![JDK](https://img.shields.io/badge/JDK-26%2B-orange)
![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[功能亮点](#-功能亮点) · [安装](#-安装) · [使用](#-使用) · [配置速查](#-配置速查) · [架构](#-架构) · [开发](#-开发与构建) · [FAQ](#-常见问题)

</div>

---

## 📌 简介

本插件是一个 [Salt Player for Windows](https://saltplayer.com) 的**创意工坊模组（Spmod）**，
把正在播放的歌曲歌词渲染到 Windows 任务栏的空闲区域（开始按钮与系统托盘之间）。

设计目标：**看得清、动得美、零打扰**——逐字歌词精确到字，音频频谱跟着真实声音律动，
所有样式可调，全程本地运行、零网络请求。

| 维度 | 说明 |
|---|---|
| 歌词渲染 | 逐字时间戳渲染，AMLL 式长音强调，已唱/未唱双色 |
| 音频可视化 | WASAPI 回环采集 + 2048 点 FFT，1~9 根柱，峰值帽 / 辉光 / 渐变 |
| 取色 | 莫奈动态取色（封面莫奈 / 渐变莫奈），色彩随专辑封面派生 |
| 多屏 | 副屏任务栏独立显示（beta） |
| 本地化 | 简体中文 / 繁體中文 / English / 跟随系统 |
| 隐私 | 完全本地，零网络请求（详见[隐私说明](#-隐私说明)） |

---

## ✨ 功能亮点

### 📖 逐字歌词
- **逐字时间戳渲染**：一个字一个字地精确高亮，像 KTV 一样跟着唱
- **长音强调（AMLL 式）**：长音字微放大 + 辉光 + 提亮，同高绘制零重影
- **双行显示**：翻译或下一句歌词可同屏显示
- **扫描动效**：已唱歌词轻微上浮（Apple Music 式），背景胶囊随歌词长短自动伸缩（约 120ms 平滑过渡）
- **三级歌词来源**：内嵌标签（FLAC / MP3 / MP4）→ 同目录 `.lrc` 文件 → 播放器逐行回调，自动兜底；GBK 编码歌词兼容

### 📊 实时音频频谱
- **真实频谱分析**：WASAPI 回环采集 + 2048 点 Hann 窗 FFT（Parseval 归一化），40Hz–16kHz 九段对数频段
- **电平映射**：不对称 AGC（跟上强音 250ms / 跟下弱音 4s）+ 软肩压缩——瞬态有冲劲、稳态不顶满
- **显示弹道**：起 28/s、落 9/s 的不对称指数平滑（VU 表手感）；峰值帽按重力回落
- **只对播放器起反应**（Windows 进程级音频回环）：通知音、网页视频不会搅动频谱
- **三级降级**：按进程回环 → 全局回环 → 模拟律动，永不黑屏
- **可变柱数**：1~9 根柱自由调节，峰值帽 / 辉光 / 渐变均为开关项

### 🎨 莫奈取色与动效
- **封面取色**：歌词与频谱颜色随专辑封面派生（封面莫奈 / 渐变莫奈）
- **五种配色模式**：跟随主题（默认）/ 白→紫渐变 / 封面取色 / 莫奈 / 自定义
- **背景呼吸**：胶囊背景随歌词长度收缩，换歌交叉淡化

### 🖥️ 多屏支持（beta）
- 外接显示器的任务栏同样显示歌词，开关、位置、微调独立设置
- 热插拔自动识别，跟随播放器所在屏

### 🧩 配置体系
- **七组 68+ 项设置**，逐项带说明；滑块旁可直接输入精确数值
- **设置搜索窗**：关键词即时过滤，直达目标项
- 即时生效：配色、排版、动效改动无需重启

---

## 📦 安装

### 方式一：Steam 创意工坊（推荐）
1. 订阅 [任务栏歌词 · 增强版](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315)
2. 启动 Salt Player → **创意工坊 → 模组管理** → 启用「任务栏歌词 · 增强版」

### 方式二：手动导入
1. 从 [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) 下载
   `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod`
2. Salt Player → 设置 → 创意工坊 → 模组管理 → **导入模组** → 选择 `.spmod` → 启用

> ⚠️ **首次启用需重启 Salt Player**。重启后会请求「曲库读取」权限（用于读取首曲封面与内嵌歌词）。
> 请勿与本地导入版同时启用，会来源冲突。

---

## 🚀 使用

1. 启用模组后播放任意歌曲，歌词即显示在任务栏上
2. 设置入口：**设置 → 创意工坊 → 任务栏歌词 · 增强版**，支持搜索
3. 切歌 / 暂停 / 进度拖动即时响应，专辑封面随歌曲自动更新

**权限说明**：运行时按平台规范收窄在 `user-profile-read` + `user-profile-write` + `library-read` 权限沙箱内，
插件不申请网络权限。

---

## ⚙️ 配置速查

| 配置组 | 代表项 |
|---|---|
| **文本** | 字体族/字重、字号、双行模式（自动/单行/双行/隐藏）、双行间距 |
| **排版** | 位置（最左/居中/最右）、水平/垂直微调、内容限制、内边距、水平边距 |
| **背景** | 背景开关、主题色/莫奈色/自定义色、不透明度、圆角、背景收缩 |
| **颜色** | 已唱/未唱色（主题/莫奈/自定义）、单行对比色开关 |
| **动效** | 时长、曲线、等待进度、背景色切换；逐字时长、长音强调、扫描上浮 |
| **可视化** | 开关、实时音频、柱数（1-9）、峰值帽、辉光、渐变、灵敏度、大小、位置 |
| **副屏** | 开关、水平/垂直偏移、位置微调（beta） |

> 完整清单与说明见「设置」界面（每项均带说明），或直接用**设置搜索**关键词查找。

---

## 🏗️ 架构

### 渲染管线

```
PluginRuntime（每屏一条渲染线程，60fps，逐行选择器 + 转场/逐字/长音/频谱状态机）
   │  文本度量（FontMetricsTextMeasurer，按行缓存）
   ▼
TaskbarPainter（离屏合成：双行已唱遮罩 / 背景胶囊 / 频谱条 / 封面）
   │  BufferedImage 掩膜缓存（尺寸/状态变化才重建）
   ▼
LayeredPaneLayer（D3D 分层窗口零拷贝推帧，亮度自适应闪避，Win+P/热插拔/底色变化自动重建）
```

### 频谱采集链路（三级降级，永不黑屏）

```
spectrum-helper.exe（.NET Framework 4 小助手，MIT，运行时自动编译）
  ① 进程级回环（Win11+）：只采集播放器自己的声音
  ② 全局回环（任意 Windows）：系统混音
  ③ 模拟律动（无采集条件）：内置正弦律动
   │  stdout: "READY" + "0.12,0.45,0.31,0.20,..."（每 2048 采样一行，9 个对数频段）
   ▼
RealSpectrumSource（9 槽缓冲 + VU 弹道平滑）→ VizLevels（9 段聚合为 N 柱）→ VizBars（渐变柱身 + 峰值帽）
```

### 目录结构

```
src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/
├── PluginRuntime.kt        # 生命周期、渲染线程、IPC
├── config/                 # PluginSettings（68+ 项配置与持久化）
├── cover/                  # 图像加载、缩略图、封面缓存
├── lyrics/                 # 播放状态机、逐行/逐字歌词、三级歌词源、存储
├── render/                 # 布局/度量/绘图/推帧、动效、频谱、莫奈取色、Win32
└── secondary/              # 副屏任务栏布局（beta）
src/main/resources/native/  # spectrum-helper.cs（WASAPI 回环助手，随包分发）
src/test/                   # 单元测试（121 项）
.github/workflows/build.yml # GitHub Actions 构建与打包
```

---

## 🔧 开发与构建

### 环境要求
| 依赖 | 版本 |
|---|---|
| JDK | **26+**（Temurin） |
| Gradle | 9.4.1（Wrapper 自带） |
| 操作系统 | Windows 10 / 11 x64 |

### 构建命令

```powershell
# 仅构建（包含单元测试）
.\gradlew.bat test plugin

# 只跑测试
.\gradlew.bat test

# 产物（固定命名，便于 CI 上传）
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

### 测试
- **121 项单元测试**：歌词时间戳/逐字解析、布局与度量、缓存三态、色调映射、频谱聚合、
  配置往返、副屏持久化等
- GitHub Actions 每次 push / PR 自动构建打包

### 发布流程
1. 修改代码并补测试 → `.\gradlew.bat test plugin` 全绿
2. **递增版本号**（`build.gradle.kts` 的 `version`，每次打包必递增）
3. 更新 `RELEASE-NOTES.md`
4. 提交推送 → 创建 Release（附 `.spmod`）→ Steam 工坊同步更新

---

## ⚙️ 兼容性

| 环境 | 状态 |
|---|---|
| Salt Player for Windows **1.19.x** | ✅ 实测（1.19.2） |
| Windows 10 / 11 x64（非 ARM64） | ✅ 完整支持（副屏插件同源） |
| 实时音频频谱 | ✅ 需 .NET Framework 4（Win10/11 自带） |
| 进程级音频回环（只抓播放器声音） | ✅ Windows 11；老系统自动回落全局回环 |

---

## ❓ 常见问题

**Q：频谱不动 / 显示「模拟律动」？**
实时频谱需要 .NET Framework 4（Win10/11 自带）；确认系统最新即可。Windows 11 下自动启用进程级回环。

**Q：歌词不显示？**
先授予「曲库读取」权限；再确认歌曲有内嵌歌词或同目录 `.lrc` 文件。

**Q：可以和别的任务栏歌词插件一起用吗？**
不可以，会冲突——请只启用一个。

**Q：实时音频可视化不显示？**
插件首次使用会自动编译系统自带的 C# 编译器生成小助手（仅首次，约 1-3 秒）；
被杀软拦截时可手动允许或改为「模拟律动」。

**Q：任务栏被推到屏幕中间 / 有黑条？**
本插件不直接干预系统任务栏，只会把剩余区域按「水平边距」收缩后让给歌词；
把「水平边距」调大即可保持任务栏居中。

**Q：支持哪些系统？**
Windows 10 / 11，需要 Salt Player for Windows 1.19.x。

---

## 🔒 隐私说明

- ✅ 不收集、不上传任何数据
- ✅ 不请求网络权限；`native/spectrum-helper.cs` 只读本机音频与文件
- ✅ 所有解析与渲染在本地完成

---

## 📄 许可证

本项目采用 **MIT** 许可证（见 [LICENSE](LICENSE)），第三方版权说明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
更新记录见 [RELEASE-NOTES.md](RELEASE-NOTES.md)。

---

## 🙏 致谢

- 基于社区原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改，特此致谢原作者
- 任务栏嵌入方案、设置体系与歌词视觉参数参考/复刻自 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）
- 频谱样式、逐字动效与长音强调的设计思路参考 [GaBoron/SPW-island（灵动词岛）](https://github.com/GaBoron/SPW-island)（GPL-3.0）与 [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics)——仅作风格与算法思路参考，代码均为独立实现
- 频谱条质感配方（峰值帽 / 渐变 / 可变柱数）参考 [karlstav/cava](https://github.com/karlstav/cava)（MIT）
- 莫奈取色思路参考 Material You 动态配色（Google）
- 感谢 [Salt Player](https://saltplayer.com) 与 [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）