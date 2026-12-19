package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.LinearGradientPaint
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Point2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** 第二行是「哪种」内容——原版对这三种用了不同的透明度。 */
enum class SecondLineKind {
    /** 翻译行：foreground × 0.70 */
    TRANSLATION,

    /** 下一句歌词：foreground × 0.60 × 0.72 */
    NEXT,

    /** 没有翻译时把下一句当占位显示：foreground × 0.70 × 0.55 */
    PLACEHOLDER,

    /** 假名罗马音：比下一句亮一点、比译文暗一点 */
    ROMAJI
}

/** 一帧要画的内容。 */
data class LyricsFrame(
    val mainText: String,
    val secondText: String?,
    val cover: BufferedImage?,
    val cells: List<LyricCell>,
    val positionMs: Long,
    val lineStartMs: Long,
    val lineEndMs: Long,
    val secondKind: SecondLineKind = SecondLineKind.NEXT,
    /** 罗马音（画在主行**上方**）；null = 这一行不显示罗马音。 */
    val romajiText: String? = null,
    /** 罗马音的字级时间（与原文同一套时间戳），用于逐字扫描。 */
    val romajiCells: List<LyricCell> = emptyList(),
    /**
     * 封面所属的**作品身份**（歌曲 key）。
     *
     * 同一首歌重烘焙封面（拖动大小/圆角、换 DPI）时它不变——绘制端据此直接换图，
     * 不起交叉淡化；换歌时才变。null 时退回按位图对象身份判断（测试/探针用）。
     */
    val coverKey: String? = null
)

/** 一行文字排好版之后的**栅格化几何**（未做缩放/位移动画）。 */
private data class RowGeo(
    val text: String,
    val left: Int,
    val baseline: Int,
    val width: Int,
    val ellipsized: Boolean
)

/**
 * 某一瞬间要画的一行。
 *
 * `transform` 是这一行的**视觉变换**（缩放 + 位移），栅格化几何仍用未变换的
 * `left/baseline`——这样同一行在整个过渡期间只栅格化一次，后面每帧只是换个
 * 变换把缓存好的掩膜贴上去。
 */
internal class Row(
    val text: String,
    val font: Font,
    val left: Int,
    val baseline: Int,
    val width: Int,
    /** 未唱部分的合成 alpha。 */
    val unsungAlpha: Double,
    /** 已唱叠加层的 alpha；null = 这一行不做已唱扫描（第二行）。 */
    val overlayAlpha: Double?,
    /**
     * 扫描头的横坐标（相对行首，逻辑像素）。
     *
     * **必须是浮点**：原版的进度是连续量（`--word-scan-progress` 是百分比），
     * 取整之后又会被量化回「一次亮一个字」的台阶——这是这次要修的东西本身。
     */
    val sungPx: Double,
    val feather: Double,
    val transform: AffineTransform?,
    /** 阴影额外乘的系数：元素不透明度 / 0.98，离场时阴影要跟着一起淡。 */
    val shadowScale: Double,
        /** 长音强调：当前长音单元的 x 区间与呼吸强度（无强调时 amp=0）。 */
        val emphasisX0: Float = -1f,
        val emphasisX1: Float = -1f,
        val emphasisAmp: Float = 0f,
        /** 离场行（换句滚动时向上移出的旧行）：用严格视口裁剪，按原设计裁掉。 */
        val leaving: Boolean = false
)

/**
 * 掩膜缓存条目；阴影与掩膜同生命周期，懒生成。
 *
 * 掩膜图是**字形包围盒大小**（不再是整窗），`ox/oy` 是它左上角相对
 * `(行左缘, 基线)` 的偏移。贴图时用 `row.left + ox`、`row.baseline + oy` 定位，
 * 所以同一段文字在任何位置都能复用同一张掩膜。
 *
 * 阴影同理：`shadowOX/shadowOY` 是阴影图左上角相对 `(行左缘, 基线)` 的偏移
 * （已经把外扩的模糊半径算进去了）。
 */
private class MaskEntry(
    val mask: BufferedImage,
    val ox: Int,
    val oy: Int,
    val bw: Int,
    val bh: Int
) {
    var shadow: BufferedImage? = null
    var shadowOX: Int = 0
    var shadowOY: Int = 0
}

/**
 * 把一帧歌词画进 `TYPE_INT_ARGB_PRE` 位图。
 *
 * 这里所有透明度、间距、羽化值、字重补偿都是**逐项对着原版源码与本机 Chromium 实测**定的：
 * - `TaskbarLyrics.App/ForegroundColorPolicy.cs`    → 透明度体系与扫描叠加补偿公式
 * - `TaskbarLyrics.App/LyricsStyleScriptFactory.cs` → 注入给前端的实际样式值
 * - `Web/Lyrics/style.css` + `app.js`               → 字重、阴影、羽化宽度、两层结构、过渡曲线
 * - 本机 Edge 无头渲染同款 CSS                       → 字重基准
 *
 * 原版**没有任何字体描边**（全 CSS 无 `-webkit-text-stroke` / `paint-order`）。
 * 任何"字看起来被描了边"的现象都是实现走样的结果，不是设计。
 *
 * 绘制链路：先把一帧拆成若干「行」（[buildRows]），再统一画阴影、画文字。
 * 静止帧只有 1~2 行；行切换过渡期间最多 4 行（见 [LineTransition]）。
 */
class LyricsPainter {

    private data class FontKey(val family: String, val size: Float, val bold: Boolean)

    private data class BaseFontKey(val requested: String, val bold: Boolean)

    /**
     * 字形掩膜缓存键。
     *
     * ⚠️ **不含位置**。掩膜只存字形覆盖率，与它被贴到哪儿无关——位置由
     * [MaskEntry.ox]/[MaskEntry.oy] + 行几何在贴图时决定。
     *
     * 以前键里带着 `left/baseline/w/h`，后果是：封面变宽、背景收缩动画、
     * 拖任何会移动文字左缘的设置，**每一步都要重建整行掩膜**（整窗尺寸的
     * 位图 + 逐像素着色 + 阴影卷积），拖动时就是这么卡的。
     */
    private data class MaskKey(
        val text: String,
        val family: String,
        val size: Float,
        val bold: Boolean,
        val color: Int,
        val gamma: Int,
        val lightOnDark: Boolean,
        val layoutMilli: Int,
        val gradA: Int = 0,
        val gradB: Int = 0
    )

    private var availableFamilies: Set<String>? = null

    // ── 背景收缩的平滑动画状态（逐实例，每窗格一套）──
    private var shrinkW = 0.0
    private var shrinkLeft = 0.0
    private var shrinkLastNanos = 0L
    private var shrinkReady = false

    // 长音强调 x 区间的按行缓存（text+font 变了才算一次）
    private var emphText: String? = null
    private var emphFont: Font? = null
    private var emphX0 = IntArray(0)
    private var emphX1 = IntArray(0)

    private var accentSrc: BufferedImage? = null
    private var accentColor: Color? = null
    private var accentTones: Monet.Tones? = null

    /**
     * 本帧只重绘这个矩形（脏矩形重绘）；null = 整帧重绘。
     *
     * 逐字扫描 / 频谱这类只改动局部的内容，背景、封面可以保留上一帧的像素，
     * 不必整块重画。调用方必须保证"脏区之外的内容与上一帧一致"。
     */
    private var dirtyClip: java.awt.Rectangle? = null

    // 最近一帧各元素的矩形（脏区计算与命中判定共用）
    @Volatile private var lastBgRect: HitRect? = null
    @Volatile private var lastCoverRect: HitRect? = null
    @Volatile private var lastVizRect: HitRect? = null
    @Volatile private var lastTextRect: HitRect? = null

    internal fun lastBgRect(): HitRect? = lastBgRect
    internal fun lastCoverRect(): HitRect? = lastCoverRect
    internal fun lastVizRect(): HitRect? = lastVizRect
    internal fun lastTextRect(): HitRect? = lastTextRect

    /** 文字颜色过渡是否还在进行（边框/文字颜色都在变，需要整帧重绘）。 */
    internal fun hasPendingForegroundTween(): Boolean = fgFrom != null && fgFrom != fgTo

    /** 当前帧封面（供 resolveForeground/渐变掩膜取莫奈色，paint() 开头刷新）。 */
    private var frameCover: BufferedImage? = null

    // 文字前景色过渡：换歌时新封面可能还没解码完（frameCover=null），
    // 以前会直接回落到白色，表现为"切歌先白一下再变回取色"。
    // 这里保留上一次的取色结果，并在新封面到达后平滑过渡，不再闪白。
    private var fgFrom: Int? = null
    private var fgTo: Int? = null
    private var fgStartNanos = 0L

    /** 渐变掩膜端点（莫奈渐变用；0/0 = 关闭）。 */
    private var maskGradA = 0
    private var maskGradB = 0

    // 省略号的点宽/总宽按字体缓存：每帧都 stringWidth 是白费
    private var ellipsisFontSrc: Font? = null
    private var ellipsisFullW = 0
    private var ellipsisDotW = 0
    private var haloFontSrc: Font? = null
    private var haloFontCached: Font? = null
    // 墨迹中心相对「字形原点」的偏移：按 advance 宽度居中会让光晕偏右上（"." 的
    // 墨迹不在 advance 正中，放大 1.8 倍后偏差被放大），所以按视觉包围盒对齐。
    private var dotInkCenterX = 0.0
    private var dotInkCenterY = 0.0
    private var haloInkCenterX = 0.0
    private var haloInkCenterY = 0.0
    // 尾部进度按行做小幅回退抑制：位置时钟每 250ms 重同步一次，会让进度
    // 往回跳一小段，看起来就是省略号的点忽明忽暗（抽搐）。明显回退（拖动进度条）
    // 仍然接受新值。
    private val ellipsisPhaseState = HashMap<String, Double>()
    // 羽化带图层复用：宽高只在字号/DPI 变化时变，没必要每帧新建
    private var bandLayer: BufferedImage? = null
    private var bandGraphics: Graphics2D? = null
    private var lastPhasePositionMs = Long.MIN_VALUE

    // 截断行扫描比例的单调化状态（按行起始时间 key），以及用于识别「拖回进度」的位置
    private val scanClampState = HashMap<Long, Double>()
    private val scanEaseState = HashMap<Long, Double>()
    private var scanEaseNanos = 0L
    private var lastScanPositionMs = Long.MIN_VALUE

    /**
     * 是否有尚未收敛的内在动画（背景收缩平滑、取色过渡、封面交叉淡化）。
     *
     * 渲染循环的「静止帧跳过」必须把它算进去：否则画面内容不变时会被判定为静止，
     * 动画停在中途，表现为背景宽度/颜色卡在半路。
     */
    @Volatile
    private var pendingAnimation = false

    fun hasPendingAnimation(): Boolean = pendingAnimation

    /**
     * 手势推屏开始时调用：把「换歌类」内部动画直接归零。
     *
     * 推屏本身已经在做旧内容滑出/新内容滑入；如果再叠加封面交叉淡化、
     * 背景收缩平滑、封面取色过渡，画面上会同时出现两套"换歌"动作——
     * 旧封面在滑出、新内容里还在从旧封面慢慢淡化过来，看起来就是
     * 两首歌的封面和歌词不协调。
     */
    fun clearSongChangeAnimations() {
        coverCrossfade.reset()
        shrinkReady = false
        // 取色不归零：新歌封面可能还没解码完，保留旧色直到新色算出来，
        // 否则推屏第一帧会闪一下默认白。
        pendingAnimation = false
    }

    /** 上一帧各区域的位置（窗口点击命中用）；没画过则为 null。 */
    @Volatile
    private var hitRegions: HitRegions? = null

    internal fun lastHitRegions(): HitRegions? = hitRegions

    private var accentFrom: Color? = null
    private var accentTweenTarget: Color? = null
    private var accentStartNanos = 0L

    /**
     * 封面取色的过渡：换歌时颜色在约 420ms 内平滑过渡，
     * 而不是"啪"一下换成新歌的主色。
     */
    private fun animatedAccent(cover: BufferedImage?, nowNanos: Long, s: RenderSettings): Color? {
        // 换歌瞬间封面还没解码：保留上一首的取色；封面已就绪但无彩色（黑白/灰度）
        // 则过渡到单色莫奈，避免频谱残留上一首的颜色
        val target = coverAccent(cover)
            ?: if (cover != null) {
                Monet.monochromeTones(cover)?.accent ?: return currentAccent(nowNanos)
            } else {
                return currentAccent(nowNanos)
            }
        if (s.lowPerformance) {
            accentFrom = target
            accentTweenTarget = target
            return target
        }
        if (target != accentTweenTarget) {
            accentFrom = currentAccent(nowNanos) ?: target
            accentTweenTarget = target
            accentStartNanos = nowNanos
        }
        return currentAccent(nowNanos)
    }

    private fun currentAccent(nowNanos: Long): Color? {
        val to = accentTweenTarget ?: return null
        val from = accentFrom ?: return to
        if (from == to) return to
        val t = ((nowNanos - accentStartNanos) / 1_000_000.0 / accentTweenMs).coerceIn(0.0, 1.0)
        if (t >= 1.0) return to
        pendingAnimation = true
        val e = (t * t * (3.0 - 2.0 * t)).toFloat()
        return Color(
            (from.red + (to.red - from.red) * e).toInt(),
            (from.green + (to.green - from.green) * e).toInt(),
            (from.blue + (to.blue - from.blue) * e).toInt(),
            (from.alpha + (to.alpha - from.alpha) * e).toInt()
        )
    }

    private fun coverAccent(cover: BufferedImage?): Color? {
        if (cover == null) return null
        if (cover !== accentSrc) {
            accentSrc = cover
            accentColor = VizBars.dominantColor(cover)
            accentTones = Monet.tones(cover)
        }
        return accentColor
    }

    /*
     * 掩膜与阴影都不再需要「整窗临时画布」：掩膜按字形包围盒分配，
     * 扫描覆盖层只在羽化带上做离屏合成（见 drawScanOverlay）。
     */

    /**
     * 扫描头的 90ms 追赶器。
     *
     * 它是**逐实例**的：渲染循环全程持有同一个 painter，跨帧状态才连得上。
     * 探针里每次 new 一个 painter，状态从零开始——这不影响单帧断言
     * （第一次目标必然是硬切，见 [ScanSmoother.retarget]）。
     */
    private val scanSmoother = ScanSmoother()

    /*
     * 掩膜/字体缓存已移入伴生对象，跨窗格共享（见 companion）。
     *
     * 四块屏画的是同一份歌词：掩膜键里带着窗口尺寸/基线等几何量，几何相同的窗格
     * （同 DPI 多屏）直接复用同一条目，省掉重复的 drawString + 逐像素处理；
     * 占用也从「每窗格一份」（每条约 1.5MB，上限 8 条）降到全局一份。
     */

    /**
     * 把一帧歌词画进 `TYPE_INT_ARGB_PRE` 位图。
     *
     * [offsetY] 是**整个歌词区**的竖直位移（物理像素，负值向上）。显隐过渡淡出时
     * 歌词会一边变淡一边上移 2px，走的就是这个参数。
     *
     * ⚠️ 它**不走** `Graphics2D.translate()`。`Graphics2D.setClip(Shape)` 会把入参用
     * **当前** transform 变换一遍，而这份代码里 `getClip()` / `setClip()` 反复配对使用
     * （视口裁剪、扫描区域的裁剪矩形），一旦图形上下文带着平移，每配一次就累积一次
     * 漂移。所以位移是显式加到各绘制点的 y 与 `drawImage` 的变换上的，
     * clip 永远留在未平移的坐标系里。
     */
    @JvmOverloads
    fun paint(
        image: BufferedImage,
        frame: LyricsFrame,
        s: RenderSettings,
        dpiScale: Double,
        transition: LineTransition? = null,
        offsetY: Double = 0.0,
        nowNanos: Long = System.nanoTime()
    ) = paintDirty(image, frame, s, dpiScale, transition, offsetY, nowNanos, null)

    /**
     * 脏矩形重绘：只重画 [dirty] 区域，其余像素保留上一帧。
     * 调用方（渲染循环）必须保证脏区之外的内容确实没变。
     */
    internal fun paintDirty(
        image: BufferedImage,
        rawFrame: LyricsFrame,
        s: RenderSettings,
        dpiScale: Double,
        transition: LineTransition? = null,
        offsetY: Double = 0.0,
        nowNanos: Long = System.nanoTime(),
        dirty: HitRect? = null
    ) {
        // 显示层规范化：把 MiSans 缺字形的日文标点 / 半角假名换成等价字符，
        // 避免整行被回退到系统字体（详见 DisplayText）。
        val frame = DisplayText.frameForPaint(s, rawFrame)
        pendingAnimation = false
        val w = image.width
        val h = image.height
        frameCover = frame.cover
        maskGradA = 0
        maskGradB = 0
        if (s.foregroundMode == ForegroundMode.MONET_GRADIENT) {
            val pair = Monet.gradientPair(frame.cover)
            if (pair != null) {
                maskGradA = pair[0]
                maskGradB = pair[1]
            }
        }
        val g = image.createGraphics()
        try {
            // 脏矩形：只清脏区并把它设为剪裁区；脏区外的像素保留上一帧
            dirtyClip = dirty?.let { java.awt.Rectangle(it.left, it.top, it.width(), it.height()) }
            g.composite = AlphaComposite.Src
            g.color = Color(0, 0, 0, 0)
            val dc = dirtyClip
            if (dc == null) {
                g.fillRect(0, 0, w, h)
            } else {
                g.fillRect(dc.x, dc.y, dc.width, dc.height)
                g.clipRect(dc.x, dc.y, dc.width, dc.height)
            }

            applyTextHints(g)
            g.composite = AlphaComposite.SrcOver

            // 布局基准：以 48 逻辑像素的任务栏高度为 1.0，再乘用户设定的整体缩放。
            // 公式与渲染器共用 LyricsLayout，保证封面的取图尺寸与贴图尺寸严格一致。
            val layout = LyricsLayout.scale(dpiScale, s)
            val boxTop = LyricsLayout.boxTopPx(h, layout, s.bgHeightPercent) + offsetY
            val boxH = LyricsLayout.boxHeightPx(h, layout, s.bgHeightPercent)
            var boxLeft = LyricsLayout.boxLeftPx(w, s.bgWidthPercent)
            var boxW = LyricsLayout.boxWidthPx(w, s.bgWidthPercent)
            val radius = (s.cornerRadius * layout).toFloat()

            // ── 背景随歌词长度收缩（Apple Music 式）────────────────────────
            // 内容（封面 + 频谱 + 双行文字 + 内边距）装得下就用小盒，
            // 装不下仍按宽度百分比放宽；保持盒子在窗口里居中。
            if (s.bgShrink) {
                val mf = font(s.fontFamily, s.fontSize * layout, s.bold)
                val sf = font(s.fontFamily, s.fontSize * layout * SECOND_FONT_RATIO, s.bold)
                // 内容宽度要按**实际版式**算：开启罗马音时左边是「罗马音/原文」双排、
                // 右边是译文，所以宽度 = 双排里较宽的一行 + 间距 + 译文宽度。
                // 只取 max(原文, 译文) 会让背景缩得比译文还窄，译文就被挤到背景外面——
                // 截图里「罗马音、原文、译文糊在一起」就是这么来的。
                val romajiFont = if (frame.romajiText != null) {
                    font(s.fontFamily, s.fontSize * layout * romajiFontRatio, s.bold)
                } else {
                    null
                }
                val leftW = maxOf(
                    textWidth(g, mf, frame.mainText).toDouble(),
                    if (romajiFont != null) textWidth(g, romajiFont, frame.romajiText!!).toDouble() else 0.0
                )
                val secondW = textWidth(g, sf, frame.secondText ?: "").toDouble()
                val sideGap = if (frame.romajiText != null && !frame.secondText.isNullOrBlank()) {
                    mf.size * (s.translationGapPercent / 100.0)
                } else {
                    0.0
                }
                val textW = if (frame.romajiText != null && !frame.secondText.isNullOrBlank()) {
                    leftW + sideGap + secondW
                } else {
                    maxOf(leftW, secondW)
                }
                val coverW =
                    if (s.showCover && frame.cover != null) LyricsLayout.coverSizePx(s, layout, boxH) + s.coverGap * layout else 0.0
                val edgeVizW =
                    if (s.vizEnabled && s.vizSlot != VizSlot.COVER_TEXT) VizBars.width(boxH, s.vizSizePercent) + 6.0 * layout else 0.0
                val inset = (LyricsLayout.HOST_HORIZONTAL_PADDING + LyricsLayout.PANE_LEFT_PADDING) * layout
                val needed = textW + coverW + edgeVizW + inset * 2 + 8.0
                val targetW = minOf(boxW, needed)
                val targetLeft = boxLeft + (boxW - targetW) / 2.0
                // ── 平滑过渡：指数逼近（时间常数约 120ms），换行/换曲不跳变 ──
                if (s.lowPerformance) {
                    // 低性能模式：直接贴到目标，省掉逐帧逼近
                    shrinkW = targetW
                    shrinkLeft = targetLeft
                    shrinkReady = true
                } else if (!shrinkReady || targetW > boxW * 1.5) {
                    // 首帧或目标突变（换曲）直接贴齐，避免从 0 拉开
                    shrinkW = targetW
                    shrinkLeft = targetLeft
                    shrinkReady = true
                } else {
                    val dtMs = ((nowNanos - shrinkLastNanos) / 1_000_000.0).coerceIn(1.0, 120.0)
                    val k = 1.0 - kotlin.math.exp(-dtMs / 120.0)
                    shrinkW += (targetW - shrinkW) * k
                    shrinkLeft += (targetLeft - shrinkLeft) * k
                    if (kotlin.math.abs(shrinkW - targetW) < 0.5) {
                        shrinkW = targetW
                        shrinkLeft = targetLeft
                    } else {
                        pendingAnimation = true
                    }
                }
                shrinkLastNanos = nowNanos
                boxLeft = shrinkLeft
                boxW = shrinkW
            } else {
                shrinkReady = false
            }

            val bgRect = HitRect(
                boxLeft.toInt(), boxTop.toInt(),
                (boxLeft + boxW).toInt(), (boxTop + boxH).toInt()
            )
            // 脏区重绘时背景/封面大多没变：不相交就不画，省下填充与贴图
            val dcBg = dirtyClip
            val bgDirty = dcBg == null || intersects(dcBg, bgRect)
            if (bgDirty) {
                drawBackground(g, boxLeft, boxW, boxTop, boxH, radius, s)
                drawBorder(g, boxLeft, boxW, boxTop, boxH, radius, s, layout, nowNanos)
            }

            // 文本可用区域（扣掉封面）。
            // 起始位置 = 宿主水平内边距 8 + 歌词面板左内边距 2（都来自原版度量）
            val paneLeft =
                (LyricsLayout.HOST_HORIZONTAL_PADDING + LyricsLayout.PANE_LEFT_PADDING) * layout
            var textLeft = paneLeft.coerceAtLeast(2.0)
            var textRight = w - textLeft
            // 先按背景（内容盒）收敛文字区，再给封面让位——顺序反了，
            // 背景变窄时文字会被夹到胶囊边，「封面与歌词间距」设置就失效了
            val paneInset = (LyricsLayout.HOST_HORIZONTAL_PADDING + LyricsLayout.PANE_LEFT_PADDING) * layout
            textLeft = maxOf(textLeft, boxLeft + paneInset)
            textRight = minOf(textRight, boxLeft + boxW - paneInset)

            // ── 迷你频谱条占位（4 根，模拟律动）──────────────────────────
            // 与封面同一套布局规则：先占位再给文字让位，绝不与歌词重叠。
            val vizOn = s.vizEnabled
            val vizGap = 6.0 * layout
            val vizW = VizBars.width(boxH, s.vizSizePercent)
            var vizX = 0.0
            if (vizOn && s.vizSlot == VizSlot.LEFT_EDGE) {
                vizX = textLeft
                textLeft += vizW + vizGap
            } else if (vizOn && s.vizSlot == VizSlot.RIGHT_EDGE) {
                textRight -= vizW + vizGap
                vizX = textRight + vizGap
            }

            var coverRect: HitRect? = null
            val cover = if (s.showCover) frame.cover else null
            val fade = coverCrossfade.layers(cover, nowNanos, frame.coverKey)
            if (fade.current != null || fade.previous != null) {
                val size = LyricsLayout.coverSizePx(s, layout, boxH)
                val gap = s.coverGap * layout
                val cy = (boxTop + (boxH - size) / 2.0).toInt()
                val cx = if (s.coverSide == CoverSide.LEFT) {
                    textLeft.toInt().also { textLeft = it + size + gap }
                } else {
                    (textRight - size).toInt().also { textRight = it - gap }
                }
                // 封面不参与换行滚动：换图用旧出新入的交叉淡化，别硬切
                //
                // ⚠️ 旧图必须**全不透明**，新图才按 mix 叠上去。
                // 写成「旧图 1-mix + 新图 mix」看着像对称淡化，但两层 SRC_OVER 的
                // 总不透明度是 (1-m) + m(1-(1-m)) = 1 - m + m²，中点只有 0.75——
                // 封面会透出任务栏背景，肉眼就是「亮度明暗闪烁」。
                // 拖动「封面大小 / 圆角」时每次重烘焙都会起一次淡化，所以特别明显。
                // 旧图全不透明时总不透明度恒为 1；只有「封面消失」（current == null）
                // 才需要让旧图按 1-mix 淡出。
                coverRect = HitRect(cx, cy, cx + size.toInt(), cy + size.toInt())
                if (fade.mix < 1f && fade.previous != null) pendingAnimation = true
                val dcCover = dirtyClip
                val coverDirty = dcCover == null || intersects(dcCover, coverRect)
                if (!coverDirty) {
                    // 保留上一帧的封面像素
                } else if (s.lowPerformance) {
                    // 低性能模式：直接画新图，不做 250ms 的交叠淡化
                    fade.current?.let { drawCover(g, it, cx, cy, size, 1f) }
                } else {
                    val prevAlpha = if (fade.current != null) 1f else (1f - fade.mix)
                    fade.previous?.let { drawCover(g, it, cx, cy, size, prevAlpha) }
                    // 没有旧图可淡出时（首次出现 / 推屏开始前 reset 过），直接画满：
                    // 不存在"从透明淡入"的对象，按 mix 画会让封面先消失 250ms。
                    val currentAlpha = if (fade.previous == null) 1f else fade.mix
                    fade.current?.let { drawCover(g, it, cx, cy, size, currentAlpha) }
                }
            }
            if (vizOn && s.vizSlot == VizSlot.COVER_TEXT && textRight - textLeft > vizW + vizGap * 2) {
                // 插在封面与歌词之间；封面在右或没有封面时落到文字右端
                if (s.coverSide == CoverSide.LEFT && (fade.current != null || fade.previous != null)) {
                    vizX = textLeft
                    textLeft += vizW + vizGap
                } else {
                    textRight -= vizW + vizGap
                    vizX = textRight + vizGap
                }
            }
            if (textRight - textLeft < 16) {
                hitRegions = HitRegions(null, null, null)
                lastBgRect = bgRect
                lastCoverRect = coverRect
                lastVizRect = null
                lastTextRect = null
                return
            }
            // 命中区域按「画出来的内容」记录：封面/频谱没画就没有对应区域，
            // 空白区域不会响应点击（保持任务栏可点）。
            val vizRect = if (vizOn && vizW > 0.0 && vizX > 0.0) {
                HitRect(
                    vizX.toInt(), boxTop.toInt(),
                    (vizX + vizW).toInt(), (boxTop + boxH).toInt()
                )
            } else {
                null
            }
            val textRect = HitRect(
                textLeft.toInt(), boxTop.toInt(),
                textRight.toInt(), (boxTop + boxH).toInt()
            )
            lastBgRect = bgRect
            lastCoverRect = coverRect
            lastVizRect = vizRect
            lastTextRect = textRect
            hitRegions = HitRegions(cover = coverRect, viz = vizRect, text = textRect)

            val fg = resolveForeground(s, nowNanos)
            // 字号按实际行距自适应：背景高度调低后行距不够才缩字号，避免两行叠成一行；
            // 89% 这类轻微调整仍保持原字号。
            val rowPitchForScale =
                LyricsLayout.rowCentersScaled(h, layout, s.bgHeightPercent).let { it.second - it.first }
            val contentScale = LyricsLayout.contentScaleForPitch(
                rowPitchForScale, s.fontSize * layout
            )
            // 内置 MiSans VF 不含韩文等字形：整段文本缺字时退回逻辑字体 SansSerif，
            // 由系统按脚本选择实际字体，否则缺字会渲染成空白（看起来像"歌词不显示"）
            // 按行回退：主行/副行/罗马音各自选择能显示其文本的字体，
            // 避免"一行韩文把整帧英文也换成系统字体"
            val mainFamily = effectiveFamily(s, frame.mainText)
            val secondFamily = effectiveFamily(s, frame.secondText ?: "")
            val romajiFamily = effectiveFamily(s, frame.romajiText ?: "")
            val mainFont = font(mainFamily, s.fontSize * layout * contentScale, s.bold)
            val secondFont = font(
                secondFamily, s.fontSize * layout * contentScale * SECOND_FONT_RATIO, s.bold
            )
            val gamma = (s.textGammaPercent / 100.0).coerceIn(0.5, 3.0)
            val lightOnDark = luma(fg) > 128

            val rows = buildRows(
                g, h, boxTop, boxH, frame, s, layout, textLeft, textRight, mainFont, secondFont,
                transition, nowNanos, mainFamily, secondFamily, romajiFamily
            )

            // ── 文字与阴影 ────────────────────────────────────────────────
            // 阴影必须在文字之前画，让它只加深背景，不改动文字本身的亮度。
            // 两者都裁在歌词视口里：滚动时旧行是从视口上边缘被裁掉的。
            val oldClip = g.clip
            // 静态/入场行用带余量的视口（避免长音上浮被裁顶）；
            // 离场行用严格视口，按原设计在视口上缘被裁掉——否则滚动结束那一帧
            // 旧行底部还露着一小条，然后突然消失。
            val strictVp = LyricsLayout.viewportRectScaled(w, h, layout, s.bgHeightPercent)
            val drawVp = LyricsLayout.viewportRectForDrawing(
                w, h, layout, s.bgHeightPercent, s.fontSize * layout * contentScale
            )
            val leavingRows = if (rows.any { it.leaving }) rows.filter { it.leaving } else null
            val normalRows = if (leavingRows == null) rows else rows.filter { !it.leaving }
            try {
                if (s.showTextShadow) {
                    if (leavingRows != null) {
                        setClip(g, strictVp)
                        drawShadows(g, layout, leavingRows, fg, gamma, lightOnDark, offsetY)
                    }
                    setClip(g, drawVp)
                    drawShadows(g, layout, normalRows, fg, gamma, lightOnDark, offsetY)
                }
                if (leavingRows != null) {
                    setClip(g, strictVp)
                    for (row in leavingRows) {
                        drawRow(g, w, h, row, fg, gamma, lightOnDark, layout, offsetY)
                    }
                }
                setClip(g, drawVp)
                for (row in normalRows) {
                    drawRow(g, w, h, row, fg, gamma, lightOnDark, layout, offsetY)
                }
            } finally {
                g.clip = oldClip
            }

            // ── 迷你频谱条绘制 ──────────────────────────────────────────
            val dcViz = dirtyClip
            val vizDirty = dcViz == null || (vizRect != null && intersects(dcViz, vizRect!!))
            if (vizOn && vizDirty) {
                VizBars.paint(
                    g, vizX, boxTop, vizW, boxH,
                    VizLevels.levels(s), s, animatedAccent(frame.cover, nowNanos, s),
                    accentTones
                )
            }
        } finally {
            dirtyClip = null
            g.dispose()
        }
    }

    // ── 把一帧拆成若干「行」 ──────────────────────────────────────────────

    /**
     * 组装这一瞬间要画的所有行。
     *
     * 静止帧：主行 + 第二行。
     *
     * 单行滚动（[TransitionMode.SINGLE]，560ms）：
     * 1. 离场行：旧主行上移 1 行，透明度 0.98 → 0.16，缩放 1 → 0.972
     * 2. 提升行：新主行从第二行的位置滚上来，缩放 0.92 → 1，透明度 0.72 → 0.98
     * 3. 新第二行：从视口下方滚入，透明度不变
     *
     * 翻译对滚动（[TransitionMode.TRANSLATION_PAIR]，760ms）：
     * 旧的一对整体上移 2 行、新的一对从下方滚入，**全程不做透明度动画**
     * （原版 `startTranslationPairTransition` 不加 `leaving` / `promoting`）。
     */
    internal fun buildRows(
        g: Graphics2D,
        h: Int,
        boxTop: Double,
        boxH: Double,
        frame: LyricsFrame,
        s: RenderSettings,
        layout: Double,
        textLeft: Double,
        textRight: Double,
        mainFont: Font,
        secondFont: Font,
        transition: LineTransition?,
        nowNanos: Long,
        mainFamily: String = s.fontFamily,
        secondFamily: String = s.fontFamily,
        romajiFamily: String = s.fontFamily
    ): List<Row> {
        val (rowTop, rowSecond) = LyricsLayout.rowCentersScaled(h, layout, s.bgHeightPercent)
        val mid = (rowTop + rowSecond) / 2.0
        val boxMid = boxTop + boxH / 2.0
        // 原版 `--line-transform-origin`：`${对齐} center`，即行盒左/中/右 + 行盒垂直中心
        val originX = when (s.textAlign) {
            TextAlign.LEFT -> textLeft
            TextAlign.CENTER -> (textLeft + textRight) / 2.0
            TextAlign.RIGHT -> textRight
        }

        val second = frame.secondText?.takeIf { it.isNotBlank() }
        val romajiText = frame.romajiText?.takeIf { it.isNotBlank() }
        val hasRoom = boxH >= mainFont.size * 1.8
        val secondLine = if (hasRoom) second else null

        // ── 无罗马音：保持原来的两行布局（含滚动动画）────────────────────
        if (romajiText == null) {
            val mainRestY = if (hasRoom) rowTop else mid
            val rows = ArrayList<Row>(4)

            if (transition == null) {
                val geo = rowGeo(g, frame.mainText, mainFont, textLeft, textRight, s.textAlign, mainRestY)
                rows += mainRow(
                    g, frame, s, layout, mainFont, geo, LINE_ELEMENT_OPACITY, null, 1.0,
                    scanFraction(s, frame, nowNanos)
                )
                rows += ellipsisRows(g, frame, geo, mainFont, s, null, 1.0)
                if (secondLine != null) {
                    val sgeo = rowGeo(g, secondLine, secondFont, textLeft, textRight, s.textAlign, rowSecond)
                    rows += secondRow(sgeo, secondFont, secondLineAlpha(frame.secondKind), null)
                }
                return rows
            }

            val st = transition.state()
            val prev = DisplayText.frameForPaint(s, transition.previous)
            val prevSecond = prev.secondText?.takeIf { it.isNotBlank() }
            val pitch = rowSecond - mainRestY
            if (transition.mode == TransitionMode.TRANSLATION_PAIR) {
                // 多走 0.55em，保证过渡结束时旧组完全离开视口（含阴影）
                val dyOut = -(2.0 * pitch + mainFont.size * 0.55) * st.move
                val dyIn = 2.0 * pitch * (1.0 - st.move)
                if (prev.mainText.isNotBlank()) {
                    val geo = rowGeo(g, prev.mainText, mainFont, textLeft, textRight, s.textAlign, mainRestY)
                    rows += mainRow(
                        g, prev, s, layout, mainFont, geo, LINE_ELEMENT_OPACITY, dy(dyOut), 1.0,
                        leavingFraction(s, prev), leaving = true
                    )
                }
                if (prevSecond != null) {
                    val geo = rowGeo(g, prevSecond, secondFont, textLeft, textRight, s.textAlign, rowSecond)
                    rows += secondRow(geo, secondFont, secondLineAlpha(prev.secondKind), dy(dyOut))
                }
                val geo = rowGeo(g, frame.mainText, mainFont, textLeft, textRight, s.textAlign, mainRestY)
                rows += mainRow(
                    g, frame, s, layout, mainFont, geo, LINE_ELEMENT_OPACITY, dy(dyIn), 1.0,
                    scanFraction(s, frame, nowNanos)
                )
                if (secondLine != null) {
                    val sgeo = rowGeo(g, secondLine, secondFont, textLeft, textRight, s.textAlign, rowSecond)
                    rows += secondRow(sgeo, secondFont, secondLineAlpha(frame.secondKind), dy(dyIn))
                }
                return rows
            }
            if (prev.mainText.isNotBlank()) {
                val geo = rowGeo(g, prev.mainText, mainFont, textLeft, textRight, s.textAlign, mainRestY)
                val opacity = LINE_ELEMENT_OPACITY +
                    (LEAVING_END_OPACITY - LINE_ELEMENT_OPACITY) * st.fadeOut
                val scale = 1.0 + (LEAVING_END_SCALE - 1.0) * st.move
                // 多走 0.55em：滚动结束那一帧旧行的字形/阴影必须完全越过视口上缘，
                // 否则会在顶部留一小条，然后随过渡结束突然消失。
                val extraLift = mainFont.size * 0.55 * st.move
                rows += mainRow(
                    g, prev, s, layout, mainFont, geo, opacity,
                    transform(scale, originX, mainRestY, -pitch * st.move - extraLift),
                    opacity / LINE_ELEMENT_OPACITY,
                    leavingFraction(s, prev), leaving = true
                )
            }
            val promotedGeo =
                rowGeo(g, frame.mainText, mainFont, textLeft, textRight, s.textAlign, mainRestY)
            val promotedOpacity = SECOND_ROW_ELEMENT_OPACITY +
                (LINE_ELEMENT_OPACITY - SECOND_ROW_ELEMENT_OPACITY) * st.fadeIn
            val promotedScale = SECOND_FONT_RATIO + (1.0 - SECOND_FONT_RATIO) * st.move
            val promotedDy = promotedScale * pitch * (1.0 - st.move)
            rows += mainRow(
                g, frame, s, layout, mainFont, promotedGeo, promotedOpacity,
                transform(promotedScale, originX, rowSecond, promotedDy),
                promotedOpacity / LINE_ELEMENT_OPACITY,
                scanFraction(s, frame, nowNanos)
            )
            if (secondLine != null) {
                val sgeo = rowGeo(g, secondLine, secondFont, textLeft, textRight, s.textAlign, rowSecond)
                rows += secondRow(
                    sgeo, secondFont, secondLineAlpha(frame.secondKind),
                    dy(pitch * (1.0 - st.move))
                )
            }
            return rows
        }

        // ── 有罗马音：三排 ─────────────────────────────────────────────
        //
        // 左半边「罗马音 / 原文」上下双排（注音式，罗马音按字对齐），
        // 右半边译文单独一排、在背景里垂直居中。这样三排各自有独立空间，
        // 不会再出现罗马音和原文压在一起的情况。
        var mainFontUsed = mainFont
        var secondFontUsed = secondFont
        var romajiFont = font(romajiFamily, mainFont.size * romajiFontRatio, s.bold)
        var mainRestY = rowTop
        var romajiRestY = rowTop
        var rH = 0.0
        var mH = 0.0

        run {
            var k = 1.0
            while (true) {
                val mf = font(mainFamily, mainFont.size * k, s.bold)
                val rf = font(mainFamily, mainFont.size * k * romajiFontRatio, s.bold)
                g.font = rf
                rH = g.fontMetrics.height * 1.02
                g.font = mf
                mH = g.fontMetrics.height * 1.02
                if (rH + mH <= boxH || k <= 0.7) {
                    mainFontUsed = mf
                    romajiFont = rf
                    secondFontUsed = font(secondFamily, secondFont.size * k, s.bold)
                    val top = boxTop + ((boxH - (rH + mH)) / 2.0).coerceAtLeast(0.0)
                    romajiRestY = top + rH / 2.0
                    mainRestY = top + rH + mH / 2.0
                    break
                }
                k = (k * boxH / (rH + mH) * 0.99).coerceAtLeast(0.7)
            }
        }

        // 每一行（当前行 / 换句过渡里的旧行）都按**自己的**宽度规划列宽与对齐。
        // 整组（罗马音/原文 + 间距 + 译文）按 textAlign 在文字区里对齐；
        // 旧行不能用当前行的块宽排，否则居中/右对齐时会被塞进当前行的块里而「缩进」。
        fun boundsFor(f: LyricsFrame): RomajiLineBounds {
            // 译文区宽度按主行字号百分比给（设置项）。译文紧跟在原文块右侧，
            // 中间只隔这个间距——不再是「固定 34% 栏宽 + 居中」，
            // 那样短译文会被推到很右边，看起来间距特别大。
            val secText = if (hasRoom) f.secondText?.takeIf { it.isNotBlank() } else null
            val tw = if (secText != null) {
                g.font = secondFontUsed
                g.fontMetrics.stringWidth(secText).toDouble()
            } else {
                null
            }
            g.font = mainFontUsed
            val mainW = g.fontMetrics.stringWidth(f.mainText).toDouble()
            // 没有字级单元（纯 LRC）时罗马音整行绘制，左侧块要按「原文/罗马音」较宽者算，
            // 否则罗马音会被主行宽度截断
            val romajiRowW = if (f.romajiCells.isEmpty()) {
                g.font = romajiFont
                g.fontMetrics.stringWidth(f.romajiText ?: "").toDouble()
            } else {
                0.0
            }
            val gap = mainFontUsed.size * (s.translationGapPercent / 100.0)
            return RomajiColumns.layout(
                textLeft = textLeft,
                textRight = textRight,
                gap = gap,
                mainWidth = mainW,
                romajiRowWidth = romajiRowW,
                translationWidth = tw,
                align = s.textAlign
            )
        }

        val rows = ArrayList<Row>(8)
        // 换句滚动距离 = 一组「罗马音 + 原文」的总高
        val pitch = rH + mH
        val st = transition?.state()
        val prev = transition?.previous?.let { DisplayText.frameForPaint(s, it) }

        fun emitPair(f: LyricsFrame, dy: AffineTransform?, opacity: Double, leaving: Boolean) {
            val b = boundsFor(f)
            val mgeo =
                rowGeo(g, f.mainText, mainFontUsed, b.mainLeft, b.mainRight, s.textAlign, mainRestY)
            val scan = if (leaving) leavingFraction(s, f) else scanFraction(s, f, nowNanos)
            rows += mainRow(
                g, f, s, layout, mainFontUsed, mgeo,
                LINE_ELEMENT_OPACITY * opacity, dy, 1.0, scan
            )
            rows += rubyRows(
                g, f, s, mainFontUsed, romajiFont, mgeo, b.mainLeft, b.mainRight,
                romajiRestY, dy, opacity
            )
            rows += ellipsisRows(g, f, mgeo, mainFontUsed, s, dy, opacity)
        }

        fun emitTranslation(f: LyricsFrame, dy: AffineTransform?, opacity: Double) {
            val text = if (hasRoom) f.secondText?.takeIf { it.isNotBlank() } else null
            if (text == null) return
            val b = boundsFor(f)
            val tLeft = b.translationLeft ?: return
            val tRight = b.translationRight ?: return
            val tgeo =
                rowGeo(g, text, secondFontUsed, tLeft, tRight, s.textAlign, boxMid)
            rows += Row(
                tgeo.text, secondFontUsed, tgeo.left, tgeo.baseline, tgeo.width,
                secondLineAlpha(f.secondKind) * opacity, null, 0.0, 0.0, dy, 1.0
            )
        }

        if (transition == null || st == null || prev == null) {
            emitPair(frame, null, 1.0, leaving = false)
            emitTranslation(frame, null, 1.0)
            return rows
        }

        // ── 换句动画：整组「罗马音 + 原文」一起滚，译文跟着自己那一行走 ──
        //
        // 之前这里直接 return 静止帧，等于把动画关掉了；用户反馈换句"很生硬"。
        // 现在复用两行版的那套曲线：离场组上移 + 淡出、入场组从下方滚入 + 淡入。
        val dyOut = dy(-pitch * st.move)
        val dyIn = dy(pitch * (1.0 - st.move))
        val outOpacity = LINE_ELEMENT_OPACITY +
            (LEAVING_END_OPACITY - LINE_ELEMENT_OPACITY) * st.fadeOut
        val inOpacity = SECOND_ROW_ELEMENT_OPACITY +
            (LINE_ELEMENT_OPACITY - SECOND_ROW_ELEMENT_OPACITY) * st.fadeIn
        if (prev.mainText.isNotBlank()) {
            emitPair(prev, dyOut, outOpacity / LINE_ELEMENT_OPACITY, leaving = true)
            emitTranslation(prev, dyOut, outOpacity / LINE_ELEMENT_OPACITY)
        }
        emitPair(frame, dyIn, inOpacity / LINE_ELEMENT_OPACITY, leaving = false)
        emitTranslation(frame, dyIn, inOpacity / LINE_ELEMENT_OPACITY)
        return rows
    }

    /** 排一行：截断、对齐、算基线。 */
    private fun rowGeo(
        g: Graphics2D,
        text: String,
        font: Font,
        textLeft: Double,
        textRight: Double,
        align: TextAlign,
        centerY: Double
    ): RowGeo {
        g.font = font
        val fm = g.fontMetrics
        // 容差处理见 RowFit：主行右边界是 textLeft + mainW 时，浮点相减可能少 1px，
        // 直接 toInt() 会把刚好放得下的整行判成溢出、多出一个省略号
        val maxText = RowFit.maxTextWidth(textLeft, textRight)
        var out = text
        var ellipsized = false
        if (fm.stringWidth(out) > maxText) {
            out = ellipsize(g, out, maxText)
            ellipsized = true
        }
        val width = fm.stringWidth(out)
        val left = alignX(textLeft, textRight, width.toDouble(), align).roundToInt()
        val baseline = (centerY + (fm.ascent - fm.descent) / 2.0).roundToInt()
        return RowGeo(out, left, baseline, width, ellipsized)
    }

    /**
     * 主行：未唱底层 + 已唱叠加层。
     *
     * @param scanFraction 扫描头走到整行的几成（0~1），null = 这一行不画扫描。
     *     它是**相对整行文本**的比例而不是像素，因为各行宽度不同（离场行与提升行
     *     用的字号不一样），同一帧里只算一次、各行按自己的宽度换算。
     */
    private fun mainRow(
        g: Graphics2D,
        frame: LyricsFrame,
        s: RenderSettings,
        layout: Double,
        font: Font,
        geo: RowGeo,
        elementOpacity: Double,
        transform: AffineTransform?,
        shadowScale: Double,
        scanFraction: Double?,
        leaving: Boolean = false
    ): Row {
        // 已唱/未唱对比：扫描行把未唱压得更暗（0.44 而非 0.60），
        // 配合提亮的叠加层，扫过/未扫的亮度差从 0.29 拉大到 ~0.51
        val unsung =
            (if (scanFraction == null) SECONDARY_TEXT_RATIO else SCAN_UNSUNG_RATIO) * elementOpacity
        val overlay = WORD_SCAN_OVERLAY_ALPHA * (elementOpacity / LINE_ELEMENT_OPACITY)
        // 文本被省略号截断时不能用「整行时长摊到可见部分」：那样高亮会远远落后于
        // 实际唱到的字（只有前 40% 的字可见，却按整行时长扫过去）。
        // 这里把「已唱字符数」换算成**可见字符**的比例，唱过可见部分后停在行尾。
        // 截断行还要处理一种情况：字级数据（合成的逐字单元）在长行里会提前耗尽
        // （单字时长上限把单元压在行前半段），此时 scanFraction 已经到 1，而实际
        // 还唱到句子中间——表现就是"手动跳到长句时高亮对不上"。
        // 所以：字级数据还没耗尽时用它，已经耗尽（或没有）就退回按行内时间摊。
        // 主行实际画出来的文字去掉了结尾的「…」，扫描宽度也必须用**扣除后**的宽度：
        // 否则高亮边界会按含省略号的宽度算，末尾多亮一截，看起来偏到右边。
        val ellipsisW = if (geo.ellipsized) ellipsisMetrics(g, font) else 0
        val drawnWidth = (geo.width - ellipsisW).coerceAtLeast(1)
        val fraction = if (geo.ellipsized) {
            val base = ellipsisScanBase(scanFraction, proportionalFraction(frame, s.wordLeadMs))
            base?.let {
                val raw = ellipsisAdjustedFraction(it, frame.mainText.length, geo.text.length)
                // 数据源切换可能让值往回跳：按行单调化，只前进不后退
                val key = frame.lineStartMs
                if (frame.positionMs < lastScanPositionMs - 80L) {
                    scanClampState.clear()
                    scanEaseState.clear()
                }
                lastScanPositionMs = frame.positionMs
                val clamped = clampEllipsisVisibleFraction(scanClampState[key], raw)
                if (scanClampState.size > 8) scanClampState.clear()
                scanClampState[key] = clamped
                // 进入长音单元后，强调层开始亮起；此时扫描填充必须已经追上目标位置，
                // 否则上一个字的扫描（70ms 平滑追赶）还在动，和长音强调叠在一起很割裂。
                val scanPositionMs = frame.positionMs + s.wordLeadMs
                val inLongNote = frame.cells.any {
                    scanPositionMs >= it.startMs && scanPositionMs < it.endMs &&
                        it.endMs - it.startMs >= LONG_NOTE_MS
                }
                if (inLongNote) {
                    scanEaseState.clear()
                    clamped
                } else {
                    easedScanFraction(key, clamped, System.nanoTime())
                }
            }
        } else {
            scanFraction
        }
        val sungPx = if (fraction == null) {
            0.0
        } else {
            (fraction * drawnWidth).coerceIn(0.0, drawnWidth.toDouble())
        }
        val feather = minOf(
            WORD_SCAN_FEATHER_EM * s.fontSize * layout,
            sungPx,
            (drawnWidth - sungPx)
        )
        val emph = if (scanFraction != null) longNoteEmphasis(g, frame, font, geo) else null
        // 关键：把结尾的「…」从主行里摘出去。
        // 否则可见部分刚唱完，整行（含省略号）就被扫描叠加层点亮——看起来就是
        // "省略号提前 100% 亮"，我们的卡拉 OK 渐亮叠在上面也不起作用。
        val drawnText = if (geo.ellipsized && geo.text.endsWith("…")) {
            geo.text.dropLast(1)
        } else {
            geo.text
        }
        return Row(
            drawnText, font, geo.left, geo.baseline, drawnWidth,
            unsung, overlay, sungPx, feather, transform, shadowScale,
            emph?.get(0) ?: -1f, emph?.get(1) ?: -1f, emph?.get(2) ?: 0f,
            leaving = leaving
        )
    }

    /**
     * 长音强调（AMLL 式）：当前逐字单元时长超过 [LONG_NOTE_MS] 时，
     * 给这个字一段呼吸式增亮——长音会被"点亮"，短字不受影响。
     *
     * 单元的 x 区间按各单元文本在整行里的顺序偏移量测宽得出（容许单元间
     * 夹杂未标注字符）；行被省略号截断时放弃强调（区间失去参照）。
     *
     * @return floatArrayOf(x0, x1, 强度 0..1)，无强调返回 null
     */
    private fun longNoteEmphasis(
        g: Graphics2D, frame: LyricsFrame, font: Font, geo: RowGeo
    ): FloatArray? {
        if (geo.ellipsized || frame.cells.isEmpty()) return null
        val pos = frame.positionMs
        val idx = frame.cells.indexOfFirst { pos >= it.startMs && pos < it.endMs }
        if (idx < 0) return null
        val cell = frame.cells[idx]
        val duration = cell.endMs - cell.startMs
        if (duration < LONG_NOTE_MS || cell.text.isEmpty()) return null
        // 单元 x 区间**按行缓存**：同一行几十帧只测一次，不再逐帧 stringWidth
        if (frame.mainText != emphText || font !== emphFont) {
            emphText = frame.mainText
            emphFont = font
            emphX0 = IntArray(frame.cells.size)
            emphX1 = IntArray(frame.cells.size)
            g.font = font
            val fm = g.fontMetrics
            var cursor = 0
            for (i in frame.cells.indices) {
                val c = frame.cells[i]
                val off = frame.mainText.indexOf(c.text, cursor)
                if (off < 0) {
                    emphX0[i] = -1
                    emphX1[i] = -1
                    continue
                }
                cursor = off + c.text.length
                val x0 = fm.stringWidth(frame.mainText.substring(0, off))
                emphX0[i] = geo.left + x0
                emphX1[i] = emphX0[i] + fm.stringWidth(c.text)
            }
        }
        if (idx >= emphX0.size || emphX0[idx] < 0) return null
        val u = (pos - cell.startMs).toDouble() / duration
        // 弧线 0..1：进拍升起、长音中段到顶、收尾回落（AMLL 式）
        val amp = sin(PI * u).toFloat()
        return floatArrayOf(emphX0[idx].toFloat(), emphX1[idx].toFloat(), amp)
    }

    private fun secondRow(
        geo: RowGeo,
        font: Font,
        alpha: Double,
        transform: AffineTransform?
    ): Row = Row(
        geo.text, font, geo.left, geo.baseline, geo.width,
        alpha, null, 0.0, 0.0, transform, 1.0
    )

    /**
     * 注音式罗马音：**逐字单元**标注在原文对应字的上方。
     *
     * 每个单元按它在原文里的 x 区间居中（和注音/furigana 的排法一致），
     * 颜色按该单元的时间进度从 0.42 渐亮到 1.0——唱到哪个字，哪个字的罗马音就亮起来。
     *
     * 含汉字的单元在 selector 里已经被置空：拿不到读音就不标，避免在汉字上方再画一遍汉字。
     */
    private fun rubyRows(
        g: Graphics2D,
        frame: LyricsFrame,
        s: RenderSettings,
        mainFont: Font,
        romajiFont: Font,
        mainGeo: RowGeo,
        textLeft: Double,
        textRight: Double,
        centerY: Double,
        transform: AffineTransform?,
        opacity: Double
    ): List<Row> {
        val cells = frame.romajiCells
        // 没有字级单元（纯 LRC）：退回整行标注，至少还能对齐到行
        if (cells.isEmpty()) {
            val text = frame.romajiText?.takeIf { it.isNotBlank() } ?: return emptyList()
            val geo = rowGeo(g, text, romajiFont, textLeft, textRight, s.textAlign, centerY)
            return listOf(
                Row(
                    geo.text, romajiFont, geo.left, geo.baseline, geo.width,
                    ROMAJI_ROW_ALPHA * opacity, null, 0.0, 0.0, transform, 1.0
                )
            )
        }

        // 用**实际排出来的原文**（可能末尾被省略号截断）来算单元位置：
        // 被截掉的单元在文本里找不到，自然就不会再标罗马音——否则截断的罗马音会画到译文上面。
        val ranges = cellXRanges(g, mainGeo.text, mainFont, frame.cells)
        // 单元的 x 区间是相对「原文起点」算的；原文居中对齐、或换句过渡里新旧行宽度不同时，
        // 原文实际起点是 mainGeo.left 而不是 textLeft——必须加上这个偏移，否则罗马音会
        // 相对歌词左移（居中时最明显，切行时新旧行宽度不同也会错位）。
        val anchor = mainGeo.left.toDouble()
        val rows = ArrayList<Row>(cells.size)
        for (i in cells.indices) {
            val text = cells[i].text
            if (text.isEmpty()) continue
            val range = ranges.getOrNull(i) ?: continue
            if (range.second - range.first < 2.0) continue
            val geo = rowGeo(
                g, text, romajiFont,
                anchor + range.first, anchor + range.second,
                TextAlign.CENTER, centerY
            )
            val progress = cellProgress(cells[i], frame.positionMs)
            val alpha = (ROMAJI_DIM_ALPHA + (1.0 - ROMAJI_DIM_ALPHA) * progress) * opacity
            rows += Row(
                geo.text, romajiFont, geo.left, geo.baseline, geo.width,
                alpha, null, 0.0, 0.0, transform, 1.0
            )
        }
        // 原文被省略号截断时，罗马音也跟着截断，并在可见单元的末尾补一个「…」，
        // 免得右侧看着像还有一截罗马音被硬切
        if (mainGeo.ellipsized && rows.isNotEmpty()) {
            val lastEnd = ranges.indices
                .filter { it < cells.size && cells[it].text.isNotEmpty() }
                .mapNotNull { ranges.getOrNull(it) }
                .maxOfOrNull { it.second } ?: 0.0
            val ell = rowGeo(
                g, "…", romajiFont, anchor + lastEnd + 1.0, textRight, TextAlign.LEFT, centerY
            )
            rows += Row(
                ell.text, romajiFont, ell.left, ell.baseline, ell.width,
                ROMAJI_ROW_ALPHA * opacity, null, 0.0, 0.0, transform, 1.0
            )
        }
        return rows
    }

    // 单元 x 区间缓存：同一行、同一字号只测一次（ruby 每帧都要用）
    private var rubyRangeText: String? = null
    private var rubyRangeFont: Font? = null
    private var rubyRangeCells: List<io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell>? = null
    private var rubyRanges: List<Pair<Double, Double>> = emptyList()

    /** 每个原文单元在行内的 x 区间（相对行首）；找不到对应文本的返回 0..0。 */
    private fun cellXRanges(
        g: Graphics2D,
        text: String,
        font: Font,
        cells: List<io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell>
    ): List<Pair<Double, Double>> {
        if (rubyRangeText == text && rubyRangeFont === font && rubyRangeCells === cells) {
            return rubyRanges
        }
        g.font = font
        val fm = g.fontMetrics
        val out = ArrayList<Pair<Double, Double>>(cells.size)
        var cursor = 0
        var x = 0.0
        for (cell in cells) {
            val c = cell.text
            if (c.isEmpty()) {
                out.add(0.0 to 0.0)
                continue
            }
            val idx = text.indexOf(c, cursor)
            if (idx < 0) {
                out.add(0.0 to 0.0)
                continue
            }
            x += fm.stringWidth(text.substring(cursor, idx)).toDouble()
            val w = fm.stringWidth(c).toDouble()
            out.add(x to x + w)
            x += w
            cursor = idx + c.length
        }
        rubyRangeText = text
        rubyRangeFont = font
        rubyRangeCells = cells
        rubyRanges = out
        return out
    }

    /** 单元内部的时间进度（0~1）；时长为 0 时按已过/未过二值。 */
    private fun cellProgress(
        cell: io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell,
        positionMs: Long
    ): Double {
        val duration = cell.endMs - cell.startMs
        if (duration <= 0) return if (positionMs >= cell.startMs) 1.0 else 0.0
        return ((positionMs - cell.startMs).toDouble() / duration).coerceIn(0.0, 1.0)
    }

    /**
     * 截断行用哪个进度当基准。
     *
     * 字级数据（合成的逐字单元）在长行里可能提前耗尽——单字时长上限把单元压在
     * 行前半段，`scanFraction` 已经到 1 而实际还唱到句子中间。这时改用行内时间
     * 比例，才是"实际唱到哪"。
     *
     * @param wordFraction 字级扫描进度（0~1），null = 没有字级数据
     * @param timeFraction 行内时间进度（0~1）
     */
    internal fun ellipsisScanBase(wordFraction: Double?, timeFraction: Double?): Double? {
        val saturated = wordFraction != null && wordFraction >= 0.999
        return if (saturated) timeFraction else (wordFraction ?: timeFraction)
    }

    /**
     * 省略号第 [dot] 个点（0~2）的亮度（0~1）。
     *
     * 卡拉 OK 式**逐点**点亮：可见部分唱完后，点 1→2→3 依次亮起，
     * 最后一个点在**这句结束时**才完全亮。之前是整个「…」一起变亮，看起来
     * 没有逐字感。
     *
     * @param phase 尾部进度（0 = 可见部分刚唱完，1 = 这句结束）
     * @param dot 第几个点（0 起）
     */
    internal fun karaokeDotLevel(phase: Double, dot: Int): Double {
        val p = phase.coerceIn(0.0, 1.0)
        return (p * 3.0 - dot.coerceIn(0, 2)).coerceIn(0.0, 1.0)
    }

    /**
     * 尾部进度的抖动抑制。
     *
     * 时钟重同步会让相位往回跳几十毫秒；小幅回退沿用旧值，明显回退（用户拖动
     * 进度或换句）立即接受，避免把「拖回去」也吃掉。
     */
    internal fun smoothEllipsisPhase(previous: Double?, phase: Double): Double {
        val p = phase.coerceIn(0.0, 1.0)
        val prev = previous?.coerceIn(0.0, 1.0) ?: return p
        // 行内只允许前进：位置时钟重同步时的回退会让点忽明忽暗。
        // 真正的「拖回进度」由调用方检测位置回退后清空状态，不靠这里的容忍值。
        return maxOf(prev, p)
    }

    /** 尾部进度：可见部分唱完记 0，这句结束记 1；整行可见时返回 null。 */
    private fun ellipsisTailPhase(frame: LyricsFrame, geo: RowGeo, leadMs: Int = 0): Double? {
        if (!geo.ellipsized) return null
        val fullLen = frame.mainText.length.coerceAtLeast(1)
        val visible = (geo.text.length - 1).coerceAtLeast(1)
        if (visible >= fullLen) return null
        val time = proportionalFraction(frame, leadMs) ?: return null
        val share = visible.toDouble() / fullLen
        return ((time - share) / (1.0 - share)).coerceIn(0.0, 1.0)
    }

    /**
     * 省略号叠加层：可见部分唱完后，「…」随剩余时间渐亮，像卡拉 OK 的尾音。
     *
     * 基行里已经画了一个暗淡的「…」；这里只在同一位置叠一层更亮的，两者叠加
     * 就是"省略号被点亮"的效果，不需要改动行绘制管线。
     */
    /** 取得「…」总宽与单个点宽（按字体缓存），并返回总宽。 */
    private fun scanBandLayer(w: Int, h: Int): BufferedImage {
        val cached = bandLayer
        if (cached != null && cached.width == w && cached.height == h) return cached
        bandGraphics?.dispose()
        val created = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        bandLayer = created
        bandGraphics = created.createGraphics()
        return created
    }

    private fun scanBandGraphics(layer: BufferedImage): Graphics2D {
        val cached = bandGraphics
        if (cached != null) return cached
        return layer.createGraphics().also { bandGraphics = it }
    }

    private fun ellipsisMetrics(g: Graphics2D, font: Font): Int {
        if (ellipsisFontSrc !== font) {
            g.font = font
            val fm = g.fontMetrics
            ellipsisFontSrc = font
            ellipsisFullW = fm.stringWidth("…").coerceAtLeast(3)
            ellipsisDotW = fm.stringWidth(".").coerceAtLeast(1)
            val frc = g.fontRenderContext
            val baseInk = font.createGlyphVector(frc, ".").visualBounds
            dotInkCenterX = baseInk.x + baseInk.width / 2.0
            dotInkCenterY = baseInk.y + baseInk.height / 2.0
            haloFontSrc = font
            val halo = font.deriveFont(font.size * 1.8f)
            haloFontCached = halo
            val haloInk = halo.createGlyphVector(frc, ".").visualBounds
            haloInkCenterX = haloInk.x + haloInk.width / 2.0
            haloInkCenterY = haloInk.y + haloInk.height / 2.0
        }
        return ellipsisFullW
    }

    /**
     * 截断行的行内扫描比例，做**单调化**。
     *
     * 字级进度耗尽时会切到行内时间；两者的值可能不一致，切换瞬间高亮会往回跳
     * 一小段再重新前进——视觉上就是高亮边缘抽搐。这里按行缓存已到过的最大值：
     * 数据源切换只允许前进，不允许回退。
     */
    /**
     * 截断行的实际绘制比例做**时间平滑**。
     *
     * 字级进度与行内时间两种来源切换、以及字级单元本身的量子化，都会让原始比例
     * 出现台阶；直接画出来就是高亮"闪现"。这里用 ~70ms 时间常数做指数追赶，
     * 同时保持单调（行内不后退），看起来是连续滑过去的。
     */
    private fun easedScanFraction(key: Long, raw: Double, nowNanos: Long): Double {
        val dtMs = if (scanEaseNanos == 0L) {
            16.0
        } else {
            ((nowNanos - scanEaseNanos) / 1_000_000.0).coerceIn(0.0, 100.0)
        }
        scanEaseNanos = nowNanos
        val next = easeScanStep(scanEaseState[key], raw, dtMs)
        if (scanEaseState.size > 8) scanEaseState.clear()
        scanEaseState[key] = next
        return next
    }

    /**
     * 高亮平滑的单步推进（纯函数，便于测试）。
     *
     * 关键：**目标值到 1 时也不许瞬移**。截断行的高亮在"可见文字唱完"时就会到 1
     * （大约是整行时长的 40%），以前这里直接 `return 1.0`，高亮从落后的位置一下
     * 跳到行尾——这就是"跳/闪现"的真正来源。现在一律按时间常数追过去。
     */
    internal fun easeScanStep(previous: Double?, target: Double, dtMs: Double): Double {
        val t = target.coerceIn(0.0, 1.0)
        val prev = previous ?: return t
        val dt = dtMs.coerceIn(0.0, 100.0)
        val k = 1.0 - kotlin.math.exp(-dt / SCAN_EASE_TAU_MS)
        return prev + (maxOf(prev, t) - prev) * k
    }

    internal fun clampEllipsisVisibleFraction(previous: Double?, raw: Double): Double {
        val r = raw.coerceIn(0.0, 1.0)
        val p = previous ?: return r
        return maxOf(p, r)
    }

    private fun ellipsisRows(
        g: Graphics2D,
        frame: LyricsFrame,
        geo: RowGeo,
        font: Font,
        s: RenderSettings,
        transform: AffineTransform?,
        opacity: Double
    ): List<Row> {
        if (!geo.ellipsized) return emptyList()
        ellipsisMetrics(g, font)
        val ellipsisW = ellipsisFullW
        val dotW = ellipsisDotW
        val left = geo.left + geo.width - ellipsisW
        val rawPhase = ellipsisTailPhase(frame, geo, s.wordLeadMs)
        val phase = rawPhase?.let { raw ->
            // 拖回进度（位置明显倒退）时重置，否则会卡在已亮状态
            if (frame.positionMs < lastPhasePositionMs - 80L) ellipsisPhaseState.clear()
            lastPhasePositionMs = frame.positionMs
            val key = frame.lineStartMs.toString() + "|" + frame.mainText
            val smoothed = smoothEllipsisPhase(ellipsisPhaseState[key], raw)
            if (ellipsisPhaseState.size > 8) ellipsisPhaseState.clear()
            ellipsisPhaseState[key] = smoothed
            smoothed
        }
        val rows = ArrayList<Row>(3)
        for (dot in 0..2) {
            val centerX = left + ellipsisW * (2.0 * dot + 1.0) / 6.0
            // 按墨迹中心定位：直线左右各让半个墨迹宽度，不依赖 advance 宽度
            val dotLeft = (centerX - dotInkCenterX).toInt()
            val level = if (phase == null) 0.0 else karaokeDotLevel(phase, dot)
            // 常暗基线 0.42，随进度点亮到 1.0
            val alpha = (0.42 + 0.58 * level) * opacity
            rows += Row(".", font, dotLeft, geo.baseline, dotW, alpha, null, 0.0, 0.0, transform, 1.0)
            // 刚点亮的一瞬间给一点微光（低性能模式跳过）。
            // 只做亮度渐变、不做位移：整数像素的上浮回落看起来就是抖动。
            if (phase != null && !s.lowPerformance) {
                val since = phase - (dot + 1) / 3.0
                if (since in 0.0..haloWindow) {
                    val k = (since / haloWindow).coerceIn(0.0, 1.0)
                    val haloFont = haloFontCached ?: font.deriveFont(font.size * 1.8f)
                    val haloX = (centerX - haloInkCenterX).toInt()
                    // 竖直方向对齐墨迹中心（放大字号后基线相同会整体偏上）
                    val haloBaseline =
                        (geo.baseline + (dotInkCenterY - haloInkCenterY)).toInt()
                    // 三角包络：先淡入再淡出。原来从 0.32 直接开始衰减，点亮瞬间
                    // 会"啪"地闪一下，这正是看起来不够顺滑的来源。
                    val envelope = kotlin.math.sin(Math.PI * k)
                    rows += Row(
                        ".", haloFont, haloX, haloBaseline, dotW,
                        0.26 * envelope * opacity, null, 0.0, 0.0, transform, 1.0
                    )
                }
            }
        }
        return rows
    }

    /**
     * 截断行的扫描比例换算。
     *
     * [scanFraction] 是相对**整行原文**的进度（0~1），[fullLen] 是原文长度，
     * [visibleLen] 是省略号截断后实际显示的长度（含结尾的「…」）。
     * 返回相对可见文本的比例，超过可见部分就停在 1。
     */
    internal fun ellipsisAdjustedFraction(
        scanFraction: Double,
        fullLen: Int,
        visibleLen: Int
    ): Double {
        if (fullLen <= 0) return 0.0
        val visible = visibleLen.coerceAtLeast(1)
        val sungChars = scanFraction.coerceIn(0.0, 1.0) * fullLen
        return (sungChars / visible).coerceIn(0.0, 1.0)
    }

    /**
     * 一行的视觉变换。
     *
     * 对齐原版 CSS `transform: translateY(a) scale(s)` + `transform-origin`：
     * 先按原点缩放，再整体位移。两个分量共用同一条 cubic-bezier。
     */
    private fun transform(scale: Double, originX: Double, originY: Double, dy: Double): AffineTransform? {
        if (scale == 1.0 && dy == 0.0) return null
        val at = AffineTransform()
        at.translate(0.0, dy)
        at.translate(originX, originY)
        at.scale(scale, scale)
        at.translate(-originX, -originY)
        return at
    }

    private fun dy(value: Double): AffineTransform? =
        if (value == 0.0) null else AffineTransform.getTranslateInstance(0.0, value)

    // ── 掩膜与合成 ──────────────────────────────────────────────────────

    private fun drawRow(
        g: Graphics2D,
        w: Int,
        h: Int,
        row: Row,
        fg: Int,
        gamma: Double,
        lightOnDark: Boolean,
        layout: Double,
        offsetY: Double = 0.0
    ) {
        if (row.text.isEmpty()) return
        // 掩膜只存字形：位置在这里算，贴图时带上 (dx, dy)
        val entry = maskEntry(row, fg, gamma, lightOnDark, layout)
        val dx = row.left + entry.ox
        val dy = row.baseline + entry.oy
        val old = g.composite

        // 未唱底层：整行，fg × 0.60 × 元素不透明度
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, row.unsungAlpha.toFloat())
        blit(g, entry.mask, row.transform, offsetY, dx, dy)

        // 已唱叠加层：合成后回到 fg × 0.90 × 元素不透明度
        if (row.overlayAlpha != null && row.sungPx > 0) {
            drawScanOverlay(g, w, h, entry, row, offsetY, dx, dy)
        }

        // 长音强调：当前长音单元呼吸式增亮（只亮它那几个字）
        if (row.emphasisAmp > 0f && row.overlayAlpha != null) {
            drawEmphasis(g, h, entry.mask, row, offsetY, dx, dy)
        }
        g.composite = old
    }

    /**
     * 把掩膜按行变换贴上去。[offsetY] 是额外叠加的整体竖直位移，
     * [dx]/[dy] 是掩膜左上角在窗口里的落点（行变换之前）。
     *
     * 变换顺序：`T(offsetY) ∘ 行变换 ∘ T(dx,dy)`。行变换以行几何为原点，
     * 所以落点必须先作用在图像坐标上，再交给行变换；两者都从外往里叠加。
     */
    private fun blit(
        g: Graphics2D,
        img: BufferedImage,
        at: AffineTransform?,
        offsetY: Double = 0.0,
        dx: Int = 0,
        dy: Int = 0
    ) {
        if (offsetY == 0.0 && at == null) {
            // 整数坐标贴图：走 Java2D 的整块 blit，不重采样
            g.drawImage(img, dx, dy, null)
            return
        }
        val t = AffineTransform.getTranslateInstance(0.0, offsetY)
        if (at != null) {
            t.concatenate(at)
        }
        if (dx != 0 || dy != 0) {
            t.translate(dx.toDouble(), dy.toDouble())
        }
        g.drawImage(img, t, null)
    }

    /** 取（或生成并缓存）某行的掩膜条目。掩膜只存字形，与位置无关。 */
    private fun maskEntry(
        row: Row, fg: Int, gamma: Double, lightOnDark: Boolean, layout: Double
    ): MaskEntry {
        val key = MaskKey(
            row.text, row.font.family, row.font.size2D, row.font.isBold,
            fg, (gamma * 1000).roundToInt(), lightOnDark,
            (layout * 1000).roundToInt(), maskGradA, maskGradB
        )
        cachedMask(key)?.let { return it }

        // 量一次度量：这个代价只在缓存未命中时付一次（以前是每帧）。
        // 必须和真正画字时用**同一套 rendering hints**——`applyTextHints` 会打开
        // 分数度量，`stringWidth` 的取整因此不同；漏掉它包围盒会差 1px，
        // 掩膜右/下边缘就会少画一列（实测每个静态场景 7 个像素对不上）。
        val probe = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB_PRE).createGraphics()
        val fm = try {
            applyTextHints(probe)
            probe.font = row.font
            probe.fontMetrics
        } finally {
            probe.dispose()
        }
        val ascent = fm.ascent
        // 包围盒：字形四周各留 8px（强调层会放大 1.16×、阴影会外扩）。
        val bw = (fm.stringWidth(row.text) + 16).coerceAtLeast(1)
        val bh = (ascent + fm.descent + 16).coerceAtLeast(1)

        // ⚠️ 画在白字上的临时画布必须是 ARGB_PRE：以前整窗 scratch 就是这个类型，
        // 抗锯齿覆盖率经预乘再反预乘的取整结果才是基线里的那批像素。
        // 换成 TYPE_INT_ARGB 直接画会让边缘覆盖率差 1~2 级（实测每个场景 7 个像素）。
        val box = BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB_PRE)
        val mg = box.createGraphics()
        try {
            mg.composite = AlphaComposite.Src
            mg.color = Color(0, 0, 0, 0)
            mg.fillRect(0, 0, bw, bh)
            applyTextHints(mg)
            // 先画成白色，只用它的覆盖率；RGB 随后统一换成前景色
            mg.color = Color.WHITE
            mg.font = row.font
            mg.drawString(row.text, 8, ascent + 8)
        } finally {
            mg.dispose()
        }

        val pixels = IntArray(bw * bh)
        box.getRGB(0, 0, bw, bh, pixels, 0, bw)
        val lut = gammaLut(gamma, lightOnDark)
        val rgb = ((fg shr 16 and 0xFF) shl 16) or ((fg shr 8 and 0xFF) shl 8) or (fg and 0xFF)
        val gradOn = maskGradA != 0 && maskGradB != 0 && maskGradA != maskGradB
        val gAr = (maskGradA shr 16 and 0xFF); val gAg = (maskGradA shr 8 and 0xFF); val gAb = (maskGradA and 0xFF)
        val gBr = (maskGradB shr 16 and 0xFF); val gBg = (maskGradB shr 8 and 0xFF); val gBb = (maskGradB and 0xFF)
        for (i in pixels.indices) {
            val a = (pixels[i] ushr 24) and 0xFF
            val c = if (gradOn) {
                // 渐变沿文字区横向铺开（行左缘 → 行右缘）。包围盒内第 i% bw 列
                // 对应的字形 x 是 (列 − 8)，所以 t 直接由局部列算出，与窗口无关
                val localX = i % bw
                val t = ((localX - 8).toFloat() / row.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val r = (gAr + (gBr - gAr) * t).toInt()
                val gg = (gAg + (gBg - gAg) * t).toInt()
                val b = (gAb + (gBb - gAb) * t).toInt()
                (r shl 16) or (gg shl 8) or b
            } else {
                rgb
            }
            pixels[i] = (lut[a] shl 24) or c
        }
        // 缓存的是**非预乘**的着色掩膜（与以前整窗 out 图同类型）
        val out = BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB)
        out.setRGB(0, 0, bw, bh, pixels, 0, bw)

        // 掩膜左上角相对 (行左缘, 基线) 的偏移
        val entry = MaskEntry(out, -8, -(ascent + 8), bw, bh)
        putMask(key, entry)
        return entry
    }

    /** 已唱上浮量（约 0.07em，Apple Music 式的「唱到就轻轻浮起」）。 */
    private fun sungLift(row: Row): Double = row.font.size2D * 0.07

    /** 长音强调的增亮层：只裁当前单元的 x 区间，强度随长音进度呼吸。 */
    private fun drawEmphasis(
        g: Graphics2D, h: Int, mask: BufferedImage, row: Row, offsetY: Double, dx: Int, dy: Int
    ) {
        val base = row.overlayAlpha ?: return
        val amp = row.emphasisAmp.coerceIn(0f, 1f)
        if (amp <= 0.02f) return
        val cx = (row.emphasisX0 + row.emphasisX1) / 2.0
        val cy = row.baseline - row.font.size2D * 0.32
        val old = g.composite
        val oldClip = g.clip
        // 裁剪**严丝合缝**在单元区间：绝不外扩，邻字的边缘才不会被殃及
        val x0 = row.emphasisX0.toInt()
        val width = (row.emphasisX1 - row.emphasisX0).toInt().coerceAtLeast(1)
        setClip(g, java.awt.Rectangle(x0, 0, width, h))
        // 与扫描层**同高**（只用行自身的 sungLift）：强调层不做额外位移。
        // 多出来的位移会让同一只字出现两个错位轮廓——重影的真正根源。
        val lift = sungLift(row)

        // 1) 辉光：柔和光晕（裁剪限定本字区间，不外溢邻字）
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (0.20f * amp))
        blit(g, mask, scaled(row, cx, cy, 1.0 + 0.16 * amp), offsetY - lift, dx, dy)
        // 2) 主体：放大 + 近不透明——严格盖住底层同字轮廓（无双重边缘），
        //    「顶出来」的观感由放大与亮度负责
        g.composite = AlphaComposite.getInstance(
            AlphaComposite.SRC_OVER,
            (0.92f * amp + 0.08f * (base * EMPHASIS_ALPHA).toFloat()).coerceIn(0f, 1f)
        )
        blit(g, mask, scaled(row, cx, cy, 1.0 + 0.09 * amp), offsetY - lift, dx, dy)
        g.clip = oldClip
        g.composite = old
    }

    /** 行变换 ∘ 单元缩放（以 (cx, cy) 为中心）。 */
    private fun scaled(row: Row, cx: Double, cy: Double, k: Double): AffineTransform {
        val at = AffineTransform()
        at.translate(cx, cy)
        at.scale(k, k)
        at.translate(-cx, -cy)
        if (row.transform != null) at.concatenate(row.transform)
        return at
    }

    /**
     * 已唱部分的扫描覆盖层。
     *
     * 复刻原版用 `mask-image: linear-gradient(...)` 实现的**羽化边界**：
     * 靠左完全不透明（覆盖），靠右完全透明（露出底色），中间 [feather] 宽度内线性过渡。
     *
     * 实现分两段：实心段直接裁矩形贴掩膜；羽化段只在一小条竖带上做离屏合成。
     * [dx]/[dy] 是掩膜左上角在窗口里的落点。
     */
    private fun drawScanOverlay(
        g: Graphics2D,
        w: Int, h: Int,
        entry: MaskEntry,
        row: Row,
        offsetY: Double = 0.0,
        dx: Int = 0,
        dy: Int = 0
    ) {
        val mask = entry.mask
        val alpha = row.overlayAlpha ?: return
        val oldComposite = g.composite
        val constant = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha.toFloat())
        val feather = row.feather
        val sungWidth = row.sungPx
        val fullWidth = row.width

        // 已唱部分轻微上浮（Apple Music 式）：扫描层整体上移一点点，
        // 羽化边界让它看起来像「唱到的字轻轻浮起」。
        val lift = sungLift(row)
        val boundary = row.left + sungWidth

        // 1) 已唱**实心段**（羽化起点之前）：裁一个矩形，贴一次掩膜就完事。
        //
        // ⚠️ 边界必须与下面的羽化带**严丝合缝**：实心段画到 `floor(boundary − feather)`
        // 为止，羽化带从同一点开始。写成 `ceil(solidEnd)` 会与带子重叠 1 列，
        // 那一列被合成两次（实测每个场景 7 个像素偏亮，正是最右一列笔画）。
        val bandX0 = kotlin.math.floor(boundary - feather).toInt().coerceIn(0, w)
        val bandX1 = ceil(boundary + feather).toInt().coerceIn(0, w)
        val noBand = feather < 0.5 || sungWidth >= fullWidth
        val solidEndX = if (noBand) {
            (row.left + ceil(sungWidth).toInt()).coerceAtMost(w)
        } else {
            bandX0
        }
        if (solidEndX > row.left) {
            val oldClip = g.clip
            // 裁剪矩形要在**未变换**的坐标里，随后整幅一起做变换
            setClip(g, java.awt.Rectangle(row.left, 0, solidEndX - row.left, h))
            g.composite = constant
            blit(g, mask, row.transform, offsetY - lift, dx, dy)
            g.clip = oldClip
        }

        // 2) **羽化过渡带**：只在这一条竖带上做离屏合成。
        //    以前是「整窗（1900×84）fill 一次 + 画整幅掩膜 + 整窗 DstIn + 整窗贴回」，
        //    为了 3px 的过渡每行每帧扫 4 遍全窗——拖封面大小时最差帧的 ~1ms 就在这。
        //    现在这条带宽 ≈ 2×feather（本机 175% 下约 6px），代价可以忽略。
        if (!noBand) {
            val bw = bandX1 - bandX0
            if (bw > 0) {
                val layer = scanBandLayer(bw, h)
                val lg = scanBandGraphics(layer)
                try {
                    lg.composite = AlphaComposite.Src
                    lg.color = Color(0, 0, 0, 0)
                    lg.fillRect(0, 0, bw, h)
                    lg.composite = constant
                    lg.drawImage(mask, dx - bandX0, dy, null)

                    // DstIn：目标（刚画上去的掩膜）乘以源的 alpha。整条带都被填充，
                    // 所以整段都会被处理——不会踩「只在图元包围盒内生效」那个坑。
                    lg.composite = AlphaComposite.DstIn
                    lg.paint = LinearGradientPaint(
                        Point2D.Float((boundary - feather - bandX0).toFloat(), 0f),
                        Point2D.Float((boundary + feather - bandX0).toFloat(), 0f),
                        floatArrayOf(0f, 1f),
                        arrayOf(Color(255, 255, 255, 255), Color(255, 255, 255, 0))
                    )
                    lg.fillRect(0, 0, bw, h)
                } finally {
                    // 图形上下文留给下一次复用，不 dispose（图层本身复用）
                }
                // 注意：AlphaComposite.SRC_OVER 是 Int 规则码，这里要的是实例
                g.composite = AlphaComposite.SrcOver
                blit(g, layer, row.transform, offsetY - lift, bandX0, 0)
            }
        }
        g.composite = oldComposite
    }

    /**
     * 文字抗锯齿的 gamma 查找表。
     *
     * **这是"我们的字比原版细"的根治点。**
     *
     * Java2D 的文字抗锯齿走**线性混合**，而 Chromium / DirectWrite 走
     * **gamma 校正混合**。深色背景上的浅色文字，后者明显更"实"。
     * 以本机 Edge 无头渲染同款 CSS 作基准，实测同一款字、同一句话：
     *
     * | 渲染路径 | 归一化墨量 | 笔画均值 |
     * | --- | --- | --- |
     * | Chromium + 思源黑体 Bold | 1194.2 | 5.92px |
     * | Java2D 不补偿（γ=1.0）    | 1057.8 | 4.91px |
     * | Java2D γ=1.8              | 1185.7 | 6.00px |
     *
     * 补偿方式是把覆盖率 c 重映射：浅色文字在深底上 `c^(1/γ)`（变粗），
     * 深色文字在浅底上 `1-(1-c)^(1/γ)`（变细）。两者物理含义一致——
     * 都是在 sRGB 空间里还原线性光混合的结果。
     */
    private fun gammaLut(gamma: Double, lightOnDark: Boolean): IntArray {
        val key = (gamma * 1000).roundToInt() * 2 + if (lightOnDark) 1 else 0
        lutCache[key]?.let { return it }
        val lut = IntArray(256)
        val inv = 1.0 / gamma
        for (i in 0..255) {
            val c = i / 255.0
            val v = if (lightOnDark) Math.pow(c, inv) else 1.0 - Math.pow(1.0 - c, inv)
            lut[i] = (v * 255).roundToInt().coerceIn(0, 255)
        }
        lutCache[key] = lut
        return lut
    }

    private fun luma(color: Int): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b).toInt()
    }

    // ── 阴影 ────────────────────────────────────────────────────────────

    /**
     * 逐行画文字阴影。
     *
     * 原版是 CSS `text-shadow: 0 1px 2px rgba(0, 0, 0, 0.36)`：
     * 偏移 (0, 1) DIP、模糊半径 2 DIP、黑色、alpha 0.36。
     *
     * CSS 的模糊半径 r 对应高斯 σ = r / 2，所以这里 σ = 1 DIP（乘布局缩放变物理像素）。
     * 用三次分离式 box blur 近似高斯——Java2D 没有现成的高斯阴影。
     *
     * ⚠️ 不能写成"把字形硬拷贝一份往下挪 1px"：中文字形横画密集，
     * 硬拷贝会在每道横画下缘压出一条实边，看上去就像给每个字描了一圈轮廓。
     *
     * 另外要记住：阴影是黑色半透明的，**压在纯黑背景上本来就看不见**，
     * 不要用"离屏渲染到黑底后有没有阴影像素"来判断它是否生效。
     *
     * 阴影跟着掩膜一起缓存（同一行的阴影在整个过渡期间不变），
     * 只在绘制时乘上该行的 `shadowScale`——原版 `opacity` 是作用在**整个元素**上的，
     * 离场时阴影要跟文字一起淡下去。
     *
     * [offsetY] 是显隐过渡的整体竖直位移，叠加在 `text-shadow` 自己的偏移之外。
     */
    private fun drawShadows(
        g: Graphics2D, layout: Double,
        rows: List<Row>, fg: Int, gamma: Double, lightOnDark: Boolean,
        offsetY: Double = 0.0
    ) {
        val shadowDy = (SHADOW_OFFSET_Y * layout).roundToInt().toDouble()
        val old = g.composite
        for (row in rows) {
            if (row.text.isEmpty()) continue
            // 先取条目（缓存命中）：阴影图是字形局部坐标，落点在条目里
            val entry = maskEntry(row, fg, gamma, lightOnDark, layout)
            val shadow = entry.shadow ?: shadowFor(entry, layout)
            g.composite = if (row.shadowScale >= 1.0) {
                AlphaComposite.SrcOver
            } else {
                AlphaComposite.getInstance(AlphaComposite.SRC_OVER, row.shadowScale.toFloat())
            }
            val dx = row.left + entry.shadowOX
            val dy = row.baseline + entry.shadowOY
            if (row.transform == null && offsetY == 0.0) {
                // 纯平移：整数坐标贴图走整块 blit，不做重采样（阴影偏移本来就是整数）
                g.drawImage(shadow, dx, dy + shadowDy.toInt(), null)
            } else {
                val at = shadowShift(offsetY, shadowDy, row.transform)
                at.translate(dx.toDouble(), dy.toDouble())
                g.drawImage(shadow, at, null)
            }
        }
        g.composite = old
    }

    /**
     * 阴影的变换。`text-shadow` 的偏移写在**元素自己的坐标系**里，所以它在行的
     * 缩放之内（先位移、再行变换）；而 [fadeDy] 是窗口层面的，在外层（后作用）。
     *
     * 合成结果 = `T(fadeDy) × 行变换 × T(shadowDy)`，[fadeDy] 为 0 时与原来完全一致。
     */
    private fun shadowShift(fadeDy: Double, shadowDy: Double, at: AffineTransform?): AffineTransform {
        val t = AffineTransform(at ?: AffineTransform())
        t.translate(0.0, shadowDy)
        if (fadeDy == 0.0) {
            return t
        }
        return AffineTransform.getTranslateInstance(0.0, fadeDy).apply { concatenate(t) }
    }

    /**
     * 阴影：把掩膜 alpha 外扩 [pad]、三次 box blur、再乘阴影系数。
     *
     * 全部在**字形局部坐标**里做（掩膜本身就是包围盒大小），所以同一段文字的
     * 阴影与位置无关、可跨帧跨位置复用。落点是 `(行左缘 + shadowOX, 基线 + shadowOY)`。
     */
    private fun shadowFor(entry: MaskEntry, layout: Double): BufferedImage {
        entry.shadow?.let { return it }

        val sigma = SHADOW_BLUR_RADIUS * 0.5 * layout
        val radius = boxRadiusFor(sigma)
        // 外扩 3×模糊半径：再往外 alpha 恒为 0，卷积结果也是 0
        val pad = radius * 3 + 2
        val sw = entry.bw + pad * 2
        val sh = entry.bh + pad * 2

        // 把掩膜的 alpha 拷进带外扩的缓冲（外扩区为 0）
        val srcPixels = IntArray(entry.bw * entry.bh)
        entry.mask.getRGB(0, 0, entry.bw, entry.bh, srcPixels, 0, entry.bw)
        val alpha = IntArray(sw * sh)
        for (y in 0 until entry.bh) {
            val srcRow = y * entry.bw
            val dstRow = (y + pad) * sw + pad
            for (x in 0 until entry.bw) {
                alpha[dstRow + x] = (srcPixels[srcRow + x] ushr 24) and 0xFF
            }
        }

        if (radius > 0) {
            val tmp = IntArray(sw * sh)
            repeat(3) {
                boxBlurH(alpha, tmp, sw, sh, radius)
                boxBlurV(tmp, alpha, sw, sh, radius)
            }
        }

        val scale = SHADOW_ALPHA * LINE_ELEMENT_OPACITY
        for (i in alpha.indices) {
            alpha[i] = ((alpha[i] * scale).roundToInt().coerceIn(0, 255)) shl 24
        }
        val shadow = BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB)
        shadow.setRGB(0, 0, sw, sh, alpha, 0, sw)
        entry.shadow = shadow
        entry.shadowOX = entry.ox - pad
        entry.shadowOY = entry.oy - pad
        return shadow
    }

    /** 由目标 σ 反解 box 半径：三次 box blur 的方差 = 3×(w²−1)/12。 */
    private fun boxRadiusFor(sigma: Double): Int {
        if (sigma <= 0.0) return 0
        val width = sqrt(4.0 * sigma * sigma + 1.0).roundToInt()
        return ((width - 1) / 2).coerceAtLeast(1)
    }

    private fun boxBlurH(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val window = radius * 2 + 1
        for (y in 0 until h) {
            val base = y * w
            var sum = 0
            for (i in -radius..radius) sum += src[base + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                dst[base + x] = sum / window
                sum += src[base + (x + radius + 1).coerceIn(0, w - 1)] -
                    src[base + (x - radius).coerceIn(0, w - 1)]
            }
        }
    }

    private fun boxBlurV(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val window = radius * 2 + 1
        for (x in 0 until w) {
            var sum = 0
            for (i in -radius..radius) sum += src[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                dst[y * w + x] = sum / window
                sum += src[(y + radius + 1).coerceIn(0, h - 1) * w + x] -
                    src[(y - radius).coerceIn(0, h - 1) * w + x]
            }
        }
    }

    private fun drawBackground(
        g: Graphics2D, left: Double, width: Double, top: Double, boxH: Double, radius: Float,
        s: RenderSettings
    ) {
        if (!s.showBackground || s.backgroundOpacity <= 0) return
        val bg = multiplyAlpha(parseColor(s.backgroundColor, 0xFF000000.toInt()), s.backgroundOpacity / 100.0)
        g.color = argb(bg)
        g.fill(RoundRectangle2D.Double(left, top, width, boxH, radius.toDouble(), radius.toDouble()))
    }

    /** 在脏矩形约束下设置剪裁区（脏区为空 = 直接设置）。 */
    private fun setClip(g: Graphics2D, shape: java.awt.Shape) {
        val dc = dirtyClip
        if (dc == null) {
            g.clip = shape
            return
        }
        val area = java.awt.geom.Area(dc)
        area.intersect(java.awt.geom.Area(shape))
        g.clip = area
    }

    private fun intersects(clip: java.awt.Rectangle, r: HitRect): Boolean =
        clip.intersects(
            r.left.toDouble(), r.top.toDouble(),
            r.width().toDouble(), r.height().toDouble()
        )

    private fun drawBorder(
        g: Graphics2D, left: Double, width: Double, top: Double, boxH: Double, radius: Float,
        s: RenderSettings, layout: Double, nowNanos: Long
    ) {
        if (!s.showBorder) return
        val fg = resolveForeground(s, nowNanos)
        g.color = argb(multiplyAlpha(fg, BORDER_ALPHA))
        // 注意类型：Int - Float 会得到 Float，而 RoundRectangle2D.Double 只接受 Double
        val strokeWidth = (1.0 * layout).coerceAtLeast(1.0)
        g.stroke = BasicStroke(strokeWidth.toFloat())
        val half = strokeWidth / 2.0
        g.draw(
            RoundRectangle2D.Double(
                left + half, top + half, width - strokeWidth, boxH - strokeWidth,
                radius.toDouble(), radius.toDouble()
            )
        )
    }

    /**
     * 贴封面。
     *
     * 圆角已经在 [io.github.hiki.spwtaskbarlyricsenhanced.lyrics.CoverArt.forSong] 里烘焙进 alpha 通道了，
     * 这里**不要再用 clip 去裁**——Java2D 的非矩形 clip 不做抗锯齿，会把光滑的圆角又裁成硬边。
     */
    /** 封面换图的交叉淡化状态。 */
    private val coverCrossfade = CoverCrossfade()

    private fun drawCover(
        g: Graphics2D, cover: BufferedImage, x: Int, y: Int, size: Int, alpha: Float = 1f
    ) {
        if (alpha <= 0f) {
            return
        }
        if (alpha < 1f) {
            g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)
        }
        if (cover.width == size && cover.height == size) {
            g.drawImage(cover, x, y, null)     // 1:1，完全不过插值
        } else {
            g.drawImage(cover, x, y, size, size, null)
        }
        if (alpha < 1f) {
            g.composite = AlphaComposite.SrcOver
        }
    }

    // ── 逐字 / 扫描 ─────────────────────────────────────────────────────

    /**
     * 当前帧的扫描比例（0~1，相对整行文本），null = 这一帧不做扫描。
     *
     * **一帧只准调一次**：它会推进 [scanSmoother] 的时间线，同一帧里调两次
     * 会让离场行和提升行互相抢扫描头（原版同一时刻也只有一个元素在扫）。
     *
     * 取的是**平滑后**的值：字级时间给的是原始比例，90ms 追赶器负责把
     * 宿主每秒一次的位置校正摊开（见 [WordScan] 的说明）。
     */
    private fun scanFraction(s: RenderSettings, frame: LyricsFrame, nowNanos: Long): Double? =
        scanFractionFor(
            s, frame.positionMs, frame.lineStartMs, frame.lineEndMs, frame.mainText, frame.cells,
            nowNanos, scanSmoother
        )

    /** 罗马音行的扫描进度：同一套时间，但文本与单元格是罗马音的。 */
    private fun romajiFraction(s: RenderSettings, frame: LyricsFrame, nowNanos: Long): Double? =
        scanFractionFor(
            s, frame.positionMs, frame.lineStartMs, frame.lineEndMs, frame.romajiText ?: "",
            frame.romajiCells, nowNanos, romajiScanSmoother
        )

    private fun scanFractionFor(
        s: RenderSettings,
        positionMs: Long,
        lineStartMs: Long,
        lineEndMs: Long,
        displayText: String,
        cells: List<io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell>,
        nowNanos: Long,
        smoother: ScanSmoother
    ): Double? {
        if (!s.wordScanning) {
            smoother.reset()
            return null
        }
        // 逐字提前量只作用于扫描/高亮，不改换句和歌词时间轴
        val timedPosition = positionMs + s.wordLeadMs
        val raw = WordScan.progress(cells, displayText, timedPosition, lineStartMs)
        if (raw == null) {
            // 没有字级数据：退回按行内时间匀速推进。
            //
            // 原版这一步是 `wordScanProgress = null` → 干脆不画扫描层；
            // 但那样一来，凡是没带字级时间的歌（大多数内嵌歌词就是）整行会纹丝不动，
            // 比不装插件还像坏了。匀速退路是这边的既有行为，保留。
            //
            // 匀速本身就是连续的，不必再过 90ms 追赶器——那只会白白多出一点滞后。
            smoother.reset()
            val span = lineEndMs - lineStartMs
            if (span <= 0) return 1.0
            return ((timedPosition - lineStartMs).toDouble() / span).coerceIn(0.0, 1.0)
        }
        // 当前播放位置是否落在长音单元里（强调层会同时亮起）
        val longStart = cells.firstOrNull {
            timedPosition >= it.startMs && timedPosition < it.endMs &&
                it.endMs - it.startMs >= LONG_NOTE_MS
        }?.startMs
        smoother.retarget(raw, nowNanos, longStart)
        return smoother.level(nowNanos)
    }


    /**
     * 离场行的扫描比例：走的是**未平滑**的原始值。
     *
     * 这一行已经唱完了，它身上的扫描头应该停在原处被一起带走；
     * 若也走平滑器，它会跟着新一行的进度重新动，而且会和当前行抢同一份状态。
     */
    private fun leavingFraction(s: RenderSettings, frame: LyricsFrame): Double? {
        if (!s.wordScanning) {
            return null
        }
        return WordScan.progress(
            frame.cells, frame.mainText, frame.positionMs + s.wordLeadMs, frame.lineStartMs
        ) ?: proportionalFraction(frame, s.wordLeadMs)
    }

    /** 没有字级数据时的退路：按行内时间比例匀速推进。 */
    /** 罗马音行相对主行字号的比例。 */
    /** 卡拉 OK 点「刚点亮」的微光窗口（占尾部进度的比例）。 */
    private val haloWindow = 0.10

    /** 文字取色过渡时长（毫秒）。 */
    private val FG_TWEEN_MS = 320.0

    /**
     * 截断行高亮的时间平滑常数（毫秒）。
     *
     * 从 70ms 降到 20ms：目标到 1 时仍会平滑追过去（不会瞬移），但持续滞后从 ~62ms
     * 压到 ~15ms。正常行的连续推进已由 ScanSmoother 直接跟随，不再叠加追赶延迟。
     */
    private val SCAN_EASE_TAU_MS = 20.0


    /** 封面取色过渡时长（毫秒）。 */
    private val accentTweenMs = 420.0

    private val romajiFontRatio = 0.62

    /** 罗马音行中心相对主行中心上移多少（以主行字号为单位）。 */
    private val romajiRowOffsetEm = 1.05

    /** 罗马音的独立平滑器：不能和主行共用，否则两行的追赶会互相拉扯。 */
    private val romajiScanSmoother = ScanSmoother()

    private fun proportionalFraction(frame: LyricsFrame, leadMs: Int = 0): Double? {
        val span = frame.lineEndMs - frame.lineStartMs
        if (span <= 0) return 1.0
        return ((frame.positionMs + leadMs - frame.lineStartMs).toDouble() / span).coerceIn(0.0, 1.0)
    }

    // ── 字体 ────────────────────────────────────────────────────────────

    private fun font(family: String, size: Double, bold: Boolean): Font {
        val px = size.coerceIn(6.0, 200.0).toFloat()
        // 内置 MiSans VF：不走系统字体查找（用户没装也能用，且和调校时完全一致）
        if (EmbeddedFont.isEmbedded(family)) {
            return EmbeddedFont.derive(px, bold)
        }
        val base = baseFont(family, bold)
        val key = FontKey(base.fontName, px, bold)
        return fontCache.getOrPut(key) { base.deriveFont(px) }
    }

    /**
     * 解析出一个基准字体（大小 12，供 deriveFont 用）。
     *
     * **逐名字轮着来；每个名字先按文件找精确字重，再退回已注册家族。**
     *
     * 顺序不能反过来。`FontLoader` 加载字体会调用 `registerFont`，而它只让家族表里
     * 出现**当前加载的那一个字面**：启动时 bold=true 只注册了粗体面，之后
     * `Font(name, PLAIN)` 仍会落回粗体——表现就是「启动时是粗体，关掉加粗没反应；
     * 启动时不是粗体则正常（常规面 + 合成粗体）」。
     *
     * 先按文件找还顺带覆盖了 `SourceHanSansSC-Bold.otf` 这类「文件在、但没注册进
     * 系统」的情况。逐名字处理也保留了原来的回退顺序：第一个候选名字有文件/家族
     * 就直接用，不会因为先扫了整张家族表而误命中回退链里的 Noto。
     */
    private fun baseFont(requested: String, bold: Boolean): Font {
        val key = BaseFontKey(requested, bold)
        baseFontCache[key]?.let { return it }

        val families = availableFamilies ?: loadFamilies().also { availableFamilies = it }
        val names = buildList {
            requested.split(',').forEach { add(it.trim().trim('"', '\'')) }
            addAll(FALLBACK_FAMILIES)
        }

        val resolved = run {
            for (name in names) {
                if (name.isEmpty()) continue
                // 先按文件取精确字重，避免命中「只注册了一个字面」的不完整家族
                FontLoader.loadByName(name, bold)?.let { return@run it }
                if (families.contains(name)) {
                    return@run Font(name, if (bold) Font.BOLD else Font.PLAIN, 12)
                }
            }
            Font(Font.SANS_SERIF, if (bold) Font.BOLD else Font.PLAIN, 12)
        }
        baseFontCache[key] = resolved
        return resolved
    }

    private fun loadFamilies(): Set<String> = try {
        GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
    } catch (_: Throwable) {
        emptySet()
    }

    private fun ellipsize(g: Graphics2D, text: String, maxWidth: Int): String {
        val fm = g.fontMetrics
        val sb = StringBuilder()
        for (ch in text) {
            if (fm.stringWidth("$sb$ch…") > maxWidth) break
            sb.append(ch)
        }
        return if (sb.isEmpty()) "" else "$sb…"
    }

    private fun alignX(left: Double, right: Double, contentWidth: Double, align: TextAlign): Double =
        when (align) {
            TextAlign.LEFT -> left
            TextAlign.CENTER -> left + (right - left - contentWidth) / 2.0
            TextAlign.RIGHT -> right - contentWidth
        }

    // ── 颜色 ────────────────────────────────────────────────────────────

    /**
     * ARGB 线性插值（纯函数，供文字取色过渡与测试使用）。
     * t 会被夹到 0..1；alpha 也参与插值。
     */
    internal fun lerpArgb(from: Int, to: Int, t: Double): Int {
        val k = t.coerceIn(0.0, 1.0)
        val a = (((from ushr 24) and 0xFF) + (((to ushr 24) and 0xFF) - ((from ushr 24) and 0xFF)) * k).toInt()
        val r = (((from shr 16) and 0xFF) + (((to shr 16) and 0xFF) - ((from shr 16) and 0xFF)) * k).toInt()
        val g = (((from shr 8) and 0xFF) + (((to shr 8) and 0xFF) - ((from shr 8) and 0xFF)) * k).toInt()
        val b = ((from and 0xFF) + ((to and 0xFF) - (from and 0xFF)) * k).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** 解析 #RRGGBB / #AARRGGBB；非法输入返回 fallback。 */
    private fun parseColor(spec: String, fallback: Int): Int {
        val t = spec.trim().removePrefix("#")
        return try {
            when (t.length) {
                6 -> (0xFF000000.toInt()) or t.toInt(16)
                8 -> t.toLong(16).toInt()
                else -> fallback
            }
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun effectiveFamily(s: RenderSettings, text: String): String {
        if (!EmbeddedFont.isEmbedded(s.fontFamily)) return s.fontFamily
        val sample = text
        return if (EmbeddedFont.canDisplay(sample)) {
            s.fontFamily
        } else {
            // 显式找能显示该脚本的物理字体（逻辑字体 SansSerif 在部分系统不会回退，
            // 会画成小方框）
            EmbeddedFont.fallbackFamilyFor(sample) ?: Font.SANS_SERIF
        }
    }

    private fun resolveForeground(s: RenderSettings, nowNanos: Long): Int =
        when (s.foregroundMode) {
            ForegroundMode.LIGHT -> LIGHT_FOREGROUND
            ForegroundMode.DARK -> DARK_FOREGROUND
            ForegroundMode.CUSTOM -> parseColor(s.foregroundColor, LIGHT_FOREGROUND)
            ForegroundMode.SYSTEM ->
                if (Win32.isSystemLightTheme()) DARK_FOREGROUND else LIGHT_FOREGROUND
            ForegroundMode.MONET, ForegroundMode.MONET_GRADIENT -> {
                // 封面已就绪但没有可提取颜色（黑白/灰度）：用单色莫奈兜底，
            // 不能像"封面还没解码"那样沿用上一首的彩色
            val target = (Monet.tones(frameCover) ?: Monet.monochromeTones(frameCover))
                ?.lyric?.rgb
                if (target != null && target != fgTo) {
                    fgFrom = currentForeground(nowNanos)
                    fgTo = target
                    fgStartNanos = nowNanos
                }
                // 新封面还没解码完时 target=null：保留上一首的取色，不要闪白
                currentForeground(nowNanos) ?: fgTo ?: LIGHT_FOREGROUND
            }
        }

    /** 当前过渡中的文字颜色；没有过渡时返回 null。 */
    private fun currentForeground(nowNanos: Long): Int? {
        val to = fgTo ?: return null
        val from = fgFrom ?: return to
        if (from == to) return to
        val t = ((nowNanos - fgStartNanos) / 1_000_000.0 / FG_TWEEN_MS).coerceIn(0.0, 1.0)
        if (t >= 1.0) {
            // 过渡结束：把起点收敛到终点，hasPendingForegroundTween() 才会归 false
            fgFrom = to
            return to
        }
        return lerpArgb(from, to, t)
    }

    /**
     * 第二行的实际透明度。
     *
     * 原版对三种内容用了三套不同的透明度（见 companion 里的出处），
     * 所以这里要按类型取，不能用一个常量。
     */
    private fun secondLineAlpha(kind: SecondLineKind): Double = when (kind) {
        SecondLineKind.TRANSLATION -> TRANSLATION_LINE_ALPHA
        SecondLineKind.NEXT -> NEXT_LINE_ALPHA
        SecondLineKind.PLACEHOLDER -> PLACEHOLDER_LINE_ALPHA
        SecondLineKind.ROMAJI -> ROMAJI_LINE_ALPHA
    }

    private fun multiplyAlpha(color: Int, factor: Double): Int {
        val a = ((color ushr 24) and 0xFF) * factor.coerceIn(0.0, 1.0)
        return (a.toInt().coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF)
    }

    private fun argb(color: Int): Color =
        Color(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, color ushr 24 and 0xFF)

    /**
     * 绘制用的渲染提示。
     *
     * - **灰度抗锯齿**（`VALUE_TEXT_ANTIALIAS_ON`）：透明底上用 LCD 子像素抗锯齿，
     *   半透明像素边缘会出现彩色描边。
     * - **分数度量**（`VALUE_FRACTIONALMETRICS_ON`）：对齐原版 CSS 的
     *   `text-rendering: geometricPrecision`——不做度量取整，字符推进用分数值。
     */
    private fun applyTextHints(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_ON
        )
        g.setRenderingHint(
            RenderingHints.KEY_FRACTIONALMETRICS,
            RenderingHints.VALUE_FRACTIONALMETRICS_ON
        )
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(
            RenderingHints.KEY_INTERPOLATION,
            RenderingHints.VALUE_INTERPOLATION_BILINEAR
        )
    }

    companion object {

        // ── 跨窗格共享的缓存 ─────────────────────────────────────────────
        //
        // 每个窗格各自持有一个 painter 实例（scratch 等可变缓冲必须逐实例），
        // 但纯缓存可以共享：四块屏画的是同一份歌词，掩膜键含几何量，
        // 几何不同的窗格自然各用各的条目，几何相同的直接复用。
        /** 字体缓存共享：Font 对象不大，但同名字体不必每窗格各解析一次。 */
        private val fontCache = ConcurrentHashMap<FontKey, Font>()
        private val baseFontCache = ConcurrentHashMap<BaseFontKey, Font>()

        /** 掩膜 LRU（含阴影）。LinkedHashMap 非线程安全，跨窗格访问必须带锁。 */
        private val maskCacheLock = Any()
        private val maskCache = object : LinkedHashMap<MaskKey, MaskEntry>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MaskKey, MaskEntry>?): Boolean =
                size > 20
        }

        /** 文本宽度 LRU：背景收缩每帧量宽太浪费，同一行量一次就够。 */
        private val widthCache = object : LinkedHashMap<Pair<String, Font>, Int>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, Font>, Int>?): Boolean =
                size > 128
        }

        private fun textWidth(g: Graphics2D, font: Font, text: String): Int {
            if (text.isEmpty()) return 0
            val key = text to font
            synchronized(maskCacheLock) { widthCache[key] }?.let { return it }
            g.font = font
            val w = g.fontMetrics.stringWidth(text)
            synchronized(maskCacheLock) { widthCache[key] = w }
            return w
        }

        private fun cachedMask(key: MaskKey): MaskEntry? =
            synchronized(maskCacheLock) { maskCache[key] }

        private fun putMask(key: MaskKey, entry: MaskEntry) {
            synchronized(maskCacheLock) { maskCache[key] = entry }
        }
        // ── 透明度体系：逐个对着原版 TaskbarLyrics 的源码抄 ──────────────────
        //
        // 来源：TaskbarLyrics.App/ForegroundColorPolicy.cs
        //   PrimaryTextOpacityRatio     = 0.90   （当前行）
        //   SecondaryTextOpacityRatio   = 0.60   （未唱）
        //   TranslationTextOpacityRatio = 0.70   （翻译）
        // 再叠一层 CSS 的 opacity：
        //   .current-line { opacity: 0.98 }
        //   .next-line    { opacity: 0.72 }
        //   翻译占位行    { opacity: 0.55 }

        /** 当前行的**基础不透明度**：`app.js` 的 `currentLineRestOpacity`。 */
        const val LINE_ELEMENT_OPACITY = 0.98

        /** 第二行的**基础不透明度**：`style.css` 的 `.next-line`。 */
        const val SECOND_ROW_ELEMENT_OPACITY = 0.72

        /** 原版 `SecondaryTextOpacityRatio`：未唱部分的颜色倍率。 */
        const val SECONDARY_TEXT_RATIO = 0.60

        /** 原版 `PrimaryTextOpacityRatio`：已唱部分的颜色倍率。 */
        const val PRIMARY_TEXT_RATIO = 0.90

        /** 当前行「已唱」的**合成结果**：0.90 × 0.98 = 0.882（只用于校验，不直接绘制）。 */
        const val SUNG_ALPHA = PRIMARY_TEXT_RATIO * LINE_ELEMENT_OPACITY

        /** 当前行「未唱」：0.60 × 0.98 = 0.588 */
        const val UNSUNG_ALPHA = SECONDARY_TEXT_RATIO * LINE_ELEMENT_OPACITY

        /**
         * 扫描覆盖层的 alpha：0.745 × 0.98 = 0.730。
         *
         * **不是** primary 的值。原版由「叠加补偿」公式反解：
         * `overlay = (primaryAlpha − secondaryAlpha) × 255 / (255 − secondaryAlpha)`
         * ⇒ `(229 − 153) × 255 / 102 = 190`，即 0.745。
         *
         * 叠加后：0.43 + 0.894 × (1 − 0.43) ≈ 0.94——已唱与未唱的亮度差
         * 从原版的 0.29 拉大到 ~0.51，扫过/未扫的辨识度明显更强。
         */
        const val WORD_SCAN_OVERLAY_ALPHA = (232.0 / 255.0) * LINE_ELEMENT_OPACITY

        /** 扫描行的未唱底色占比（原版 SecondaryTextOpacityRatio=0.60，这里压得更暗以拉大对比）。 */
        const val SCAN_UNSUNG_RATIO = 0.44

        /** 长音强调：逐字单元时长超过它（毫秒）才触发呼吸增亮。 */
        const val LONG_NOTE_MS = 1300L

        /** 长音强调的增亮上限（叠加在已唱层之上的比例，0..1）。 */
        const val EMPHASIS_ALPHA = 0.55

        /** 翻译行：0.70 × 1.0 */
        const val TRANSLATION_LINE_ALPHA = 0.70

        /** 下一句歌词：0.60 × 0.72 = 0.432 */
        const val NEXT_LINE_ALPHA = SECONDARY_TEXT_RATIO * SECOND_ROW_ELEMENT_OPACITY

        /** 无翻译时把下一句当占位：0.70 × 0.55 = 0.385 */
        const val PLACEHOLDER_LINE_ALPHA = 0.70 * 0.55

    /** 罗马音：介于译文（0.70）与下一句（约 0.43）之间 */
    const val ROMAJI_LINE_ALPHA = 0.62

    /** 罗马音行的整体不透明度（比译文更淡一点，避免抢主行） */
    const val ROMAJI_ROW_ALPHA = 0.78

    /** 还没唱到的罗马音单元的不透明度（唱到后渐亮到 1.0） */
    const val ROMAJI_DIM_ALPHA = 0.42

        // ── 行切换过渡：全部来自 `Web/Lyrics/app.js` 与 `style.css` ──────────

        /** `.current-line.leaving { opacity: 0.16 }` */
        const val LEAVING_END_OPACITY = 0.16

        /** `.current-line.leaving { transform: scale(0.972) }` */
        const val LEAVING_END_SCALE = 0.972

        /** 扫描边界的羽化宽度（em）：原版 `--word-scan-feather-width: 0.12em`。 */
        const val WORD_SCAN_FEATHER_EM = 0.12

        // ── 文字阴影：原版 CSS `text-shadow: 0 1px 2px rgba(0, 0, 0, 0.36)` ──

        const val SHADOW_ALPHA = 0.36
        const val SHADOW_OFFSET_Y = 1.0

        /** CSS 的 blur radius，对应高斯 σ = radius / 2，即 σ = 1 DIP。 */
        const val SHADOW_BLUR_RADIUS = 2.0

        const val BORDER_ALPHA = 0.35

        /**
         * 第二行字号相对主行的比例。
         * 来源：原版 `Web/Lyrics/app.js` 的 `updateMetrics()`：
         * `nextSize = max(9 * scale, currentSize * 0.92)`
         *
         * 它同时就是提升动画的**起始缩放**（`promotionStartScale = nextSize / currentSize`）。
         */
        const val SECOND_FONT_RATIO = 0.92

        const val LIGHT_FOREGROUND = 0xFFFFFFFF.toInt()
        const val DARK_FOREGROUND = 0xFF111827.toInt()

        val lutCache = ConcurrentHashMap<Int, IntArray>()

        /**
         * 字体回退链。
         *
         * 原版自带的是 **思源黑体 / Source Han Sans SC Bold**。
         * 本机装的 `SourceHanSansSC-*.otf` 注册后**家族名是本地化的「思源黑体」**，
         * 只写英文名一行都命中不了，会静默退到 Noto——字重因此差一档。
         * 「Noto Sans SC」与思源黑体是同一款字体的两个名字（Adobe × Google 合作命名）。
         */
        val FALLBACK_FAMILIES = listOf(
            "思源黑体", "Source Han Sans SC", "Source Han Sans CN", "思源黑体 CN",
            "Noto Sans SC", "Noto Sans SC Medium", "Noto Sans CJK SC",
            "Microsoft YaHei UI", "微软雅黑",
            "SimHei", "黑体", "SimSun", "Segoe UI"
        )

        /** 预热是否已经做过。这是**进程级**的一次性成本，做一次就够。 */
        @Volatile
        private var preloaded = false

        /**
         * 预热：把 Java2D 第一次文字布局的开销挪到**没有观众**的时候付掉。
         *
         * 本机实测（见 `FirstPaintCostProbe`）：第一帧 **636ms**，之后每帧 **0.4ms**，
         * 差三个数量级；而且它是**全局**的——再 new 一个绘制器，它的第一帧也只要 7ms。
         * 花掉的基本是字体子系统的初始化。
         *
         * 非预热不可的理由：这笔开销落点正好是**第一帧与第二帧之间**，
         * 而淡入的时间线是从第一帧起算的。于是首帧以全透明上屏，
         * 七百多毫秒后第二帧一算进度——已经 100%，直接满亮度。
         * 用户看到的仍旧是"啪一下出现"，那 300ms 的过渡等于白写。
         *
         * 调用时机必须是**建窗口之前**（上层 `TaskbarRenderer` 负责）：
         * 那时窗口都还不存在，画面上一个像素都没有，这几百毫秒纯粹是白等，
         * 谁也看不出来。
         */
        fun preload(s: RenderSettings) {
            if (preloaded) {
                return
            }
            preloaded = true
            if (EmbeddedFont.isEmbedded(s.fontFamily)) {
                EmbeddedFont.preload()
            }
            val frame = LyricsFrame(
                mainText = PRELOAD_TEXT,
                secondText = null,
                cover = null,
                cells = emptyList(),
                positionMs = 0L,
                lineStartMs = 0L,
                lineEndMs = 1L,
                secondKind = SecondLineKind.NEXT
            )
            try {
                val probe = BufferedImage(
                    PRELOAD_SIZE, PRELOAD_SIZE, BufferedImage.TYPE_INT_ARGB_PRE
                )
                LyricsPainter().paint(probe, frame, s, 1.0, null, 0.0)
            } catch (t: Throwable) {
                // 预热失败不耽误正事：最坏情况是退回"第一帧慢"，不至于画不出来
                println("[TaskbarLyrics] 预热失败（忽略）：${t.message}")
            }
        }

        /** 预热用的画布尺寸，够触发一次完整的排版与掩膜流程即可。 */
        private const val PRELOAD_SIZE = 64

        /** 预热用的文本：含 CJK 字符，确保命中的正是歌词那套字形路径。 */
        private const val PRELOAD_TEXT = "预热字形"
    }
}
