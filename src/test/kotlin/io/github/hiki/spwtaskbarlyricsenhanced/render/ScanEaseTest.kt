package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 截断行高亮的平滑推进：目标到 1 也不能瞬移（可见文字唱完时就会到 1）。
 */
class ScanEaseTest {

    private val painter = LyricsPainter()

    @Test
    fun `first sample jumps to target`() {
        assertEquals(0.25, painter.easeScanStep(null, 0.25, 16.0), 1e-9)
    }

    @Test
    fun `target one does not snap`() {
        // 这就是"跳"的来源：可见部分唱完时目标变 1，若直接返回 1 就会瞬移
        val next = painter.easeScanStep(0.40, 1.0, 16.0)
        assertTrue(next > 0.40, "应向前推进")
        assertTrue(next < 0.75, "不能一帧跳到 1：$next")
    }

    @Test
    fun `converges to one over time`() {
        var level = 0.40
        repeat(60) { level = painter.easeScanStep(level, 1.0, 16.0) }
        assertTrue(level > 0.99, "约 1 秒后应收满：$level")
    }

    @Test
    fun `never goes backwards`() {
        assertEquals(0.60, painter.easeScanStep(0.60, 0.30, 16.0), 1e-9)
    }

    @Test
    fun `zero dt keeps the value`() {
        assertEquals(0.50, painter.easeScanStep(0.50, 1.0, 0.0), 1e-9)
    }

    @Test
    fun `large dt is clamped`() {
        // 挂起/掉帧后 dt 可能很大：钳到 100ms，等价于最多跳 76% 剩余量
        val next = painter.easeScanStep(0.0, 1.0, 10_000.0)
        assertTrue(next in 0.0..1.0)
        assertTrue(next < 1.0, "仍不允许瞬移：$next")
    }
}
