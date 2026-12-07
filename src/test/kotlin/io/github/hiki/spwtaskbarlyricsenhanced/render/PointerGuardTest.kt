package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 全屏窗口下点任务栏区域不应该触发点击/手势。
 */
class PointerGuardTest {

    @Test
    fun `normal visible window is not blocked`() {
        assertFalse(pointerBlocked(windowShown = true, overWindow = true, fullscreenCovered = false))
    }

    @Test
    fun `covered by a fullscreen foreground window is blocked`() {
        assertTrue(pointerBlocked(windowShown = true, overWindow = true, fullscreenCovered = true))
    }

    @Test
    fun `hidden window is blocked`() {
        assertTrue(pointerBlocked(windowShown = false, overWindow = true, fullscreenCovered = false))
    }

    @Test
    fun `pointer outside the window is blocked`() {
        assertTrue(pointerBlocked(windowShown = true, overWindow = false, fullscreenCovered = false))
    }
}
