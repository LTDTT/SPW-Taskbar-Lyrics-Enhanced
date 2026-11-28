package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SongSwitchHoldTest {

    @Test
    fun `holds the previous frame while the new song is loading`() {
        val hold = SongSwitchHold()
        assertTrue(hold.hold(loading = true, hasLastContent = true, nowMs = 1000))
        assertTrue(hold.hold(loading = true, hasLastContent = true, nowMs = 1300), "加载期间持续接棒")
    }

    @Test
    fun `expires after the hold window`() {
        val hold = SongSwitchHold(maxHoldMs = 500)
        assertTrue(hold.hold(loading = true, hasLastContent = true, nowMs = 1000))
        assertFalse(hold.hold(loading = true, hasLastContent = true, nowMs = 1600), "加载卡住时到点放手，退回淡出淡入")
    }

    @Test
    fun `does not hold without a previous frame or while not loading`() {
        val hold = SongSwitchHold()
        assertFalse(hold.hold(loading = true, hasLastContent = false, nowMs = 1000))
        assertFalse(hold.hold(loading = false, hasLastContent = true, nowMs = 1000), "内容就绪后不接棒，正常走换行滚动")
    }

    @Test
    fun `reset restarts the window`() {
        val hold = SongSwitchHold(maxHoldMs = 500)
        assertTrue(hold.hold(loading = true, hasLastContent = true, nowMs = 1000))
        hold.reset()
        assertTrue(hold.hold(loading = true, hasLastContent = true, nowMs = 2000), "reset 后重新计时")
    }

    @Test
    fun `non loading call resets the window too`() {
        val hold = SongSwitchHold(maxHoldMs = 500)
        assertTrue(hold.hold(loading = true, hasLastContent = true, nowMs = 1000))
        hold.hold(loading = false, hasLastContent = true, nowMs = 1100)
        assertTrue(hold.hold(loading = true, hasLastContent = true, nowMs = 2000))
    }
}