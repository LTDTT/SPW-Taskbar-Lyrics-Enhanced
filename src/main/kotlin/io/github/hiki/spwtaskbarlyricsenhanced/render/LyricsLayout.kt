package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.geom.Rectangle2D

/**
 * 版式计算。
 *
 * 这些公式**必须由绘制端与取图端共用**。
 *
 * 原因很具体：渲染器要提前把封面缩放成位图（缩放在 IO 侧的缓存里做，
 * 不能每帧做），而绘制端按同样的公式算贴图矩形。只要两边算出来差 1 像素，
 * `drawImage` 就会多做一次隐式缩放——画面立刻变糊，而且很难查。
 *
 * 基准：以 48 逻辑像素的任务栏高度为 1.0，再乘 DPI 缩放与用户的整体缩放。
 */
object LyricsLayout {

    /** 综合缩放系数：DPI（150% 时是 1.5）× 用户的整体缩放。 */
    fun scale(dpiScale: Double, settings: RenderSettings): Double =
        dpiScale * settings.layoutScalePercent / 100.0

    /** 背景胶囊与任务栏上下边缘之间的留白。 */
    fun verticalInset(layout: Double): Double = (2.0 * layout).coerceAtLeast(1.0)

    fun boxTop(layout: Double): Double = verticalInset(layout)

    fun boxHeight(windowHeight: Int, layout: Double): Double =
        (windowHeight - verticalInset(layout) * 2).coerceAtLeast(1.0)
    /** 背景（内容盒）的有效高度：自动高度 × 百分比。100 = 原样。 */
    fun boxHeightPx(windowHeight: Int, layout: Double, bgHeightPercent: Int): Double =
        boxHeight(windowHeight, layout) * bgHeightPercent / 100.0

    /**
     * 字号缩放系数：保证两行行距至少是字号的 [TEXT_PITCH_RATIO] 倍。
     *
     * 背景高度百分比会压小行中心之间的距离；字号若不跟着缩，低值下两行会叠成一行。
     * 但也不该无条件等比缩小（89% 这种只是轻微下调的高度不该改变字号），
     * 所以按"实际行距 / 期望行距"取系数：只有行距真的不够时才缩字号。
     *
     * @param rowPitch 当前行距（两个行中心的距离，已按背景高度缩放）
     * @param fontPx 未缩放的主行字号（物理像素）
     */
    fun contentScaleForPitch(rowPitch: Double, fontPx: Double): Double {
        if (fontPx <= 0.0) return 1.0
        return (rowPitch / (fontPx * TEXT_PITCH_RATIO)).coerceIn(0.4, 1.0)
    }

    /** 有效盒顶：缩放后在原盒带里垂直居中。 */
    fun boxTopPx(windowHeight: Int, layout: Double, bgHeightPercent: Int): Double {
        val full = boxHeight(windowHeight, layout)
        return boxTop(layout) + (full - full * bgHeightPercent / 100.0) / 2.0
    }

    /** 有效盒宽：窗口宽度 × 百分比。 */
    fun boxWidthPx(windowWidth: Int, bgWidthPercent: Int): Double =
        windowWidth * bgWidthPercent / 100.0

    /** 有效盒左缘：收放后水平居中。 */
    fun boxLeftPx(windowWidth: Int, bgWidthPercent: Int): Double =
        (windowWidth - boxWidthPx(windowWidth, bgWidthPercent)) / 2.0

    /**
     * 背景高度缩放后的两行中心。百分比 100 时与 [rowCenters] 逐位一致：
     * 布局以原版公式为基准，缩放只做相对盒顶的线性映射。
     */
    fun rowCentersScaled(
        windowHeightPx: Int, layout: Double, bgHeightPercent: Int
    ): Pair<Double, Double> {
        val (a, b) = rowCenters(windowHeightPx, layout)
        val k = bgHeightPercent / 100.0
        val t = boxTop(layout)
        val tp = boxTopPx(windowHeightPx, layout, bgHeightPercent)
        return tp + (a - t) * k to tp + (b - t) * k
    }

    /** 背景高度缩放后的歌词视口。百分比 100 时与 [viewportRect] 逐位一致。 */
    fun viewportRectScaled(
        windowWidthPx: Int, windowHeightPx: Int, layout: Double, bgHeightPercent: Int
    ): Rectangle2D.Double {
        val r = viewportRect(windowWidthPx, windowHeightPx, layout)
        val k = bgHeightPercent / 100.0
        val t = boxTop(layout)
        val tp = boxTopPx(windowHeightPx, layout, bgHeightPercent)
        return Rectangle2D.Double(r.x, tp + (r.y - t) * k, r.width, r.height * k)
    }

    /**
     * 绘制歌词时用的视口：在 [viewportRectScaled] 基础上**上下各留一段余量**。
     *
     * [viewportRectScaled] 故意把滚动行裁在视口边缘（AMLL 式），但它没有算字形
     * 上缘/下缘、长音强调的抬升与放大。背景高度百分比调小（例如 89%）时，
     * 视口变矮而字号不变，长音"上浮"的那一下就会在顶部被裁掉一条。
     * 这里按字号留余量：滚动裁剪的观感几乎不变，但字形不会被切。
     */
    fun viewportRectForDrawing(
        windowWidthPx: Int,
        windowHeightPx: Int,
        layout: Double,
        bgHeightPercent: Int,
        fontPx: Double
    ): Rectangle2D.Double {
        val vp = viewportRectScaled(windowWidthPx, windowHeightPx, layout, bgHeightPercent)
        val pad = maxOf(4.0, fontPx * 0.45)
        return Rectangle2D.Double(vp.x, vp.y - pad, vp.width, vp.height + pad * 2.0)
    }

    /** 封面在屏幕上的**实际像素边长**。取图与贴图都以此为准。 */
    fun coverSizePx(settings: RenderSettings, layout: Double, boxHeight: Double): Int =
        (settings.coverSizePercent / 100.0 * boxHeight).coerceIn(8.0, boxHeight).toInt()

    /** 封面圆角**半径**（像素）。圆角在取图时烘焙进位图，所以这里要和取图用同一个值。 */
    fun coverRadiusPx(settings: RenderSettings, sizePx: Int): Int =
        (settings.coverRadiusPercent / 100.0 * sizePx).toInt().coerceIn(0, sizePx / 2)

    /**
     * 窗口宽度（物理像素）。
     *
     * 固定宽度是**绝对值**语义（对齐原版 `WindowWidth`）：允许超出空闲区，最多铺满
     * 整条任务栏。旧实现把它夹在空闲区宽度上——空闲区只有 558px 时，滑块拖过约
     * 372（逻辑）就再也不动，表现为「固定宽度设置到一定数值后就没有变化了」。
     * 窗口是点击穿透的（`WS_EX_TRANSPARENT`），铺到任务栏按钮上方不影响点击。
     *
     * 非固定模式按空闲区百分比给，天然不会超过空闲区。
     */
    fun windowWidthPx(
        settings: RenderSettings, scale: Double, slotWidth: Int, taskbarWidth: Int
    ): Int {
        val raw = if (settings.fixedWidthDp > 0) {
            (settings.fixedWidthDp * scale).toInt()
        } else {
            (slotWidth * settings.widthPercent / 100.0).toInt()
        }
        return raw.coerceIn(MIN_WINDOW_WIDTH, maxOf(MIN_WINDOW_WIDTH, taskbarWidth))
    }

    /** 窗口最小宽度，物理像素。 */
    const val MIN_WINDOW_WIDTH = 120

    // ── 以下常量全部来自原版 LyricsLayoutMetrics.cs（单位：DIP）──────────────

    /** 宿主窗口的水平内边距，封面就从这个位置开始。 */
    const val HOST_HORIZONTAL_PADDING = 8.0

    /** 歌词面板的左内边距。 */
    const val PANE_LEFT_PADDING = 2.0

    /** 两行行距至少是字号的多少倍（低于此值就缩字号） */
    private const val TEXT_PITCH_RATIO = 0.9

    private const val HOST_VERTICAL_PADDING = 3.0
    private const val PANE_TOP_PADDING = 3.0
    private const val VIEWPORT_DESCENDER_BUFFER = 2.0
    private const val PRIMARY_OFFSET_Y = 1.0
    private const val SECONDARY_OFFSET_Y = 1.0

    /**
     * 两行歌词的垂直中心（窗口坐标，像素）。
     *
     * 复刻原版的算法（`LyricsLayoutMetrics` 的常量 + 前端 `updateMetrics()`）：
     * 先扣掉上下边距、面板顶距与下伸部缓冲，剩下的高度**两行平分**，
     * 每行在自己的格子里垂直居中，再各加一点纵向偏移。
     *
     * 用模型而不是拍脑袋的百分比，好处是换任一行高/边距都能自洽地跟着变。
     */
    fun rowCenters(windowHeightPx: Int, layout: Double): Pair<Double, Double> {
        if (layout <= 0) return 0.0 to 0.0
        val windowHeightDp = windowHeightPx / layout
        val available = (
            windowHeightDp - HOST_VERTICAL_PADDING * 2 - PANE_TOP_PADDING - VIEWPORT_DESCENDER_BUFFER
            ).coerceAtLeast(2.0)
        val rowHeight = kotlin.math.floor(available / 2.0)
        val rowGap = available - rowHeight * 2
        val firstTop = HOST_VERTICAL_PADDING + PANE_TOP_PADDING
        val first = firstTop + rowHeight / 2.0 + PRIMARY_OFFSET_Y
        val second = firstTop + rowHeight + rowGap + rowHeight / 2.0 + SECONDARY_OFFSET_Y
        return first * layout to second * layout
    }

    /**
     * 歌词视口（物理像素）。
     *
     * 原版的 `.viewport { overflow: hidden }`：歌词轨道只有两行高，
     * 换行滚动时旧行是从视口上边缘**被裁掉**的，不是淡出到看不见。
     * 少了这刀裁剪，滚出去的行会在窗口顶部再露出半截。
     */
    fun viewportRect(windowWidthPx: Int, windowHeightPx: Int, layout: Double): Rectangle2D.Double {
        if (layout <= 0) return Rectangle2D.Double(0.0, 0.0, 0.0, 0.0)
        val windowHeightDp = windowHeightPx / layout
        val top = (HOST_VERTICAL_PADDING + PANE_TOP_PADDING) * layout
        val bottom = (windowHeightDp - HOST_VERTICAL_PADDING) * layout
        return Rectangle2D.Double(
            0.0, top, windowWidthPx.toDouble(), (bottom - top).coerceAtLeast(1.0)
        )
    }
}
