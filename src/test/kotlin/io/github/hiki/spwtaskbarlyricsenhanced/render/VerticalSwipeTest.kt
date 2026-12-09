package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 垂直拖动手势：向上滑 = 下一首，向下滑 = 上一首（由上推动画承接）。
 */
class VerticalSwipeTest {

    private fun gesture() = PointerGesture(swipeThresholdPx = 60)

    @Test
    fun `swipe up reports up`() {
        val g = gesture()
        g.onPoll(0, true, 100, 100, HitRegion.TEXT, true, true)
        val event = g.onPoll(100, true, 100, 30, HitRegion.TEXT, true, true)
        assertTrue(event is PointerEvent.VerticalSwipe)
        assertEquals(-1, (event as PointerEvent.VerticalSwipe).direction)
    }

    @Test
    fun `swipe down reports down`() {
        val g = gesture()
        g.onPoll(0, true, 100, 20, HitRegion.TEXT, true, true)
        val event = g.onPoll(100, true, 100, 120, HitRegion.TEXT, true, true)
        assertTrue(event is PointerEvent.VerticalSwipe)
        assertEquals(1, (event as PointerEvent.VerticalSwipe).direction)
    }

    @Test
    fun `horizontal drag stays horizontal`() {
        val g = gesture()
        g.onPoll(0, true, 100, 100, HitRegion.TEXT, true, true)
        val event = g.onPoll(100, true, 200, 105, HitRegion.TEXT, true, true)
        assertTrue(event is PointerEvent.Swipe)
    }

    @Test
    fun `vertical swipe is more sensitive than horizontal`() {
        val g = PointerGesture(swipeThresholdPx = 60, verticalThresholdPx = 27)
        g.onPoll(0, true, 100, 100, HitRegion.TEXT, true, true)
        val event = g.onPoll(80, true, 100, 130, HitRegion.TEXT, true, true)
        assertTrue(event is PointerEvent.VerticalSwipe, "30px 垂直拖动就该触发上滑")

        // 同样的 30px 水平拖动不应触发（水平阈值仍是 60）
        val h = PointerGesture(swipeThresholdPx = 60, verticalThresholdPx = 27)
        h.onPoll(0, true, 100, 100, HitRegion.TEXT, true, true)
        assertNull(h.onPoll(80, true, 130, 100, HitRegion.TEXT, true, true))
    }

    @Test
    fun `vertical drag outside the lyrics area is ignored`() {
        val g = gesture()
        g.onPoll(0, true, 100, 100, null, true, true)
        assertNull(g.onPoll(100, true, 100, 20, null, true, true))
    }
}
