package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 点击手势的边界：拖出去、按住太久、按在区域外、启动前就按着，都不算点击。
 */
class ClickGestureTest {

    @Test
    fun `simple click inside a region`() {
        val g = ClickGesture()
        assertNull(g.onPoll(1_000, true, HitRegion.TEXT))
        assertEquals(HitRegion.TEXT, g.onPoll(1_080, false, HitRegion.TEXT))
    }

    @Test
    fun `drag out then release does nothing`() {
        val g = ClickGesture()
        assertNull(g.onPoll(1_000, true, HitRegion.COVER))
        assertNull(g.onPoll(1_400, false, null))
    }

    @Test
    fun `release in a different region does nothing`() {
        val g = ClickGesture()
        assertNull(g.onPoll(1_000, true, HitRegion.COVER))
        assertNull(g.onPoll(1_200, false, HitRegion.VIZ))
    }

    @Test
    fun `press outside then release inside does nothing`() {
        val g = ClickGesture()
        assertNull(g.onPoll(1_000, true, null))
        assertNull(g.onPoll(1_100, false, HitRegion.TEXT))
    }

    @Test
    fun `holding too long is not a click`() {
        val g = ClickGesture(maxHoldMs = 500)
        assertNull(g.onPoll(1_000, true, HitRegion.TEXT))
        assertNull(g.onPoll(2_000, false, HitRegion.TEXT))
    }

    @Test
    fun `held before start is ignored`() {
        val g = ClickGesture()
        g.prime(true)
        // 启动时按键已经按下：这一次松开不算点击
        assertNull(g.onPoll(1_100, false, HitRegion.TEXT))
        // 之后再正常点一次应该有效
        assertNull(g.onPoll(1_200, true, HitRegion.TEXT))
        assertEquals(HitRegion.TEXT, g.onPoll(1_280, false, HitRegion.TEXT))
    }

    @Test
    fun `repeated clicks are reported each time`() {
        val g = ClickGesture()
        assertNull(g.onPoll(1_000, true, HitRegion.COVER))
        assertEquals(HitRegion.COVER, g.onPoll(1_100, false, HitRegion.COVER))
        assertNull(g.onPoll(1_200, true, HitRegion.COVER))
        assertEquals(HitRegion.COVER, g.onPoll(1_300, false, HitRegion.COVER))
    }

    @Test
    fun `reset drops an in-flight press`() {
        val g = ClickGesture()
        assertNull(g.onPoll(1_000, true, HitRegion.TEXT))
        g.reset()
        assertNull(g.onPoll(1_200, false, HitRegion.TEXT))
    }
}
