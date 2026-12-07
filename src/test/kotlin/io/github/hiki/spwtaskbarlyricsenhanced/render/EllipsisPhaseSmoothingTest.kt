package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 省略号尾部进度的抖动抑制：小幅回退保持，明显回退接受。
 */
class EllipsisPhaseSmoothingTest {

    private val painter = LyricsPainter()

    @Test
    fun `first value passes through`() {
        assertEquals(0.30, painter.smoothEllipsisPhase(null, 0.30), 1e-9)
    }

    @Test
    fun `advance is accepted`() {
        assertEquals(0.50, painter.smoothEllipsisPhase(0.30, 0.50), 1e-9)
    }

    @Test
    fun `small backward jitter is suppressed`() {
        assertEquals(0.50, painter.smoothEllipsisPhase(0.50, 0.45), 1e-9)
    }

    @Test
    fun `large backward jump is accepted`() {
        assertEquals(0.10, painter.smoothEllipsisPhase(0.50, 0.10), 1e-9)
    }

    @Test
    fun `values are clamped`() {
        assertEquals(1.0, painter.smoothEllipsisPhase(0.9, 1.4), 1e-9)
        assertEquals(0.0, painter.smoothEllipsisPhase(null, -1.0), 1e-9)
    }
}
