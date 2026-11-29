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
        val src = SimulatedVizSource(bars = 4)
        var now = 0L
        repeat(600) {
            val ls = src.levels(now, playing = true, sensitivity = 1.5f)
            assertEquals(4, ls.size)
            for (v in ls) assertTrue(v in 0f..1f, "越界值 $v")
            now += 16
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
        assertEquals(4, SimulatedVizSource().levels(0, true, 1f).size)
        assertEquals(4, VizLevels.levels(RenderSettings(vizLive = false)).size)
    }

    @Test
    fun vizBarsWidthScalesAndClamps() {
        // 灵动岛几何：32px 基准下整组宽 21（3:6 柱宽间距）
        assertEquals(21.0, VizBars.width(32.0, 100), 0.001)
        assertEquals(42.0, VizBars.width(64.0, 100), 0.001)
        assertEquals(12.0, VizBars.width(1.0, 10), 0.001)
        assertEquals(200.0, VizBars.width(400.0, 200), 0.001)
    }

    @Test
    fun realSpectrumLineParsing() {
        assertEquals(listOf(0.1f, 0.2f, 0.3f, 0.4f).toFloatArray().toList(),
            RealSpectrumSource.parseLevels("0.1,0.2,0.3,0.4")!!.toList())
        assertNull(RealSpectrumSource.parseLevels("READY"))
        assertNull(RealSpectrumSource.parseLevels("error:Init"))
        assertNull(RealSpectrumSource.parseLevels("1,2,3"))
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
