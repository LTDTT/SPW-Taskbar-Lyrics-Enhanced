package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VizSourceTest {

    @Test
    fun levelsStayBounded() {
        val source = SimulatedVizSource(9, 42L)
        repeat(24) { i ->
            val values = source.levels(i * 16L, playing = true, sensitivity = 1f)
            assertEquals(9, values.size)
            for (v in values) {
                assertTrue(v in 0f..1f, "越界: $v")
            }
        }
    }

    @Test
    fun decaysToZeroWhenPaused() {
        val src = SimulatedVizSource()
        var now = 0L
        repeat(200) { src.levels(now, true, 1f); now += 16 }
        repeat(500) { src.levels(now, false, 1f); now += 16 }
        val ls = src.levels(now, false, 1f)
        for (v in ls) assertTrue(v < 0.02f, "暂停后应收敛到 0，实际 $v")
    }

    @Test
    fun respondsWhilePlaying() {
        val src = SimulatedVizSource()
        var now = 0L
        var maxSeen = 0f
        repeat(400) {
            for (v in src.levels(now, true, 1f)) maxSeen = maxOf(maxSeen, v)
            now += 16
        }
        assertTrue(maxSeen > 0.25f, "播放中应有明显律动，实际峰值 $maxSeen")
    }

    @Test
    fun deterministicForSameCallSequence() {
        val a = SimulatedVizSource()
        val b = SimulatedVizSource()
        var now = 0L
        repeat(100) {
            val la = a.levels(now, true, 1f)
            val lb = b.levels(now, true, 1f)
            for (i in la.indices) assertEquals(la[i], lb[i], "同序列应确定")
            now += 16
        }
    }

    @Test
    fun defaultIsFourBarsAndSharedSourceMatches() {
        // 数据源固定 9 个对数频段；显示层按 vizBars 聚合成 N 根柱
        assertEquals(4, VizLevels.levels(RenderSettings(vizLive = false)).size, "默认 4 柱")
        assertEquals(4, VizLevels.levels(RenderSettings(vizLive = false, vizBars = 4)).size)
        assertEquals(9, VizLevels.levels(RenderSettings(vizLive = false, vizBars = 9)).size)
        assertEquals(1, VizLevels.levels(RenderSettings(vizLive = false, vizBars = 1)).size)
    }

    @Test
    fun vizBarsWidthScalesAndClamps() {
        // 3:5 纤细柱；柱数可变时整组宽 = (5(n-1)+3) × 基准
        assertEquals(18.0, VizBars.width(32.0, 100, 4), 0.001)
        assertEquals(36.0, VizBars.width(64.0, 100, 4), 0.001)
        assertEquals(43.0, VizBars.width(32.0, 100, 9), 0.001)
        assertEquals(10.0, VizBars.width(32.0, 100, 1), 0.001)
        assertEquals(10.0, VizBars.width(1.0, 10, 4), 0.001)
        assertEquals(200.0, VizBars.width(400.0, 200, 9), 0.001)
    }

    @Test
    fun aggregateReducesBandsToBars() {
        val raw = FloatArray(9) { it / 8f }
        val out = VizLevels.aggregate(raw, 4)
        assertEquals(4, out.size)
        assertEquals(0.0625f, out[0], 0.001f)
        assertTrue(out[3] > out[0], "高段应更亮")
        assertEquals(9, VizLevels.aggregate(raw, 9).size)
    }

    @Test
    fun realSpectrumLineParsing() {
        val parsed = RealSpectrumSource.parseLevels("0.1,0.2,0.3,0.4")!!
        assertEquals(0.1f, parsed[0], 0.0001f)
        assertEquals(0.4f, parsed[3], 0.0001f)
        assertEquals(9, parsed.size)
        assertNull(RealSpectrumSource.parseLevels("READY"))
        assertNull(RealSpectrumSource.parseLevels("error:Init"))
        assertEquals(9, RealSpectrumSource.parseLevels("1,2,3")!!.size, "部分行补零到 9")
        assertNull(RealSpectrumSource.parseLevels("1,2,3,NaN"))
    }

    @Test
    fun colorParsing() {
        assertEquals(Color(0x4C, 0xC2, 0xFF), VizBars.parseColor("#4CC2FF"))
        assertNull(VizBars.parseColor("nope"))
        assertNull(VizBars.parseColor("#12345"))
    }


    @Test
    fun dominantColorPicksVividTone() {
        val red = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val g = red.createGraphics()
        g.color = Color.RED
        g.fillRect(0, 0, 16, 16)
        g.dispose()
        assertEquals(Color.RED, VizBars.dominantColor(red))

        val gray = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val g2 = gray.createGraphics()
        g2.color = Color(128, 128, 128)
        g2.fillRect(0, 0, 16, 16)
        g2.dispose()
        assertNull(VizBars.dominantColor(gray), "低饱和封面应回退渐变")
    }
}
