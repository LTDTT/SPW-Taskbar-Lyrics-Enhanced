# 测试与验证

> 这份文档说明「改渲染之后，怎么在机器上验证没有改坏东西」。
> 背景：本项目在 v1.2.3–v1.2.31 期间，多次修复（重影、抽搐、卡顿）最后整体回退——
> 因为当时只有「人眼在真机上看」这一道关。下面的三层验证就是为了不再重演。

## 三层验证

| 层 | 位置 | 跑在哪 | 抓什么 |
|---|---|---|---|
| 单元测试 | `src/test/...`（207 项） | **CI** | 解析、时间轴、选行、配置、编码、容器、文档一致性 |
| 结构不变量 | `render/RendererInvariantTest` | **CI** | 几何/层级：扫描边界、封面占位、阴影方向、背景收缩 |
| 像素基线 | `render/RenderGoldenTest` + `resources/golden/*.png` | 本机（需同款字体） | 抗锯齿、渐变、转场落点这类"只差一两个像素"的回归 |

## 结构不变量（CI 可跑，推荐每次都跑）

```powershell
.\gradlew.bat test --tests "*RendererInvariantTest*"
```

它们不依赖字体，原理是**两次渲染求差集**：

- 逐字扫描：25% 与 75% 两个进度的差集，左/右缘应分别落在行宽的 ~25% / ~75%；
- 封面占位：把封面换成**全透明**图（占布局、不产生墨迹），文字左缘应右移 `封面边长 + 间距`；
- 阴影：打开阴影后差集应主要落在文字**下方**（上方外扩不超过模糊半径）；
- 背景收缩：短歌词时胶囊宽度应明显小于画布。

## 像素基线（本机，改渲染后跑一次）

```powershell
# 校验（基线已提交）
$env:GOLDEN="1"; .\gradlew.bat test --tests "*RenderGoldenTest*"

# 确认观感改动是预期的之后，重新生成基线
.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true
```

**为什么默认不在 CI 跑**：基线是逐像素比对，渲染结果由**具体字体**决定。
CI 机器上的字体与作者机器不同，比对必然全红——那不是回归，是误报。
要让它进 CI，需要把字体随测试资源打包（思源黑体是 OFL，可再分发）；这是一项
明确的待办，而不是技术障碍。

容差：单通道 ≤2 视为预乘/反预乘往返的量化噪声；超过阈值的像素必须 ≤8 个
（当前实测 0~5 个，都是极端窄背景下的边缘像素）。真正的错位/重影会成百上千个像素超阈值。

## 探针（历史说明）

`docs/DESIGN.md` 引用了十几个 `tools/probe/*.java` 探针（`RenderProbe`、`PerfProbe`、
`TransitionProbe` …）。它们是**作者本地的验证工具，从未进仓库**，`.gitignore` 里
却留着 `tools/probe/out/`。现在这些探针的能力被上面两层替代：

- 「几何/层级对不对」→ `RendererInvariantTest`；
- 「某个具体进度的动画画得对不对」→ `RenderGoldenTest` 里由 `LineTransition` 子类
  钉住进度的场景；
- 「性能有没有退化」→ 用临时探针测完即弃（v1.2.36 的拖动耗时就是这样测的），
  结论写进 `RELEASE-NOTES.md`。

如果将来要把性能也纳入机器验证，做法是：在 `RendererInvariantTest` 里加
「同一帧重复绘制 N 次的中位耗时不超过阈值」，阈值取宽松值（例如 3ms），
用来抓数量级退化，不抓小幅波动。

## 配置契约

`config/PreferenceConfigContractTest` 解析 `preference_config.json`，断言
「界面上的每个滑块都登记在 `PluginSettings.NUMERIC_KEYS` 里、范围一致、输入框有默认值、
键前缀与所在文件一致」。`viz.bars` 当年漏登记（浮点长期留在盘上）就是靠它兜住的。
