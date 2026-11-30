**简体中文** | [繁體中文](README.zh-TW.md) | [English](README.en.md) | [日本語](README.ja.md)

<div align="center">

# 任务栏歌词 · 增强版

**把歌词显示到 Windows 任务栏上的 Salt Player for Windows 插件**

逐字歌词支持 · 内嵌歌词与封面 · 丝滑切换动画 · 副屏支持(beta) · 完全免费开源

基于社区原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改

在此感谢原作者 [wen125dukhvuidh](https://github.com/wen125dukhvuidh)

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Salt Player](https://img.shields.io/badge/Salt%20Player-1.19.x-brightgreen.svg)](https://saltplayer.com)
[![Release](https://img.shields.io/badge/release-v1.1.2-orange.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![Tests](https://img.shields.io/badge/tests-108%20passed-success.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced)

[下载安装](#安装) · [配置说明](#配置说明) · [构建](#构建) · [常见问题](#常见问题)

<img src="docs/banner-v1.1.0.png" width="100%" alt="任务栏歌词 · 增强版">

</div>

---

歌词直接绘制进任务栏的空闲区域：逐像素透明分层窗口、自动避让图标与托盘、显隐淡入淡出——**全部在播放器进程内完成，不依赖任何外部程序**。本项目在社区原作基础上持续增强，修复多个实际问题并优化性能与占用。

## 功能特性

**歌词与动画**
- 逐字歌词支持：修复了原版逐字歌词会把时间戳一起显示的 bug，支持真正的逐字渲染——歌词自带字级时间直接渲染；没有字级数据时按字数与字重合成，90ms 平滑追赶
- 切换动画更加丝滑流畅：歌词换行滚动、显隐淡入淡出、封面换图交叉淡化，动画曲线逐项对齐原版
- **长音强调**（AMLL 风格）：长音字呼吸式**微放大 + 辉光 + 上浮**；**已唱 / 未唱对比度加强**，扫到哪一目了然
- **Apple Music 式动效**：已唱歌词轻微上浮；背景胶囊**随歌词长度收缩**
- **莫奈取色**：歌词与频谱可跟随封面派生色（封面莫奈 / 渐变莫奈）

**歌词与封面来源**
- 内嵌标签歌词（FLAC / MP3 / MP4）→ 同目录 `.lrc` → 播放器行回调累加，三级兜底
- GBK 编码歌词兼容（宿主 JVM 缺少 GBK 字符集，插件自带映射表）
- 内嵌封面提取：多级降采样 + 轻锐化、圆角烘焙、异步解码不卡换歌

**个性化**
- 七组配置：通用（位置与行为）/ 显示（尺寸）/ 排版（字体）/ 外观（背景与颜色）/ 封面 / 可视化 / 副屏，共 **68 项**，逐项带说明（滑块均配精确数值输入框）
- 每个数值滑块旁可直接输入精确数值；一键重置所有设置
- 文字颜色跟随系统明暗主题，或自定义；字体、加粗、笔画补偿可调

**副屏与多显示器(beta)**
- 副屏任务栏显示开关；显示位置可跟随主屏或独立设置（左/中/右）
- 副屏独立水平/垂直微调，多屏各得其所

**语言**
- 简体中文 / 繁體中文 / English / 跟随系统，提示、状态与「无歌词」提示全部跟随

**音频可视化小组件**
- **实时音频频谱**：WASAPI 回环真实采集（自研 .NET 小助手），**按进程回环只抓播放器声音**（Win11，通知音不干扰），老系统自动回落全局回环；1~9 根迷你频谱条可调（峰值帽 / 渐变 / 辉光可选），可放置在**封面与歌词中间 / 最左端 / 最右端**
- 灵敏度与大小可调，配色支持跟随主题 / 渐变 / **封面取色 / 封面莫奈 / 渐变莫奈** / 自定义，辉光可开关

**修复与优化**
- 修复显示器刷新率检测失效（动画帧率真正跟随屏幕刷新率）
- 修复固定宽度被任务栏空闲区钳制（现在最多可铺满整条任务栏）
- 修复歌词时间戳残留；多窗格缓存共享、逐帧零结构体分配，占用更低

## 安装

**方式一 · Steam 创意工坊（推荐）**
在 [Steam 创意工坊](https://steamcommunity.com/sharedfiles/filedetails/?id=3847201260) 订阅本插件 → 播放器 **创意工坊 → 模组管理** 启用。

**方式二 · 本地导入**
从 [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) 下载 `.spmod` → 播放器 **设置 → 创意工坊 → 模组管理 → 导入模组** → 启用。

> 首次启用需**重启播放器**，并按提示授予 `library-read`（曲库读取）权限，用于首曲封面与内嵌歌词。
>
> ⚠️ 同一插件不要同时「本地导入 + Steam 订阅」：播放器会判定来源冲突并停用两者。

## 配置说明

| 组 | 主要选项 |
| --- | --- |
| 通用 | **语言**、显示位置、无播放时隐藏、无歌词提示、水平/垂直微调 |
| 副屏 | 副屏任务栏显示开关、显示位置（跟随主屏或自定义）、独立微调 |
| 可视化 | 频谱条开关、放置位置（封面与歌词中间/最左端/最右端）、灵敏度、大小、配色（含封面取色） |
| 显示 | 宽度占比、固定宽度、整体缩放、第二行（翻译/下一句/自动） |
| 排版 | 字体、字号、加粗、笔画粗细补偿、文本对齐、逐字扫描、歌词偏移 |
| 外观 | 文字颜色（跟随系统/浅/深/自定义）、背景、边框、阴影、圆角 |
| 封面 | 显示开关、大小、间距、圆角、位置 |

- 所有滑块均可**直接输入精确数值**，自动取整并限制在有效范围内
- 「重置所有设置」一键写回全部默认值（立即生效、不可撤销）
- 修改即时生效；配置页显示的旧值关闭重开即可刷新（宿主限制）

## 语言支持

插件界面文本支持 **简体中文 / 繁體中文 / English**，可在「通用 → 语言」切换或跟随系统（zh-TW/HK/MO 自动为繁體）。

> 注：设置界面本身的条目文字由播放器渲染（宿主 schema 无本地化字段），不随此设置切换。

## 构建

```powershell
# 需要 JDK 25 或更高版本
$env:JAVA_HOME = "你的JDK路径"
.\gradlew.bat plugin    # 产出 build/libs/plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-<版本>.spmod
.\gradlew.bat test      # 单元测试（108 个用例）
```

打包由官方 `com.xuncorp.spw.workshop` Gradle 插件完成；首次构建走腾讯云/阿里云镜像，国内网络可直接跑通。

```
src/             插件源码（kotlin/java）与单元测试
docs/DESIGN.md   设计方案与实测数据（渲染规范、标定记录）
```

欢迎提 [Issue / PR](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/issues)。

## 常见问题

**改了设置没生效？** 效果在 250ms 内生效；配置页显示旧值是宿主不自动刷新，关闭重开即可。

**任务栏上看不到歌词？** 检查：模组已启用、权限已授予、曲目有歌词、任务栏空闲区 ≥140px。点「显示当前状态」可看诊断信息。

**纯音乐显示「无歌词」？** 正常行为，可在「通用」关闭提示。

## 已知限制

- 只处理**屏幕底部**的任务栏（顶部/侧边未适配）；副屏任务栏已支持
- 逐字高亮在无字级时间时为合成效果，快节奏段落略有偏差
- 拖动进度条修改时会显示浮点数，这是宿主程序限制，可以退出配置页然后重进即正常显示保留一位小数的值
- 频谱为**真实采集**（WASAPI 回环，首次使用自动编译 .NET 小助手），需要 .NET Framework 4（Win10/11 自带）；不可用时自动回落模拟律动

## 许可证与致谢

本项目采用 **MIT** 许可证（见 [LICENSE](LICENSE)），第三方版权说明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。更新记录见 [RELEASE-NOTES.md](RELEASE-NOTES.md)。

- 基于社区原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改，特此致谢原作者
- 任务栏嵌入方案、设置体系与歌词视觉参数参考/复刻自 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）
- 频谱样式、逐字动效与长音强调的设计思路参考 [GaBoron/SPW-island（灵动词岛）](https://github.com/GaBoron/SPW-island)（GPL-3.0）与 [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics)——仅作风格与算法思路参考，代码均为独立实现
- 莫奈取色思路参考 Material You 动态配色（Google）
- 感谢 [Salt Player](https://saltplayer.com) 与 [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）

使用本项目时请保留上述版权声明与许可证文本。
