# 重构状态快照（历史记录）

> 本文件是重构过程中的滚动快照，停在 FrameLoop 拆分完成时（v1.23.0）。
> 最终状态：**v1.25.0 已发布（最终版，停止维护）**，测试 481；之后的多语言字体修复、单色莫奈与文档收尾见
> [CHANGELOG.md](../CHANGELOG.md) 与仓库 README。

最后更新：v1.23.0（历史快照）

## 仓库

- 路径：`C:\work\spw`
- 分支：`main`（最新 `77920ba`）
- 线上 Release：`v1.20.1`；待发布：`1.22.x`（重构批次，未发布）
- 构建：`.\gradlew.bat clean test plugin`
- 产物：`build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-<ver>.spmod`
- 校验：`powershell -NoProfile -ExecutionPolicy Bypass -File .github\scripts\verify-spmod.ps1 -SpmodPath <jar> -ExpectedVersion <ver>`

## 已完成的可维护性拆分

| 组件 | 内容 |
|---|---|
| `FrameLoop` | 帧循环/帧状态/过渡/推屏/显隐编排（`TaskbarRenderer.kt` 只留门面 101 行） |
| `WindowHost` | 窗口生命周期：任务栏扫描/认领、几何、建窗/重建/拆除、推帧、消息泵、点击监听启停 |
| `FrameClock` | 帧等待/提前唤醒/停止广播/自旋收尾（含 3 条并发测试） |
| `PushPolicy` | 推屏状态机决策（起始、甩动、进度、水平样式兜底） |
| `PushRenderer` | 旧快照、甩动反馈、四种切歌动画合成 |
| `ClickWatcher` | 指针轮询、全屏/窗口守卫、手势识别 |
| `GestureActionResolver` | 手势方向 → 动作/推屏方向/样式 |
| `DirtyRegion` | 稳定帧脏区计算 |
| `RepaintPolicy` | 静止帧跳过判断 |
| `AnimationPolicy` | 是否动画中 |
| `FramePacing` | vblank 选择、下一帧预算 |
| `VisibilityPolicy` | 透明度、完全不可见、这一拍画什么 |
| `PaneText` | 区域标签/状态描述 |

测试：479 全绿（含 12 张像素基线，`RenderGoldenTest` 用内置 MiSans VF 在 CI 运行）。

## 第 2 轮：已完成（v1.23.0）

- `FrameLoop.kt`：帧循环 999 行（帧构建、过渡/推屏/显隐、节拍、状态文本）；
- `TaskbarRenderer.kt`：101 行（渲染器门面 + `HiResTimer`）；
- 行为不变，479 测试 + 12 像素基线全绿。

## 后续可选

- 真机回归：动画/手势/窗口重建/副屏/DPI（结构搬迁不改行为，但建议实测一轮）；
- 拆分后的收尾：`FrameLoop` 内部仍可继续抽出 `LyricsFrame` 构建器与状态文本组装；
- 之后可考虑把 1.23.0 推 Release（线上仍是 1.20.1）。

## 回退

任何行为回归优先 `git revert` 本轮提交；线上 Release 仍指 v1.20.1，不受 1.22.x 重构影响。
