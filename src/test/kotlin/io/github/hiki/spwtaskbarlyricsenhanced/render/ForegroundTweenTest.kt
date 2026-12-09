package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 切歌时文字取色不应先闪白：取色过渡的插值本身是线性的、端点精确。
 */
class ForegroundTweenTest {

    private val painter = LyricsPainter()

    @Test
    fun `endpoints are exact`() {
        val white = 0xFFFFFFFF.toInt()
        val blue = 0xFF4CC2FF.toInt()
        assertEquals(white, painter.lerpArgb(white, blue, 0.0))
        assertEquals(blue, painter.lerpArgb(white, blue, 1.0))
    }

    @Test
    fun `midpoint blends channels`() {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        assertEquals(0xFF7F7F7F.toInt(), painter.lerpArgb(black, white, 0.5))
    }

    @Test
    fun `t is clamped`() {
        val a = 0xFF102030.toInt()
        val b = 0xFF405060.toInt()
        assertEquals(a, painter.lerpArgb(a, b, -1.0))
        assertEquals(b, painter.lerpArgb(a, b, 2.0))
    }

    @Test
    fun `alpha is interpolated too`() {
        val a = 0x00102030
        val b = 0x80102030.toInt()
        val mid = painter.lerpArgb(a, b, 0.5)
        assertEquals(0x40, (mid ushr 24) and 0xFF)
    }
}
