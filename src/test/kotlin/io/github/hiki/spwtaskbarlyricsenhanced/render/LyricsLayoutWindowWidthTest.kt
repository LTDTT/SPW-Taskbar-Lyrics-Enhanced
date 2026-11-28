package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 取窗宽规则：固定宽度是绝对值语义，允许超出空闲区、最多铺满整条任务栏。
 *
 * 回归背景：旧实现把固定宽度夹在空闲区宽度上，空闲区 558px 时滑块拖过约 372（逻辑）
 * 就再也没有变化——用户报的「固定宽度设置到一定数值后就没有具体变化了」。
 */
class LyricsLayoutWindowWidthTest {

    @Test
    fun fixedWidthWithinSlotUsesExactSize() {
        // 420 逻辑 × 1.5 = 630 物理；空闲区 800 足够宽
        val s = RenderSettings(fixedWidthDp = 420)
        assertEquals(630, LyricsLayout.windowWidthPx(s, 1.5, 800, 2560))
    }

    @Test
    fun fixedWidthExceedingSlotIsNoLongerClampedToSlot() {
        // 关键回归：旧实现在这里被夹到 558 就不动了
        val s = RenderSettings(fixedWidthDp = 600)
        assertEquals(900, LyricsLayout.windowWidthPx(s, 1.5, 558, 2560))
    }

    @Test
    fun fixedWidthIsCappedAtTaskbarWidth() {
        val s = RenderSettings(fixedWidthDp = 3840)
        assertEquals(2560, LyricsLayout.windowWidthPx(s, 1.5, 558, 2560))
    }

    @Test
    fun percentModeStaysWithinSlot() {
        val full = RenderSettings(fixedWidthDp = 0, widthPercent = 100)
        assertEquals(558, LyricsLayout.windowWidthPx(full, 1.5, 558, 2560))
        val half = RenderSettings(fixedWidthDp = 0, widthPercent = 50)
        assertEquals(279, LyricsLayout.windowWidthPx(half, 1.5, 558, 2560))
    }

    @Test
    fun tinyWidthClampsToMinimum() {
        val s = RenderSettings(fixedWidthDp = 1)
        assertEquals(LyricsLayout.MIN_WINDOW_WIDTH, LyricsLayout.windowWidthPx(s, 1.0, 558, 2560))
    }
}