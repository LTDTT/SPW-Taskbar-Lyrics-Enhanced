package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.AppLanguage
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricSourcePreference

/**
 * 渲染设置的**不可变快照**。
 *
 * 每次重绘前取一次快照，避免绘制过程中用户改配置导致半新半旧的状态。
 * 字段语义与命名尽量对齐 TaskbarLyrics（ANYNC）的 AppSettings，
 * 便于对照它的界面与文档。
 */
data class RenderSettings(

    // ── 通用 ─────────────────────────────────────────────────────────────
    /**
     * 总开关。关掉后不创建任何窗口。
     *
     * 界面上不再暴露：不想用时在工坊里停用/卸载插件就行，多一个开关只是多一层
     * 容易忘的中间态。恒为 `true`。
     */
    val enabled: Boolean = true,

    /**
     * true = 嵌进任务栏（默认）；false = 独立置顶浮条。
     *
     * 界面上不再暴露「显示方式」，恒为 `true`；字段留着是为了让渲染器的分支读起来有名字。
     */
    val embed: Boolean = true,

    /** 在任务栏空闲区里的水平锚点。 */
    val anchor: TaskbarAnchor = TaskbarAnchor.CENTER,

    /** 无播放（或没有歌词）时隐藏，不占任务栏。 */
    val autoHideWhenNoPlayback: Boolean = true,

    /** 播放纯音乐等没有歌词的曲目时，显示封面与「无歌词」提示（默认开）。 */
    val showNoLyricsHint: Boolean = true,

    /** 逐字节奏自适应：按歌曲密度校准逐字推进（false = 静态 700ms/字 模型）。 */
    val adaptiveWordTiming: Boolean = true,

    /**
     * 显隐时是否播放淡入淡出。
     *
     * 时长与位移写死，跟原版 `.lyrics-layer` 一致：300ms、上移 2px、
     * `cubic-bezier(0.2, 0.9, 0.1, 1)`（见 [SurfaceFade]）。
     * 关掉就是直接出现 / 直接消失。
     *
     * 界面上不再暴露开关，恒为 `true`；字段留着是为了让渲染器的分支读起来有名字。
     */
    val animateAutoHide: Boolean = true,

    /** 水平微调，逻辑像素。 */
    val xOffset: Int = 0,

    /** 垂直微调，逻辑像素。 */
    val yOffset: Int = 0,

    // ── 显示 ─────────────────────────────────────────────────────────────
    /** 占空闲区宽度的百分比。当 [fixedWidthDp] 为 0 时生效。 */
    val widthPercent: Int = 100,

    /**
     * 固定窗口宽度（逻辑像素）。0 表示不启用。
     *
     * 对齐原版 TaskbarLyrics 的 `WindowWidth`（默认 420 DIP）——它的窗口宽度是**绝对值**，
     * 不是占满任务栏空闲区；超出空闲区后继续变宽，最多铺满整条任务栏（窗口点击穿透）。
     */
    val fixedWidthDp: Int = 0,

    /** 整体布局缩放百分比（字号、封面、内边距一起缩放）。 */
    val layoutScalePercent: Int = 100,

    /**
     * 第二行内容来源。
     *
     * 默认 [SecondLineMode.AUTO]，与原版配置一致：原版 `ShowLyricTranslation = true`，
     * 有翻译就显示翻译，没有就把下一句当「翻译占位」显示（透明度更低的那一档）。
     */
    val secondLine: SecondLineMode = SecondLineMode.AUTO,

    /**
     * 换行时是否播放滚动过渡。
     *
     * 时长与曲线是写死的，跟原版一致：单行 560ms、翻译对 760ms、
     * `cubic-bezier(0.22, 0.72, 0.24, 1)`（见 [LineTransition]）。
     * 关掉就是原版的 `reducedMotion` 分支——直接换文本，不做动画。
     * 它是系统「减少动效」的总开关；用户档位见 [lineChangeAnimation]。
     */
    val animateLineChange: Boolean = true,

    /** 换句动画档位：标准（560/760ms）/ 快速（约一半时长）/ 关闭（瞬切）。 */
    val lineChangeAnimation: LineChangeAnimation = LineChangeAnimation.NORMAL,

    /**
     * 行切换动画的帧率。
     *
     * 默认 [AnimationFrameRate.AUTO]：跟着主显示器的刷新率走（DWM 按 vsync 合成，
     * 画得比刷新率更快没有意义，画得比它慢才会掉帧）。原版是 Chromium 合成器，
     * 天然就是这条节奏。
     *
     * 帧预算之外还有一件事更关键：Windows 默认定时器粒度是 15.625ms，
     * `sleep(16)` 会被向上取整到 31.25ms，60fps 直接变 32fps 且抖动剧烈。
     * 动画期间会调 `timeBeginPeriod(1)` 把粒度压到 1ms（见 [Win32] 与 `setHiResTimer`）。
     *
     * 界面上不再暴露选择，恒为 [AnimationFrameRate.AUTO]。
     */
    val animationFrameRate: AnimationFrameRate = AnimationFrameRate.AUTO,

    /**
     * 低性能模式：把"持续开销"压下去（低配机/省电）。
     *
     * 只改**怎么画**，不改**画什么**：
     * - 动画帧率封顶 30fps（省掉每帧的推图与合成）；
     * - 帧尾不再自旋收尾（那 1ms 自旋只对 60fps 以上的对齐有意义）；
     * - 封面换图不做交叠淡化（省掉 250ms 的双层绘制）；
     * - 「背景随歌词收缩」直接贴到目标宽度，不做 120ms 平滑。
     *
     * 文字、颜色、排版、逐字高亮都不受影响。
     */
    val lowPerformance: Boolean = false,

    /**
     * 开启罗马音时，右侧译文与左侧「罗马音+原文」之间的横向间距。
     *
     * 单位是主行字号的百分比：0 = 贴着，100 = 一个字宽。默认 40。
     */
    val translationGapPercent: Int = 40,

    /**
     * 日语罗马音：以**注音**形式画在原文对应字的上方。
     *
     * - [RomajiMode.OFF]：不显示（默认）
     * - [RomajiMode.ON]：假名（逐字单元）上方逐字标注罗马音
     *
     * 汉字读音插件拿不到（宿主 SPW 1.20.0 EA 的罗马音来自它自己的读音库，
     * API 只暴露 `pureMainText` / `pureSubText`），所以**只标注假名单元**，
     * 汉字不标注——这样不会出现「汉字上面又标一遍汉字」或半吊子混排。
     */
    val romajiMode: RomajiMode = RomajiMode.OFF,

    // ── 排版 ─────────────────────────────────────────────────────────────
    val fontFamily: String = DEFAULT_FONT_FAMILY,

    /** 字号，逻辑像素（96 DPI 下）。 */
    val fontSize: Float = 14f,

    /** 是否加粗。 */
    val bold: Boolean = true,

    /**
     * 文字抗锯齿的 gamma 补偿，百分比（100 = 不补偿）。
     *
     * Java2D 用**线性混合**做文字抗锯齿，而 Chromium / DirectWrite 用 **gamma 校正混合**，
     * 深色背景上的浅色文字后者明显更"实"。以本机 Edge 无头渲染同款 CSS 作基准，
     * 实测同一款字、同一句话（「微带着后悔」）：
     *
     * | 渲染路径 | 归一墨量 | 笔画均值 |
     * | --- | --- | --- |
     * | Chromium 无头（原版渲染路径） | 1194.2 | 5.92px |
     * | Java2D 不补偿（100）          | 1124.2 | 5.53px |
     * | Java2D 120                    | 1165.8 | 5.92px |
     * | Java2D 130（默认）            | 1183.5 | 5.99px |
     * | Java2D 135                    | 1192.3 | 6.03px |
     *
     * 取 130：归一墨量与笔画宽度都落在参考值 1% 以内。
     * 注意口径要一致——上面都是**整行已唱**（0.886）下测的；
     * 拿半行已唱去比整行，未唱档 0.588 会把均值拉下来，得出"细 20%"的假结论。
     */
    val textGammaPercent: Int = 130,

    /** 主行文本对齐。默认左对齐，与原版 `LyricsTextAlignment.Left` 一致。 */
    val textAlign: TextAlign = TextAlign.LEFT,

    /** 逐字扫描高亮；关闭则退化为整行匀速扫描。 */
    val wordScanning: Boolean = true,

    /** 歌词时间偏移，毫秒。负=提前，正=延后。 */
    /** 歌词偏移（逐字节奏自适应开启时不生效，见 [effectiveLyricOffsetMs]）。 */
    val lyricOffsetMs: Int = 0,

    /**
     * 逐字提前量（毫秒）：只作用于逐字/扫描高亮的进度，不改换句、不改歌词时间轴。
     * 正值 = 提前亮，负值 = 延后；默认 0。
     */
    val wordLeadMs: Int = 0,

    /**
     * 歌词来源优先级（内嵌标签 / 同名 .lrc 谁先）。
     *
     * 渲染器不直接用它——解析发生在 [io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore]
     * 的 IO 线程上，那里读的是同一个枚举的 volatile 副本（由 snapshot 同步）。
     * 放在这里是为了让设置有一份统一的快照，诊断输出也能带上。
     */
    val lyricSourcePreference: LyricSourcePreference =
        LyricSourcePreference.AUTO,

    // ── 外观 ─────────────────────────────────────────────────────────────
    val foregroundMode: ForegroundMode = ForegroundMode.SYSTEM,

    /** 自定义前景色，#RRGGBB 或 #AARRGGBB。仅 foregroundMode=CUSTOM 时使用。 */
    val foregroundColor: String = "#FFFFFF",

    /**
     * 是否绘制背景底。
     *
     * 默认**关**，与原版 TaskbarLyrics 的 `ShowBackground = false` 一致——
     * 歌词是直接浮在任务栏上的。
     */
    val showBackground: Boolean = false,

    /** 背景不透明度，0..100。 */
    val backgroundOpacity: Int = 55,

    /** 背景颜色。原版用 rgb(18,18,24)。 */
    val backgroundColor: String = "#121218",

    val showBorder: Boolean = false,

    val showTextShadow: Boolean = true,

    /** 背景圆角，逻辑像素。原版 `BaseSurfaceRadius = 8`。 */
    val cornerRadius: Int = 8,

    /** 背景（内容盒）宽度，窗口宽度的百分比；100 = 铺满（原样）。 */
    val bgWidthPercent: Int = 100,

    /** 背景（内容盒）高度，自动高度的百分比；100 = 原样。 */
    val bgHeightPercent: Int = 100,

    // ── 封面 ─────────────────────────────────────────────────────────────
    val showCover: Boolean = true,

    /** 封面边长，逻辑像素。 */
    /** 封面大小：背景（内容盒）高度的百分比；100 = 与盒等高。 */
    val coverSizePercent: Int = 80,

    /** 封面与歌词的间距，逻辑像素。 */
    val coverGap: Int = 8,

    /**
     * 封面圆角**半径**，封面边长的百分比（0~50，50 = 正圆）。
     *
     * 旧版是逻辑像素——半径超过封面边长一半就饱和，滑块后半段无效。
     * 百分比永远有效，并跟着封面大小走。
     */
    val coverRadiusPercent: Int = 18,

    val coverSide: CoverSide = CoverSide.LEFT,

    // ── 副屏 ─────────────────────────────────────────────────────────────
    /**
     * 是否在副屏（多显示器）任务栏上显示。
     *
     * 主屏不受影响；关闭后副屏窗格会把自己的窗口淡出收掉，不再占用任务栏。
     */
    val secondaryEnabled: Boolean = true,

    /** 副屏的显示位置；[SecondaryAnchorMode.FOLLOW] = 与主屏 [anchor] 一致。 */
    val secondaryAnchor: SecondaryAnchorMode = SecondaryAnchorMode.FOLLOW,

    /** 副屏额外水平微调，**叠加**在 [xOffset] 之上（0 = 与主屏一致）。 */
    val secondaryXOffset: Int = 0,

    /** 副屏额外垂直微调，**叠加**在 [yOffset] 之上（0 = 与主屏一致）。 */
    val secondaryYOffset: Int = 0,

    /** 插件文本语言（提示/状态/无歌词提示等）。不影响渲染。 */
    val language: AppLanguage = AppLanguage.SYSTEM,

    // ── 音频可视化小组件 ─────────────────────────────────────────────
    /**
     * 是否在任务栏歌词里显示 4 根迷你频谱条。
     *
     * 数据源为**模拟律动**（真实频谱需 WASAPI 回环捕获，Java 侧不可用），
     * 见 [SimulatedVizSource]；渲染与配置已为真实音频源预留接口。
     */
    val vizEnabled: Boolean = false,

    /** 频谱条在歌词窗口里的位置：封面与歌词中间 / 最左端 / 最右端。 */
    val vizSlot: VizSlot = VizSlot.COVER_TEXT,

    /** 灵敏度百分比，50..200。 */
    val vizSensitivity: Int = 100,

    /** 组件整体缩放百分比，50..200。 */
    val vizSizePercent: Int = 100,

    /** 配色模式：跟随主题 / 渐变 / 自定义。 */
    val vizColorMode: VizColorMode = VizColorMode.THEME,

    /** 自定义颜色 #RRGGBB / #AARRGGBB，仅 [VizColorMode.CUSTOM] 生效。 */
    val vizColor: String = "#4CC2FF",

    /** 背景随歌词长度收缩（内容装得下就用小盒）。 */
    val bgShrink: Boolean = true,

    /** 实时音频频谱（WASAPI 回环助手）；不可用时自动回落模拟律动。 */
    val vizLive: Boolean = true,

    /** 频谱条数量（1..9，CAVA 式可变柱数）。 */
    val vizBars: Int = 4,

    /** 点击切换总开关；手势开启时点击仍可用（短按=点击，拖动=手势）。 */
    val clickEnabled: Boolean = true,

    /** 手势切换总开关。 */
    val gestureEnabled: Boolean = false,

    /** 水平拖动多少像素才算手势。 */
    val gestureThresholdPx: Int = 60,

    /** 向右滑执行的动作（默认上一首：内容跟着手指往右滑出）。 */
    val swipeRight: ClickAction = ClickAction.PREVIOUS,

    /** 向左滑执行的动作（默认下一首：内容跟着手指往左滑出）。 */
    val swipeLeft: ClickAction = ClickAction.NEXT,

    /** 向上滑执行的动作（默认下一首）。垂直拖动只在这些动作里生效。 */
    val swipeUp: ClickAction = ClickAction.NEXT,

    /** 向下滑执行的动作（默认上一首）。 */
    val swipeDown: ClickAction = ClickAction.PREVIOUS,

    /** 左右滑动切歌的过渡动画样式（垂直拖动固定用上推）。 */
    val swipeAnimation: SwipeAnimation = SwipeAnimation.SLIDE,

    /** 点击封面时执行的动作（none = 不响应，窗口保持点击穿透）。 */
    val clickCover: ClickAction = ClickAction.NONE,

    /** 点击歌词文字区域时执行的动作。 */
    val clickText: ClickAction = ClickAction.NONE,

    /** 点击频谱区域时执行的动作。 */
    val clickViz: ClickAction = ClickAction.NONE,

    /** 频谱样式：圆角柱 / 药丸 / 圆点 / 上下分离双柱。 */
    val vizStyle: VizStyle = VizStyle.BARS,

    /** 柱宽百分比（60..200，相对默认 3:5 的柱宽:间距）。 */
    val vizBarWidthPercent: Int = 100,

    /** 峰值帽（柱顶细亮片，重力回落）。 */
    val vizPeakCaps: Boolean = true,

    /** 频谱条辉光效果（图一是扁平无辉光，默认关；想要光晕可开）。 */
    val vizGlow: Boolean = false
) {
    /**
     * 实际生效的动画帧率。
     *
     * 正常模式按用户在 [animationFrameRate] 里选的档位（AUTO = 跟随屏幕刷新率）；
     * 低性能模式再封顶 30fps。
     */
    /**
     * 点击歌词区域实际执行的动作。
     *
     * - 手势开启：短按歌词**始终**是「暂停 / 继续」——这是手势模式的一部分，
     *   不受「启用点击切换」影响（否则开了手势又关点击，就没有点按暂停可用了）；
     *   若点击开关打开且用户单独配了歌词动作，按配置走。
     * - 手势关闭：完全由点击总开关控制。
     */
    fun effectiveClickText(): ClickAction = when {
        !gestureEnabled -> if (clickEnabled) clickText else ClickAction.NONE
        clickEnabled && clickText != ClickAction.NONE -> clickText
        else -> ClickAction.PLAY_PAUSE
    }

    /** 点击封面实际执行的动作（受点击总开关控制）。 */
    fun effectiveClickCover(): ClickAction = if (clickEnabled) clickCover else ClickAction.NONE

    /** 点击频谱实际执行的动作（受点击总开关控制）。 */
    fun effectiveClickViz(): ClickAction = if (clickEnabled) clickViz else ClickAction.NONE

    fun effectiveFrameRate(refreshHz: Int): Int {
        val selected = animationFrameRate.fps(refreshHz)
        return if (lowPerformance) minOf(30, selected) else selected
    }

    /** 只覆盖字体族名，供探针做字体对照。 */
    fun withFontFamily(family: String): RenderSettings = copy(fontFamily = family)

    /** 只覆盖文字 gamma 补偿，供探针做"补偿前/后"的同帧对照。 */
    fun withTextGamma(percent: Int): RenderSettings = copy(textGammaPercent = percent)

    /** 只覆盖文字阴影开关，供探针量「纯字形」的墨迹质心时排除阴影干扰。 */
    fun withTextShadow(enabled: Boolean): RenderSettings = copy(showTextShadow = enabled)

    /** 只覆盖封面开关，供探针测单帧耗时分解时排除贴图成本。 */
    fun withShowCover(enabled: Boolean): RenderSettings = copy(showCover = enabled)

    /** 只覆盖逐字扫描开关。 */
    fun withWordScanning(enabled: Boolean): RenderSettings = copy(wordScanning = enabled)

    /**
     * 只覆盖「显隐是否放动画」。
     *
     * 关掉之后应当恢复成**直接出现 / 直接消失**，探针用它当对照组：
     * 同一套波形的另一半，能证明 300ms 的等待确实是这段动画带来的，
     * 而不是单纯的停工延迟。
     */
    fun withAnimateAutoHide(enabled: Boolean): RenderSettings = copy(animateAutoHide = enabled)

    /**
     * 副屏窗格使用的**有效设置**：显示位置与微调按「副屏」组覆盖，其余与主屏一致。
     *
     * 微调不是替换而是叠加（副屏微调 = 主屏微调 + 副屏微调），
     * 这样「整屏一起挪一点」和「只挪副屏」都能表达。
     */
    fun forSecondaryPane(): RenderSettings = copy(
        anchor = when (secondaryAnchor) {
            SecondaryAnchorMode.FOLLOW -> anchor
            SecondaryAnchorMode.LEFT -> TaskbarAnchor.LEFT
            SecondaryAnchorMode.CENTER -> TaskbarAnchor.CENTER
            SecondaryAnchorMode.RIGHT -> TaskbarAnchor.RIGHT
        },
        xOffset = xOffset + secondaryXOffset,
        yOffset = yOffset + secondaryYOffset
    )

    /**
     * 影响窗口几何的字段集合。
     * 变化时重算窗口位置与尺寸（Move/Resize），不需要重建窗口。
     */
    fun geometryKey(taskbarHandle: Long, dpi: Int, taskbarHeight: Int): String =
        "$enabled|$embed|$anchor|$widthPercent|$fixedWidthDp|$layoutScalePercent|" +
            "$xOffset|$yOffset|$dpi|$taskbarHeight|$taskbarHandle"

    companion object {
        /**
         * 默认字体。原版 TaskbarLyrics 打包并默认使用「Source Han Sans SC」（思源黑体）。
         * 本机若装有同名或同族字体就直接用，否则 `LyricsPainter` 会按候选顺序回退。
         */
        const val DEFAULT_FONT_FAMILY = "MiSans VF"
    }
}

enum class TaskbarAnchor {
    /** 最左侧的空闲段 */
    LEFT,

    /** 最靠近屏幕中心的空闲段 */
    CENTER,

    /** 最右侧的空闲段 */
    RIGHT
}

enum class SecondLineMode {
    /** 只显示一行 */
    NONE,

    /**
     * 第二行显示下一句歌词。
     *
     * 等价于原版在「整首没有翻译」时的 SINGLE 布局：
     * `.next-line { color: var(--secondary) 0.60; opacity: 0.72 }`。
     */
    NEXT,

    /**
     * 第二行显示翻译。
     *
     * 对应原版的翻译模式（`TRANSLATION_PAIR` 布局）：**只取本句翻译，不回落成下一句**
     * （`app.js`: `visibleSecondary = 翻译模式 ? currentTranslation : next`）。
     * 本句没有翻译时渲染成 `…` 占位，透明度 0.70 × 0.55。
     */
    TRANSLATION,

    /**
     * 自动：完全复刻原版 `translationMode = ShowLyricTranslation && HasTrackTranslation` 的行为。
     *
     * 1. 本句有翻译 → 显示译文
     * 2. 整首有翻译、但本句没有（内嵌 LRC 里通常写成 `[mm:ss.xx]//`）→ 显示 `…` 占位
     * 3. 整首都没有翻译 → 显示下一句
     *
     * 这是默认值。你的音乐库 294 首里 18 首是双语歌词，其余走第 3 条。
     */
    AUTO
}

enum class TextAlign {
    LEFT, CENTER, RIGHT
}

/**
 * 行切换动画的帧率档位。
 *
 * [AUTO] 是默认，也是最接近原版的选择：Chromium 的合成器跟着 vsync 走，
 * 我们照着主显示器刷新率定帧预算，就能拿到和它一样的中间帧数量。
 */
enum class AnimationFrameRate {

    /** 跟随主显示器刷新率（60Hz 屏 = 60fps，560ms 的滚动有 34 帧）。 */
    AUTO,

    /** 30fps。最省电，但滚动只有 17 帧，能看出台阶。 */
    FPS_30,

    /** 固定 60fps。 */
    FPS_60,

    /** 固定 120fps。高刷屏上更顺，代价是过渡期间多烧一点 CPU。 */
    FPS_120;

    /** 解析成具体帧率；[AUTO] 传入实测刷新率。 */
    fun fps(refreshHz: Int): Int = when (this) {
        AUTO -> refreshHz.coerceIn(24, 240)
        FPS_30 -> 30
        FPS_60 -> 60
        FPS_120 -> 120
    }

    companion object {
        fun of(value: String?): AnimationFrameRate = when (value?.trim()?.lowercase()) {
            "30" -> FPS_30
            "60" -> FPS_60
            "120" -> FPS_120
            else -> AUTO
        }

        /** 写回配置用的值（与 preference_config.json 的 entry_values 一致）。 */
        fun configValue(rate: AnimationFrameRate): String = when (rate) {
            AnimationFrameRate.AUTO -> "auto"
            AnimationFrameRate.FPS_30 -> "30"
            AnimationFrameRate.FPS_60 -> "60"
            AnimationFrameRate.FPS_120 -> "120"
        }
    }
}

/** 换句/切句的滚动过渡档位。 */
enum class LineChangeAnimation {
    /** 原版时长：单行 560ms、翻译对 760ms。 */
    NORMAL,

    /** 快速：原版时长的一半。 */
    QUICK,

    /** 关闭：立即切换，不播滚动过渡（系统「减少动效」开启时始终按此处理）。 */
    OFF;

    val durationScale: Double
        get() = when (this) {
            NORMAL -> 1.0
            QUICK -> 0.5
            OFF -> 0.0
        }

    companion object {
        fun of(value: String?): LineChangeAnimation = when (value?.trim()?.lowercase()) {
            "quick" -> QUICK
            "off" -> OFF
            else -> NORMAL
        }

        fun configValue(v: LineChangeAnimation): String = when (v) {
            NORMAL -> "normal"
            QUICK -> "quick"
            OFF -> "off"
        }
    }
}

/** 日语罗马音的显示方式（注音式，标在假名上方）。 */
enum class RomajiMode { OFF, ON }

enum class ForegroundMode {
    /** 跟随系统明暗主题 */
    SYSTEM,

    /** 深色文字（浅色任务栏） */
    DARK,

    /** 浅色文字（深色任务栏） */
    LIGHT,

    /** 使用自定义颜色 */
    CUSTOM,

    /** 封面莫奈取色（歌词色由封面主色相派生）。 */
    MONET,

    /** 渐变莫奈：歌词按封面色阶横向渐变。 */
    MONET_GRADIENT
}

enum class CoverSide {
    LEFT, RIGHT
}

/** 副屏的显示位置模式；FOLLOW 表示跟随主屏。 */
enum class SecondaryAnchorMode {
    /** 跟随主屏的 [TaskbarAnchor] 设置。 */
    FOLLOW,

    LEFT,

    CENTER,

    RIGHT
}

enum class VizSlot { COVER_TEXT, LEFT_EDGE, RIGHT_EDGE }

/** 点击任务栏歌词区域可以触发的播放动作。 */
enum class ClickAction {
    /** 不响应（窗口保持点击穿透） */
    NONE,

    /** 暂停 / 继续播放 */
    PLAY_PAUSE,

    /** 上一首 */
    PREVIOUS,

    /** 下一首 */
    NEXT
}

/** 频谱条的形态。 */
enum class VizStyle {
    /** 圆角柱：现在的默认样式。 */
    BARS,

    /** 药丸：更宽、完全圆头。 */
    PILLS,

    /** 圆点：一列小圆点随音量点亮。 */
    DOTS,

    /** 上下分离双柱（旧样式，仅兼容已有配置，设置页不再提供）。 */
    SPLIT,

    /** 波形：把各柱电平连成一条平滑折线，下方带淡填充。 */
    WAVE
}

/** 切歌手势的过渡样式。 */
enum class SwipeAnimation {
    /** 水平推屏（默认，旧行为）。 */
    SLIDE,

    /** 交叉淡化。 */
    FADE,

    /** 缩放淡入。 */
    ZOOM,

    /** 上推（旧内容向上移出，新内容从下方推入）。 */
    SLIDE_UP
}

enum class VizColorMode { THEME, GRADIENT, COVER, MONET, MONET_GRADIENT, CUSTOM }

/**
 * 实际生效的歌词偏移（毫秒）。
 *
 * 「逐字节奏自适应」开启时恒为 0：自动适配已经按歌曲节奏对齐了时间轴，
 * 用户的手动偏移只会和它打架（约定：自适应开启即禁用「歌词偏移」设置）。
 * 关闭自适应后偏移原样生效。
 *
 * ⚠️ v1.2.32 曾按"两者正交"改成始终生效，真机验证后**回退**：
 * 用户明确要求自适应开启时由自适应接管、不被手动偏移覆盖。
 * 若将来要再放开，务必同步改 `AdaptiveOffsetGateTest` 与两处设置说明文案。
 */
fun effectiveLyricOffsetMs(s: RenderSettings): Int = if (s.adaptiveWordTiming) 0 else s.lyricOffsetMs