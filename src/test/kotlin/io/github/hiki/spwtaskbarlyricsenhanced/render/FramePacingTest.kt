package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 动画节拍：能用 vblank 就用，低性能/无 dwmapi 退回定时器。
 */
class FramePacingTest {

    @Test
    fun `animations use vblank when available`() {
        assertTrue(usesVblankPacing(animating = true, lowPerformance = false, dwmAvailable = true))
    }

    @Test
    fun `low performance keeps the timer`() {
        assertFalse(usesVblankPacing(animating = true, lowPerformance = true, dwmAvailable = true))
    }

    @Test
    fun `no dwmapi falls back to the timer`() {
        assertFalse(usesVblankPacing(animating = true, lowPerformance = false, dwmAvailable = false))
    }

    @Test
    fun `idle frames never use vblank`() {
        assertFalse(usesVblankPacing(animating = false, lowPerformance = false, dwmAvailable = true))
    }
}
