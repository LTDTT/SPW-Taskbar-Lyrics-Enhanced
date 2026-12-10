package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 手势 → 动作映射。 */
class GestureActionResolverTest {

    private fun settings(swipeRight: ClickAction, swipeLeft: ClickAction) = RenderSettings(
        swipeRight = swipeRight,
        swipeLeft = swipeLeft,
        swipeUp = ClickAction.NEXT,
        swipeDown = ClickAction.PREVIOUS
    )

    @Test
    fun `horizontal gestures map to configured actions`() {
        val s = settings(ClickAction.PREVIOUS, ClickAction.NEXT)
        assertEquals(ClickAction.PREVIOUS, GestureActionResolver.horizontal(1, s)?.action)
        assertEquals(1, GestureActionResolver.horizontal(1, s)?.pushDir)
        assertEquals(ClickAction.NEXT, GestureActionResolver.horizontal(-1, s)?.action)
        assertEquals(-1, GestureActionResolver.horizontal(-1, s)?.pushDir)
    }

    @Test
    fun `none action resolves to nothing`() {
        val s = settings(ClickAction.NONE, ClickAction.NONE)
        assertNull(GestureActionResolver.horizontal(1, s))
        assertNull(GestureActionResolver.horizontal(-1, s))
    }

    @Test
    fun `vertical gestures always use the vertical push style`() {
        val s = settings(ClickAction.PREVIOUS, ClickAction.NEXT)
        val up = GestureActionResolver.vertical(up = true, s)
        assertEquals(ClickAction.NEXT, up?.action)
        assertEquals(-1, up?.pushDir)
        assertEquals(SwipeAnimation.SLIDE_UP, up?.style)

        val down = GestureActionResolver.vertical(up = false, s)
        assertEquals(ClickAction.PREVIOUS, down?.action)
        assertEquals(1, down?.pushDir)
        assertEquals(SwipeAnimation.SLIDE_UP, down?.style)
    }

    @Test
    fun `play-pause gestures do not push`() {
        val s = settings(ClickAction.PLAY_PAUSE, ClickAction.PLAY_PAUSE)
        val resolved = GestureActionResolver.horizontal(1, s)
        assertEquals(ClickAction.PLAY_PAUSE, resolved?.action)
        assertEquals(0, resolved?.pushDir)
        assertNull(resolved?.style)
    }
}
