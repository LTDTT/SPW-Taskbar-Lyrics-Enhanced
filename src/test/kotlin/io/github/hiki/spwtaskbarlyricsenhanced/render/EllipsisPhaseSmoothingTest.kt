package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 省略号相位在行内只前进：位置时钟重同步造成的回退会被吃掉。
 * 真正的拖回进度由调用方（位置回退检测）清空状态。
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
    fun `clock resync backward jump is suppressed too`() {
        // 位置时钟重同步可能回退较多；行内一律不后退
        assertEquals(0.50, painter.smoothEllipsisPhase(0.50, 0.10), 1e-9)
    }

    @Test
    fun `values are clamped`() {
        assertEquals(1.0, painter.smoothEllipsisPhase(0.9, 1.4), 1e-9)
        assertEquals(0.0, painter.smoothEllipsisPhase(null, -1.0), 1e-9)
    }
}
