package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 手势开启时，点击歌词默认是「暂停 / 继续」；用户显式配了别的动作就用配置。
 */
class GestureClickDefaultsTest {

    @Test
    fun `gestures on makes a lyric tap pause`() {
        val s = RenderSettings(gestureEnabled = true, clickText = ClickAction.NONE)
        assertEquals(ClickAction.PLAY_PAUSE, s.effectiveClickText())
    }

    @Test
    fun `explicit lyric click action wins`() {
        val s = RenderSettings(gestureEnabled = true, clickText = ClickAction.NEXT)
        assertEquals(ClickAction.NEXT, s.effectiveClickText())
    }

    @Test
    fun `gestures off keeps none`() {
        val s = RenderSettings(gestureEnabled = false, clickText = ClickAction.NONE)
        assertEquals(ClickAction.NONE, s.effectiveClickText())
    }

    @Test
    fun `cover and viz clicks are untouched`() {
        val s = RenderSettings(
            gestureEnabled = true,
            clickText = ClickAction.NONE,
            clickCover = ClickAction.NEXT,
            clickViz = ClickAction.PREVIOUS
        )
        assertEquals(ClickAction.NEXT, s.clickCover)
        assertEquals(ClickAction.PREVIOUS, s.clickViz)
    }
}
