package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 帧统计：诊断用，也是「静止帧跳过」是否生效的证据来源。
 */
class FrameStatsTest {

    @Test
    fun `records average and max`() {
        val stats = FrameStats(window = 4)
        stats.record(1_000_000)
        stats.record(3_000_000)
        assertEquals(2_000_000.0, stats.averageNanos(), 1.0)
        assertEquals(3_000_000, stats.maxNanos())
        assertEquals(2, stats.paintedFrames)
    }

    @Test
    fun `skips are counted separately`() {
        val stats = FrameStats(window = 4)
        stats.record(1_000_000)
        stats.recordSkip()
        stats.recordSkip()
        assertEquals(1, stats.paintedFrames)
        assertEquals(2, stats.skippedFrames)
    }

    @Test
    fun `window slides`() {
        val stats = FrameStats(window = 2)
        stats.record(1_000_000)
        stats.record(1_000_000)
        stats.record(10_000_000)
        // 只保留最近两条：1ms 与 10ms
        assertEquals(5_500_000.0, stats.averageNanos(), 1.0)
        assertEquals(10_000_000, stats.maxNanos())
    }

    @Test
    fun `summary mentions both counts`() {
        val stats = FrameStats(window = 2)
        stats.record(2_000_000)
        stats.recordSkip()
        val text = stats.summary()
        assertTrue(text.contains("painted=1"), text)
        assertTrue(text.contains("skipped=1"), text)
        assertTrue(text.contains("avg="), text)
    }

    @Test
    fun `reset clears everything`() {
        val stats = FrameStats(window = 2)
        stats.record(1_000_000)
        stats.recordSkip()
        stats.reset()
        assertEquals(0, stats.paintedFrames)
        assertEquals(0, stats.skippedFrames)
        assertEquals(0.0, stats.averageNanos(), 1e-9)
    }

    @Test
    fun `empty stats are safe`() {
        val stats = FrameStats(window = 2)
        assertEquals(0.0, stats.averageNanos(), 1e-9)
        assertEquals(0, stats.maxNanos())
    }
}
