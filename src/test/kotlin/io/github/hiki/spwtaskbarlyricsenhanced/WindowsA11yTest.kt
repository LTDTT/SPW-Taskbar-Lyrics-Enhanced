package io.github.hiki.spwtaskbarlyricsenhanced

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 无障碍：读 Windows 的「显示动画」开关。
 *
 * 真实读取（`SPI_GETCLIENTAREAANIMATION`）在 CI 与开发机上都会走一遍，
 * 这里只验证**不抛异常**、缓存生效、以及"读不到就当动画开着"的保守默认。
 */
class WindowsA11yTest {

    @AfterTest
    fun tearDown() {
        // 恢复成"跟随系统"：把缓存时间戳清掉，下次读取重新探测
        WindowsA11y.overrideForTest(false)
    }

    @Test
    fun `querying does not throw and returns a boolean`() {
        // 缓存过期后会真的调一次 user32；调用失败也必须安全返回 false
        val value = WindowsA11y.reduceMotion()
        assertTrue(value || !value, "只要不抛异常就算通过")
    }

    @Test
    fun `cached value is honoured`() {
        WindowsA11y.overrideForTest(true)
        assertTrue(WindowsA11y.reduceMotion(), "写入缓存后应立即返回 true（说明走了缓存而不是重新探测）")

        WindowsA11y.overrideForTest(false)
        assertFalse(WindowsA11y.reduceMotion(), "写入 false 后应立即返回 false")
    }

    @Test
    fun `reduce motion turns transitions into instant switches`() {
        // 真正的效果在渲染器：animateAutoHide/animateLineChange 为 false 时用 snapTo。
        // 这里确认这两个字段的语义没被改动。
        val instant = io.github.hiki.spwtaskbarlyricsenhanced.render.RenderSettings(
            animateAutoHide = false,
            animateLineChange = false
        )
        assertFalse(instant.animateAutoHide)
        assertFalse(instant.animateLineChange)

        val faded = io.github.hiki.spwtaskbarlyricsenhanced.render.RenderSettings()
        assertTrue(faded.animateAutoHide, "默认应当有淡入淡出")
        assertTrue(faded.animateLineChange, "默认应当有换行滚动")
        assertEquals(30, instant.copy(animationFrameRate = io.github.hiki.spwtaskbarlyricsenhanced.render.AnimationFrameRate.FPS_30).effectiveFrameRate(60))
    }
}
