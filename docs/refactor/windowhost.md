# 重构计划：WindowHost 抽取（第 1 轮）

- 基线版本：v1.22.0（`main` = `39d4bcc`）
- 目标：把 `TaskbarPane`（`TaskbarRenderer.kt`）里的窗口生命周期与任务栏扫描抽成 `WindowHost`
- 原则：**行为保持不变**，只做结构性迁移；不动动画、手势、配置、UI

## 范围

`WindowHost` 持有并管理：

- `TaskbarLayerWindow` 实例与创建/销毁；
- 画布 `BufferedImage` 与 `LyricsPainter`；
- 任务栏扫描结果（`Win32.Taskbar`、`Geometry`、DPI、`generation`）；
- 几何变化检测（`geometryKey`）与窗口重建。

不迁移：帧调度、动画节拍、推屏状态机、点击监听、脏区计算（后续轮次）。

## 步骤

1. 新建 `render/WindowHost.kt`；
2. `run()` 中窗口创建与扫描整段迁入，帧循环改读 `host.window / host.canvas / host.painter / host.gen`；
3. 重建窗口统一走 `host.reopen()`，在其中重置推屏状态、画布、点击监听；
4. `clean test plugin` 全绿（466 测试 + 12 张像素基线）；
5. 版本升到 1.22.1，更新 `docs/ARCHITECTURE.md` 组件表，提交推送。

## 验收

- `.\gradlew.bat clean test plugin` 全绿；
- `.spmod` 版本/清单校验通过；
- 手动验证：正常显示、任务栏位置/大小变化、DPI 缩放、副屏开关、重启插件、动画与手势回归。

## 回退

任何行为回归优先 `git revert` 本轮提交，保留 v1.22.0 产物，不继续叠加改动。
