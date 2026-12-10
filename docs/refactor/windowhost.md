# 重构计划：WindowHost 抽取（第 1 轮，已完成）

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

## 实现记录（v1.22.1）

### 新 API（`render/WindowHost.kt`）

```kotlin
internal class WindowHost(
    slotIndex, gen, isSecondaryPane,
    effectiveSettings: () -> RenderSettings,     // 副屏覆盖已应用
    isThreadActive: (Int) -> Boolean,            // 渲染线程代数校验（ClickWatcher 用）
    refreshHz: Int, setHiRes: (Boolean) -> Unit, // 退出淡出的步长与整机定时器粒度
    requestPush: (Int, String?, SwipeAnimation?) -> Unit,
    verticalThresholdFor: (Int) -> Int
) {
    val painter: LyricsPainter
    val window / canvas / taskbar / taskbarHeight / geometry / dpiScale
    val geometryKey / lastScanAt / createError        // 全部 private set

    sealed interface Scan { NoTaskbars; NotMyTaskbar; Unsupported(sideways); NoSlot; Ready(g) }
    fun scan(settings): Scan                 // 枚举 + 认领 + 方向校验 + 初始几何
    fun applyInitial(geometry, settings): BufferedImage?  // 备画布 + setBounds + 记几何快照
    sealed interface Relayout { Unchanged; TaskbarUnsupported; NoSlot; NoCanvas; Resized(g) }
    fun relayout(settings): Relayout         // 内层重扫：只 Move/Resize，不重建窗口
    fun reopen(geometry, embed, settings, content, fade, animateOld, onResetContent): Boolean
    fun dismiss(content, settings, animate, fade)         // 淡出 → 补全透明 → destroy
    fun pumpMessages(); fun pushFrame(canvas, alpha)
    fun windowAlive(); fun taskbarAlive(); fun embedMatches(embed)
}
```

`gen` 只是构造时的快照（线程代数仍由 `TaskbarPane` 掌管）；`ClickWatcher` 的
`isActive = { isThreadActive(gen) }`，代数一变旧窗口的监听线程自行退出。

### 字段迁移对照（原 `loop()` 局部变量 → `host.*`）

| 原局部变量 | 迁移后 |
|---|---|
| `val painter = LyricsPainter()` | `host.painter`（构造时创建；`preload` 仍在建 host 之前） |
| `var window: TaskbarLayerWindow?` | `host.window` |
| `var image: BufferedImage?` | `host.canvas` |
| `var geometryKey = ""` / `var lastScanAt` | `host.geometryKey` / `host.lastScanAt` |
| `var lastDpiScale = 1.0` | `host.dpiScale` |
| `taskbar` / `taskbarHeight` / `handle` | `host.taskbar` / `host.taskbarHeight`（`handle` 由 host 内部从 taskbar 取） |
| `val slotChooser = SlotChooser(MIN_SLOT_WIDTH)` | `WindowHost` 私有字段 |
| `Geometry`（data class + `of`） | 顶层 `internal` 类型，公式一字未改 |
| `ensureCanvas` / `pickMyTaskbar` / `pixelsOf` / `clearFrame` / `dismissWindow` | host 私有实现 / 顶层工具函数 |
| `startClickWatcher(...)` | `host` 内部在每次建窗后重启 `ClickWatcher` |

帧计数器（`lastPushedKey/Alpha/Dy`、`canvasFull`、`hiddenPushed`、`introPending`）
留在窗格：它们是「这一帧推了什么」的内容层状态。

### 时序

- **建窗/重建**（唯一入口 `reopen`）：`dismiss(旧窗, animate=任务栏与窗口都还在)`
  → 建新窗（失败返回 false，`window` 保持 null）→ `onResetContent()`（推屏清零、
  `beginHidden`、`introPending`、`lastContent=null`）→ 重启 `ClickWatcher` → `canvas=null`。
- **几何刷新**（`relayout`）：`geometryKey` 变化或 500ms 到期 → 任务栏矩形变形则
  `TaskbarUnsupported`；无空闲区 → `NoSlot`（**不拆窗口**）；画布建不出 → `NoCanvas`；
  否则换画布 + `setBounds` → `Resized`。
- **拆除**（`dismiss`）：`SurfaceFade` 跑到 0 → 补一帧全透明 → `destroy` → 清
  `window/canvas/geometryKey`，硬上限 700ms。

### 行为不变的保证点

1. Win32 调用顺序、几何公式、重扫节奏（500ms）、重建触发条件均与 v1.22.0 一致；
2. `dpiScale` 生命周期不变：扫描到任务栏就更新（侧边分支用新值拆除，停用分支用上一轮的值）；
3. 淡出仍用「最后一帧内容 + 当前设置 + 当前 dpi」逐帧重画，透明度仍走窗口级
   `sourceConstantAlpha`；
4. 手势/推屏/动画/配置/UI 代码零改动，仅改为读 `host.*`；
5. 每次建窗都新建 `ClickWatcher`，与原来每次建窗都 `startClickWatcher` 等价。

### 验证

```powershell
.\gradlew.bat clean test plugin
powershell -NoProfile -ExecutionPolicy Bypass -File .github\scripts\verify-spmod.ps1 `
  -SpmodPath build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-1.22.1.spmod -ExpectedVersion 1.22.1
```

真机手测：窗口重建（切换嵌入/浮动、重启 Explorer）、副屏热插拔、不同 DPI 缩放、
拖动图标使空闲区变化（应 Move/Resize 而非重建）、侧边任务栏、动画与手势回归。

## 当前进度（2026-12-10）

- ✅ 第 1 轮：`WindowHost` 已抽取（v1.22.1），`TaskbarPane` 只留帧内容与节拍；
- ✅ 铺垫：`FrameClock`（帧时钟）、`RepaintPolicy`/`AnimationPolicy`/`FramePacing`（帧决策）、
  `FrameStats`、`PushPolicy`/`PushRenderer`、`GestureActionResolver`、`DirtyRegion` 均已独立；
- ⬜ 第 2 轮（未开始）：`FrameLoop` 抽取——把 `TaskbarPane.loop()` 的帧构建与绘制编排整体迁出。
  注意：`loop()` 与剩余状态（surfaceFade、lastContent、push 状态、frameStats、宿主回调）
  高度耦合，迁移需要同时搬状态，属于高风险批次，建议独立会话完成并跑像素基线。
