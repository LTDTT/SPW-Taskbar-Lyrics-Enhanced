package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VizSourceTest {

    @Test
    fun levelsStayBounded() {
        val src = SimulatedVizSource(bars = 24)
        var now = 0L
        repeat(600) {
            val ls = src.levels(now, playing = true, sensitivity = 1.5f)
            assertEquals(24, ls.size)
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
    fun cornerPositions() {
        val screen = ScreenRect(0, 0, 2560, 1440)
        val (x, y) = VizWidget.cornerPosition(VizPosition.BOTTOM_RIGHT, screen, 1392, 240, 56, 24)
        assertEquals(2560 - 240 - 24, x)
        assertEquals(1392 - 56 - 24, y)
        val (x2, y2) = VizWidget.cornerPosition(VizPosition.TOP_LEFT, screen, 1392, 240, 56, 24)
        assertEquals(24, x2)
        assertEquals(24, y2)
    }

    @Test
    fun colorParsing() {
        assertEquals(Color(0x4C, 0xC2, 0xFF), VizWidget.parseColor("#4CC2FF"))
        assertNull(VizWidget.parseColor("nope"))
        assertNull(VizWidget.parseColor("#12345"))
    }
}