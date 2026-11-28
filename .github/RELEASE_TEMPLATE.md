# Release 模板

发版时复制下方骨架到 GitHub 的 Release 正文；v1.0.0 的已填样例见文末。
发布检查清单在最后，每次发版前过一遍。

---

## 骨架（复制这段）

```markdown
# 任务栏歌词 · 增强版 vX.Y.Z

<一句话说明这个版本的主题，例如：新增副屏开关，修复若干显示问题。>

## ✨ 新增

- <新功能 1>
- <新功能 2>

## 🐛 修复

- <修复 1：现象 → 原因 → 效果>
- <修复 2>

## 🔧 优化

- <性能 / 占用 / 体验改进>

## ⚠️ 破坏性变更与迁移

- <没有就写「无」；有的话写清影响与迁移方法，例如配置项改名、需要重新授权>

## 📦 安装 / 升级

1. 下载下方 `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-X.Y.Z.spmod`
2. Salt Player → 设置 → 创意工坊 → 模组管理 → 导入模组（升级同样走导入，同 ID 自动覆盖）→ 启用

Steam 订阅用户由 Steam 自动更新，重启播放器即可。

## ⚙️ 环境

- Salt Player for Windows 1.19.x（实测 <版本>）
- 权限：<权限列表，无变化可写「无变化，仍为 library-read」>

## 🙏 致谢

基于 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）增强；
任务栏嵌入方案参考 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）。
```

## 发布检查清单

- [ ] `build.gradle.kts` 的 `version` 已递增，`.\gradlew.bat test` 全绿
- [ ] `.\gradlew.bat plugin` 产出新 `.spmod`，本地导入实机验证过
- [ ] Release 标签格式 `vX.Y.Z`，与 `version` 一致
- [ ] 正文附上 `.spmod` 附件（Attach binaries）
- [ ] `RELEASE-NOTES.md` 已补对应版本段落
- [ ] Steam 创意工坊同步更新（已上传 Mod → 替换插件包 + 更新说明）

---

## v1.0.0 已填样例

> 标题：`v1.0.0 · 首个正式发行版`
> 标签：`v1.0.0`

```markdown
# 任务栏歌词 · 增强版 v1.0.0

首个正式发行版 🎉 把歌词显示到 **Windows 任务栏**上的 Salt Player 插件——
逐字歌词支持 · 内嵌歌词与封面 · 丝滑切换动画 · 副屏支持 · 完全免费开源。

## ✨ 亮点

**逐字歌词支持**
- 修复原版逐字歌词会把时间戳一起显示的 bug，支持真正的逐字渲染
- 自带字级时间直接渲染；无字级数据时按字数与字重合成，90ms 平滑追赶

**丝滑动画**
- 歌词换行滚动、显隐淡入淡出、封面换图交叉淡化，动画曲线逐项对齐原版

**副屏与多显示器**
- 副屏任务栏显示开关；位置可跟随主屏或独立设置（左/中/右）；独立微调

**歌词与封面**
- 内嵌标签歌词（FLAC / MP3 / MP4）→ 同目录 .lrc → 播放器行回调，三级兜底
- GBK 编码歌词兼容；内嵌封面提取（多级降采样 + 锐化、圆角烘焙、异步解码）

**三语界面**
- 简体中文 / 繁體中文 / English / 跟随系统

**修复与优化**
- 修复显示器刷新率检测失效（动画帧率真正跟随屏幕刷新率）
- 修复固定宽度被任务栏空闲区钳制（现在最多可铺满整条任务栏）
- 修复歌词时间戳残留；多窗格缓存共享、逐帧零结构体分配，占用更低

## 📦 安装

1. 下载下方 `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-1.0.0.spmod`
2. Salt Player → 设置 → 创意工坊 → 模组管理 → 导入模组 → 启用（首次启用需重启播放器）

也可在 Steam 创意工坊订阅：<https://steamcommunity.com/app/3009140/workshop/>

## ⚙️ 环境

- Salt Player for Windows **1.19.x**（实测 1.19.2）
- Windows 10/11（任务栏位于屏幕底部）
- 权限：`library-read`（首曲封面与内嵌歌词）

## ⚠️ 注意

- 同一插件不要同时「本地导入 + Steam 订阅」，会来源冲突
- 逐字高亮在歌词不含字级时间时为合成效果

## 🙏 致谢

基于 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）增强；
任务栏嵌入方案参考 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）。
完整说明见 [README](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced)。
```