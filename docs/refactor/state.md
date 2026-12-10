# 重构状态快照（滚动更新）

最后更新：v1.22.7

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

## 下一轮（第 2 轮剩余）：FrameLoop 本体搬迁

目标：把 `TaskbarPane.loop()` 的帧构建与绘制编排整体迁入 `FrameLoop`，`TaskbarPane` 只留薄包装。

注意（风险点）：

- `loop()` 与剩余状态（`surfaceFade`、`lastContent`、`lastPushed*`、推屏状态、`frameStats`、宿主回调）高度耦合，搬迁需连同状态一起走；
- 必须保持：vblank 节拍、推屏冻结帧、`forceFullNext`（过渡后整帧重绘）、静止帧跳过、脏区；
- 验收：`clean test plugin` 全绿（479 测试 + 12 像素基线）+ 真机回归（动画/手势/窗口重建/副屏/DPI）。

## 回退

任何行为回归优先 `git revert` 本轮提交；线上 Release 仍指 v1.20.1，不受 1.22.x 重构影响。
