package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 频谱样式扩展：四种形态都要能画、且不出界。
 *
 * 这里只做几何级断言（有无像素、包围盒），像素级基线由 RenderGoldenTest 负责。
 */
class VizStyleTest {

    private val w = 240
    private val h = 120
    private val levels = floatArrayOf(0.6f, 0.25f, 0.9f, 0.1f)

    private class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    private fun render(s: RenderSettings): Pair<IntArray, Box?> {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        try {
            VizBars.paint(g, 20.0, 10.0, 80.0, 100.0, levels, s, Color.WHITE)
        } finally {
            g.dispose()
        }
        val px = IntArray(w * h)
        img.getRGB(0, 0, w, h, px, 0, w)
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1
        var any = false
        for (y in 0 until h) for (x in 0 until w) {
            if (((px[y * w + x] ushr 24) and 0xFF) > 8) {
                any = true
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
        return px to if (any) Box(x0, y0, x1, y1) else null
    }

    @Test
    fun `every style paints inside its box`() {
        for (style in VizStyle.entries) {
            val s = RenderSettings().copy(vizStyle = style, vizSizePercent = 100, vizBarWidthPercent = 100)
            val (_, box) = render(s)
            assertTrue(box != null, "$style 应当画出内容")
            // 绘制区域是 x=20..100、y=10..110，留 2px 余量给圆角/辉光
            assertTrue(box!!.x0 >= 18 && box.x1 <= 102, "$style 横向出界：$box.x0..$box.x1")
            assertTrue(box.y0 >= 8 && box.y1 <= 112, "$style 纵向出界：$box.y0..$box.y1")
        }
    }

    @Test
    fun `bar width setting widens the bars`() {
        val narrow = render(RenderSettings().copy(vizBarWidthPercent = 60)).second!!
        val wide = render(RenderSettings().copy(vizBarWidthPercent = 200)).second!!
        val narrowPerBar = (narrow.x1 - narrow.x0)
        val widePerBar = (wide.x1 - wide.x0)
        println("[viz] narrow=$narrowPerBar wide=$widePerBar")
        assertTrue(widePerBar > narrowPerBar, "柱宽调大后整组应更宽")
    }

    @Test
    fun `layout width is independent of style`() {
        val a = VizBars.width(100.0, 100)
        val b = VizBars.width(100.0, 100, bars = 4)
        assertEquals(a, b)
        assertTrue(a > 0)
    }

    @Test
    fun `dots style lights fewer pixels than bars at the same level`() {
        val bars = render(RenderSettings().copy(vizStyle = VizStyle.BARS)).first
        val dots = render(RenderSettings().copy(vizStyle = VizStyle.DOTS)).first
        fun ink(px: IntArray) = px.count { ((it ushr 24) and 0xFF) > 8 }
        assertTrue(ink(dots) < ink(bars), "圆点比柱子的覆盖面积小（dots=${ink(dots)}, bars=${ink(bars)}）")
    }
}
