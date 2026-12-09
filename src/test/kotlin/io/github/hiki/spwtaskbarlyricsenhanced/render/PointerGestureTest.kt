package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 点击 / 滑动互斥与滑动判定。
 */
class PointerGestureTest {

    private fun g(threshold: Int = 60) =
        PointerGesture(swipeThresholdPx = threshold, maxClickHoldMs = 1200, maxSwipeMs = 900)

    @Test
    fun `simple click inside a region`() {
        val g = g()
        assertNull(g.onPoll(1_000, true, 100, 20, HitRegion.TEXT, allowClick = true, allowSwipe = true))
        assertEquals(
            PointerEvent.Click(HitRegion.TEXT),
            g.onPoll(1_080, false, 100, 20, HitRegion.TEXT, allowClick = true, allowSwipe = true)
        )
    }

    @Test
    fun `swipe right triggers once while held`() {
        val g = g(threshold = 60)
        assertNull(g.onPoll(1_000, true, 100, 20, HitRegion.TEXT, true, true))
        assertNull(g.onPoll(1_020, true, 130, 20, HitRegion.TEXT, true, true))
        assertEquals(
            PointerEvent.Swipe(1),
            g.onPoll(1_040, true, 170, 22, HitRegion.TEXT, true, true)
        )
        // 同一次按下不重复触发
        assertNull(g.onPoll(1_060, true, 240, 22, HitRegion.TEXT, true, true))
        // 松手也不算点击
        assertNull(g.onPoll(1_080, false, 240, 22, HitRegion.TEXT, true, true))
    }

    @Test
    fun `swipe left triggers negative direction`() {
        val g = g(threshold = 60)
        assertNull(g.onPoll(1_000, true, 200, 20, HitRegion.COVER, true, true))
        assertEquals(
            PointerEvent.Swipe(-1),
            g.onPoll(1_050, true, 120, 20, HitRegion.COVER, true, true)
        )
    }

    @Test
    fun `swipe must start inside the lyrics area`() {
        // 屏幕顶部/其他区域划过：按下时区域为 null，不能切歌
        val g = g(threshold = 60)
        assertNull(g.onPoll(1_000, true, 900, 5, null, true, true))
        assertNull(g.onPoll(1_040, true, 1_200, 5, null, true, true))
        assertNull(g.onPoll(1_100, false, 1_200, 5, null, true, true))
    }

    @Test
    fun `drag started in the region keeps tracking after leaving the window`() {
        val g = g(threshold = 60)
        g.onPoll(1_000, true, 100, 40, HitRegion.TEXT, true, true)
        assertTrue(g.tracking(), "从歌词区域按下后应保持跟踪")
        // 指针已经离开矮窗口（regionNow 为 null），仍应完成垂直滑动
        val event = g.onPoll(1_080, true, 100, 200, null, true, true)
        assertTrue(event is PointerEvent.VerticalSwipe)
        assertEquals(1, (event as PointerEvent.VerticalSwipe).direction)
    }

    @Test
    fun `drag started outside the region is ignored`() {
        val g = g(threshold = 60)
        g.onPoll(1_000, true, 100, 40, null, true, true)
        assertFalse(g.tracking())
        assertNull(g.onPoll(1_080, true, 100, 200, null, true, true))
    }

    @Test
    fun `mostly vertical drag is a vertical swipe`() {
        val g = g(threshold = 60)
        assertNull(g.onPoll(1_000, true, 100, 20, HitRegion.TEXT, true, true))
        val event = g.onPoll(1_040, true, 130, 140, HitRegion.TEXT, true, true)
        assertTrue(event is PointerEvent.VerticalSwipe)
        // 位移太大，也不该当成点击
        assertNull(g.onPoll(1_300, false, 130, 140, HitRegion.TEXT, true, true))
    }

    @Test
    fun `short drag is still a click`() {
        val g = g(threshold = 60)
        assertNull(g.onPoll(1_000, true, 100, 20, HitRegion.TEXT, true, true))
        assertEquals(
            PointerEvent.Click(HitRegion.TEXT),
            g.onPoll(1_060, false, 120, 25, HitRegion.TEXT, true, true)
        )
    }

    @Test
    fun `swipe disabled means no swipe and no click after moving`() {
        val g = g(threshold = 60)
        assertNull(g.onPoll(1_000, true, 100, 20, HitRegion.TEXT, allowClick = true, allowSwipe = false))
        assertNull(g.onPoll(1_040, true, 200, 20, HitRegion.TEXT, true, false))
        assertNull(g.onPoll(1_080, false, 200, 20, HitRegion.TEXT, true, false))
    }

    @Test
    fun `click disabled but swipe enabled still swipes`() {
        val g = g(threshold = 60)
        assertNull(g.onPoll(1_000, true, 100, 20, HitRegion.TEXT, allowClick = false, allowSwipe = true))
        assertEquals(
            PointerEvent.Swipe(1),
            g.onPoll(1_040, true, 200, 20, HitRegion.TEXT, false, true)
        )
    }

    @Test
    fun `release outside the region is not a click`() {
        val g = g()
        assertNull(g.onPoll(1_000, true, 100, 20, HitRegion.TEXT, true, true))
        assertNull(g.onPoll(1_100, false, 100, 20, null, true, true))
    }

    @Test
    fun `press outside then release inside is not a click`() {
        val g = g()
        assertNull(g.onPoll(1_000, true, 10, 10, null, true, true))
        assertNull(g.onPoll(1_100, false, 100, 20, HitRegion.TEXT, true, true))
    }

    @Test
    fun `slow drag is not a swipe`() {
        val g = g(threshold = 60)
        assertNull(g.onPoll(0, true, 100, 20, HitRegion.TEXT, true, true))
        assertNull(g.onPoll(1_500, true, 200, 20, HitRegion.TEXT, true, true))
        assertNull(g.onPoll(1_600, false, 200, 20, HitRegion.TEXT, true, true))
    }

    @Test
    fun `held before start is ignored`() {
        val g = g()
        g.prime(true, 100, 20)
        assertNull(g.onPoll(1_100, false, 100, 20, HitRegion.TEXT, true, true))
        assertNull(g.onPoll(1_200, true, 100, 20, HitRegion.TEXT, true, true))
        assertEquals(
            PointerEvent.Click(HitRegion.TEXT),
            g.onPoll(1_280, false, 100, 20, HitRegion.TEXT, true, true)
        )
    }
}
