# 架构说明

> 面向维护者：各模块职责、数据流，以及改哪里最安全。

## 组件

| 组件 | 职责 | 测试 |
|---|---|---|
| `TaskbarLyricsPlugin` | 插件入口：启动顺序（配置迁移 → 字体预加载 → attach）、宿主回调转 LyricsStore | 启动顺序回归 |
| `PluginRuntime` | 生命周期、每屏渲染器、配置快照与轮询、诊断出口 | 配置契约测试 |
| `LyricsStore` | 播放状态、位置时钟、歌词来源与解析结果、换曲状态机 | 位置时钟/暂停/换曲测试 |
| `FrameLoop`（`FrameLoop.kt`） | 每屏帧循环：帧构建、换句/推屏/显隐时间线、帧节拍、状态文本 | 渲染结构不变量/像素基线 |
| `FrameClock` | 帧等待/提前唤醒/停止广播（代际失效立即退出、最后 1ms 自旋） | 并发测试 |
| `RepaintPolicy` / `AnimationPolicy` / `FramePacing` / `VisibilityPolicy` | 静止帧跳过、是否动画中、下一帧预算与 vblank、透明度/绘制分支决策（纯函数） | 有 |
| `WindowHost` | 每个窗格的窗口生命周期：任务栏认领与扫描、几何计算（`Geometry`）、建窗/重建/拆除、画布与推帧、消息泵、点击监听线程启停 | 无（需要 Win32，靠真机回归） |
| `ClickWatcher` | 指针轮询、全屏/窗口守卫、点击与水平/垂直手势识别 | 指针守卫/手势测试 |
| `GestureActionResolver` | 手势方向 → 动作 + 推屏方向 + 动画样式（纯函数） | 有 |
| `PushPolicy` | 推屏状态机决策：起始条件、甩动阶段、进度、样式兜底（纯函数） | 有 |
| `PushRenderer` | 推屏绘制：旧页面快照、甩动反馈、四种动画合成、离屏图生命周期 | 快照/生命周期测试 |
| `LyricsPainter` | 歌词绘制：布局、掩膜缓存、扫描/强调、脏区绘制、命中区域 | 渲染结构/像素基线 |
| `PaneText` | 状态栏文本：窗格标签与「嵌入/浮动 + 槽位 + DPI」描述（纯函数） | — |
| `VizSource` / `SpectrumCapture` | 频谱采集（WASAPI 回环）与柱状绘制 | 频谱样式测试 |
| `config/*` | 配置读取、版本迁移、改名映射、主题预设、备份 | 契约/迁移/主题测试 |

窗口与几何的边界、迁移前后对照与时序见 [refactor/windowhost.md](refactor/windowhost.md)；
帧循环拆分、当前组件清单与后续可选项见 [refactor/state.md](refactor/state.md)。

## 一帧的数据流

```
宿主回调 ──► LyricsStore（播放状态/位置/歌词）
                 │ contentSnapshot()
                 ▼
FrameLoop.buildFrame ──► LyricsFrame + key
                 │
                 ├─ advance() 决定是否起换句过渡（LineTransition）
                 ├─ PushPolicy 决定推屏状态（NUDGE → PUSH）
                 ├─ PushRenderer 合成动画帧（快照/甩动/四种样式）
                 └─ LyricsPainter 绘制（稳定帧可走脏区）
                 ▼
WindowHost.pushFrame ──► TaskbarLayerWindow.pushFrame（UpdateLayeredWindow，窗口 alpha 交给 DWM）
```

窗口本身由 `WindowHost` 管：外环 `scan()` 认领任务栏并算初始几何，`reopen()` 建窗
（重建也只有这一条路），内环 `relayout()` 只做 Move/Resize（不重建窗口），
`dismiss()` 负责「淡出 → 销毁」。

## 推屏动画状态机

```
IDLE ──(手势请求)──► NUDGE（甩动反馈，等新歌）
                         │ PushPolicy.nudgeStep
                         ├─ 新歌到达且甩动结束 ──► PUSH（PushRenderer 合成，420ms）
                         └─ 超时 / 歌曲未变 / 画面淡出 ──► IDLE
PUSH ──(进度到 1.0)──► IDLE（记录 nextPushOldKey，供排队推屏）
```

- 请求在手势线程写入（volatile，先 key 后样式后方向），渲染线程消费；
- 推屏忙时请求保留，动画结束从「画布上停留的歌曲」接着推下一段；
- 推屏开始只释放甩动临时图，**旧快照必须保留**给合成（v1.21.2 回归点）。

## 改动指引

| 想改什么 | 建议动哪里 |
|---|---|
| 手势灵敏度/识别 | `PointerGesture`（纯状态机）+ `ClickWatcher` 阈值 |
| 动作映射 | `GestureActionResolver` |
| 推屏开始/结束时机 | `PushPolicy`（补时序测试） |
| 动画样式与合成 | `PushRenderer`（保持快照生命周期：`releaseTemp` vs `release`） |
| 窗口生命周期/几何/任务栏认领 | `WindowHost`（`scan`/`reopen`/`relayout`/`dismiss`，方案见 [refactor/windowhost.md](refactor/windowhost.md)） |
| 帧循环/动画时间线 | `FrameLoop`（`TaskbarRenderer.kt` 只剩门面 + `HiResTimer`） |
| 歌词排版/掩膜/强调 | `LyricsPainter` + `RendererInvariantTest` |
| 配置项 | `preference_config.json` + `PluginSettings.defaultSettingValues()`（两者必须一致，设置数量测试会校验） |

## 测试分层

1. **纯逻辑单测**：手势、推屏策略、位置时钟、配置迁移、主题；
2. **渲染结构不变量**：与字体无关的几何/层级断言，CI 必跑；
3. **像素基线**：`RenderGoldenTest` 使用内置 MiSans VF，CI 必跑（JDK 26 光栅化）；
4. **文档一致性**：测试数量、设置数量必须与代码一致。
