package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 手势开关与点击开关的组合语义。
 *
 * 关键回归：手势开、点击关时，点歌词仍然要能暂停/继续——
 * 这是手势模式的一部分，不能被点击总开关一起关掉。
 */
class GestureClickDefaultsTest {

    @Test
    fun `gestures on with clicks off still pauses on lyric tap`() {
        val s = RenderSettings(
            gestureEnabled = true,
            clickEnabled = false,
            clickText = ClickAction.NONE
        )
        assertEquals(ClickAction.PLAY_PAUSE, s.effectiveClickText())
    }

    @Test
    fun `gestures on with clicks off ignores explicit lyric action`() {
        val s = RenderSettings(
            gestureEnabled = true,
            clickEnabled = false,
            clickText = ClickAction.NEXT
        )
        // 点击总开关关着：显式配置不生效，退回手势默认的暂停
        assertEquals(ClickAction.PLAY_PAUSE, s.effectiveClickText())
    }

    @Test
    fun `gestures on with clicks on honors explicit lyric action`() {
        val s = RenderSettings(
            gestureEnabled = true,
            clickEnabled = true,
            clickText = ClickAction.NEXT
        )
        assertEquals(ClickAction.NEXT, s.effectiveClickText())
    }

    @Test
    fun `gestures on makes a lyric tap pause when unset`() {
        val s = RenderSettings(gestureEnabled = true, clickText = ClickAction.NONE)
        assertEquals(ClickAction.PLAY_PAUSE, s.effectiveClickText())
    }

    @Test
    fun `gestures off respects the click switch`() {
        assertEquals(
            ClickAction.NONE,
            RenderSettings(gestureEnabled = false, clickEnabled = false, clickText = ClickAction.NEXT)
                .effectiveClickText()
        )
        assertEquals(
            ClickAction.NEXT,
            RenderSettings(gestureEnabled = false, clickEnabled = true, clickText = ClickAction.NEXT)
                .effectiveClickText()
        )
    }

    @Test
    fun `default swipe directions follow the finger`() {
        val s = RenderSettings()
        assertEquals(ClickAction.PREVIOUS, s.swipeRight, "向右滑默认上一首")
        assertEquals(ClickAction.NEXT, s.swipeLeft, "向左滑默认下一首")
    }

    @Test
    fun `cover and viz clicks follow the click switch`() {
        val on = RenderSettings(
            clickEnabled = true,
            clickCover = ClickAction.NEXT,
            clickViz = ClickAction.PREVIOUS
        )
        assertEquals(ClickAction.NEXT, on.effectiveClickCover())
        assertEquals(ClickAction.PREVIOUS, on.effectiveClickViz())

        val off = on.copy(clickEnabled = false)
        assertEquals(ClickAction.NONE, off.effectiveClickCover())
        assertEquals(ClickAction.NONE, off.effectiveClickViz())
    }
}
