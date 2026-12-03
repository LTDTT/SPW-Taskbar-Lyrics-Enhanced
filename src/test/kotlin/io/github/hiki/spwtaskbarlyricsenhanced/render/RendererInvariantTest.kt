package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 渲染**结构不变量**：与字体无关，因此能在 CI 上跑（不像像素基线那样依赖本机字体）。
 *
 * 背景：`RenderGoldenTest` 是逐像素基线，只有装了同款字体的机器才能比对，
 * 默认跳过；而真正容易改坏的东西往往是**几何/层级**，不是某几个抗锯齿像素：
 *
 * - 逐字扫描的边界有没有跟着已唱宽度走；
 * - 封面的占位有没有让文字右移对应的宽度；
 * - 阴影是不是只落在文字下方（而不是四周描边）；
 * - 「背景随歌词收缩」是不是真的收窄了。
 *
 * 这些用"两次渲染求差集"就能验证，且对所有字体都成立。
 */
class RendererInvariantTest {

    private val w = 900
    private val h = 60
    private val dpi = 1.0

    private fun settings(scan: Boolean = false, cover: Boolean = false, shrink: Boolean = false) =
        RenderSettings(
            foregroundMode = ForegroundMode.CUSTOM,
            foregroundColor = "#FFFFFF",
            showBackground = false,
            showCover = cover,
            showTextShadow = false,
            bgShrink = shrink,
            wordScanning = scan,
            layoutScalePercent = 100,
            fontSize = 20f
        )

    /** 4 个等长单元，位置 2000ms 时正好走完一半。 */
    private fun halfSungFrame(cells: List<LyricCell>, position: Long) = LyricsFrame(
        mainText = "ABCDEFGHIJ",
        secondText = null,
        cover = null,
        cells = cells,
        positionMs = position,
        lineStartMs = 0L,
        lineEndMs = 4_000L
    )

    private val cells = (0 until 4).map { i ->
        LyricCell(
            startMs = i * 1_000L,
            endMs = (i + 1) * 1_000L,
            text = "AB".substring(0, 1) + "CDEFGHIJ".substring(i * 2, i * 2 + 1)
        )
    }

    private fun render(
        s: RenderSettings,
        frame: LyricsFrame,
        frames: Int = 10,
        cover: BufferedImage? = null
    ): IntArray {
        val painter = LyricsPainter()
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        val f = if (cover != null) frame.copy(cover = cover, coverKey = "inv") else frame
        repeat(frames) { i ->
            painter.paint(img, f, s, dpi, null, 0.0, 1_000_000_000L + i * 16_000_000L)
        }
        return (img.raster.dataBuffer as DataBufferInt).data.copyOf()
    }

    private fun alpha(p: Int) = (p ushr 24) and 0xFF

    private class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    private fun boxOf(px: IntArray, threshold: Int = 32): Box? {
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (alpha(px[y * w + x]) > threshold) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
        return if (x1 < 0) null else Box(x0, y0, x1, y1)
    }

    private fun diffBox(a: IntArray, b: IntArray): Box? {
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (a[i] != b[i]) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
        return if (x1 < 0) null else Box(x0, y0, x1, y1)
    }

    @Test
    fun `scan boundary follows the sung width`() {
        // 注意：不能拿「开扫描」和「关扫描」相比——那是整行底色都不一样（0.588 vs 0.882），
        // 差集会覆盖整行。要比的是**两个不同进度**的扫描：差异只出现在两段边界之间。
        val noScan = render(settings(scan = false), halfSungFrame(cells, 2_000))
        val quarter = render(settings(scan = true), halfSungFrame(cells, 1_000))
        val threeQuarter = render(settings(scan = true), halfSungFrame(cells, 3_000))

        val ink = boxOf(noScan) ?: error("没有文字像素")
        val span = diffBox(quarter, threeQuarter) ?: error("25% 与 75% 的扫描应不同")

        val textWidth = (ink.x1 - ink.x0).toDouble()
        val from = (span.x0 - ink.x0) / textWidth
        val to = (span.x1 - ink.x0) / textWidth
        println("[invariant] ink=${ink.x0}..${ink.x1} scanDiff=${span.x0}..${span.x1} from=$from to=$to")

        // 两个进度之间的差集，左缘应接近 25%、右缘接近 75%（留出羽化与字宽误差）
        assertTrue(from in 0.10..0.45, "扫描差异的左缘应接近 25%，实际 $from")
        assertTrue(to in 0.60..0.95, "扫描差异的右缘应接近 75%，实际 $to")
    }

    @Test
    fun `cover slot shifts the text by cover width plus gap`() {
        // 封面用**全透明**图：占位（走布局）但不产生墨迹，这样测到的就是纯文字的位置
        val cover = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB_PRE)
        val frame = LyricsFrame("ABCDEFGHIJ", null, null, emptyList(), 0L, 0L, 4_000L)
        val without = render(settings(cover = false), frame)
        val with = render(settings(cover = true), frame, cover = cover)

        val a = boxOf(without) ?: error("无封面时应有文字")
        val b = boxOf(with) ?: error("有封面时应有内容")

        // 文字左缘的位移 = 封面边长 + 间距（都由 LyricsLayout 从设置算出，与字体无关）
        val layout = LyricsLayout.scale(dpi, settings())
        val boxH = LyricsLayout.boxHeightPx(h, layout, 100)
        val coverSize = LyricsLayout.coverSizePx(settings(), layout, boxH)
        val expectedShift = coverSize + (settings().coverGap * layout).toInt()
        val shift = b.x0 - a.x0
        println("[invariant] coverSize=$coverSize shift=$shift expected=$expectedShift")
        assertTrue(
            kotlin.math.abs(shift - expectedShift) <= 3,
            "文字应右移约 ${expectedShift}px（封面 + 间距），实际 $shift"
        )
    }

    @Test
    fun `shadow only darkens below the glyphs`() {
        val dark = settings().copy(showTextShadow = true)
        val noShadow = render(settings(), halfSungFrame(emptyList(), 0))
        val withShadow = render(dark, halfSungFrame(emptyList(), 0))

        val ink = boxOf(noShadow) ?: error("没有文字像素")
        val diff = diffBox(noShadow, withShadow) ?: error("开关阴影应改变画面")
        println("[invariant] inkY=${ink.y0}..${ink.y1} diffY=${diff.y0}..${diff.y1}")
        // 阴影 = 文字 alpha 的下移 + 模糊：模糊本身会向四周扩 1~3px，
        // 所以不能断言"只出现在下方"，只能断言"重心在下方、上方外扩很小"。
        assertTrue(
            diff.y0 >= ink.y0 - 4,
            "阴影不该在文字上方扩出太多（diff.y0=${diff.y0} ink.y0=${ink.y0}）"
        )
        assertTrue(
            diff.y1 > ink.y1,
            "阴影应向下延伸（diff.y1=${diff.y1} ink.y1=${ink.y1}）"
        )
    }

    @Test
    fun `background shrink narrows the pill for short text`() {
        val shortFrame = LyricsFrame("AB", null, null, emptyList(), 0L, 0L, 4_000L)
        val bg = settings(shrink = true).copy(showBackground = true, backgroundOpacity = 100)
        val px = render(bg, shortFrame)
        val box = boxOf(px, threshold = 8) ?: error("应画出背景胶囊")
        val width = box.x1 - box.x0 + 1
        println("[invariant] short-text pill width=$width / canvas=$w")
        assertTrue(
            width < w * 3 / 4,
            "短歌词时背景应收缩（实际 $width，画布 $w）"
        )
    }
}
