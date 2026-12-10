package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 静止帧跳过：只有"内容、透明度、位移都没变且无动画"才允许跳过。 */
class RepaintPolicyTest {

    private fun skip(
        force: Boolean = false,
        settings: Boolean = false,
        animating: Boolean = false,
        surface: Boolean = false,
        hidden: Boolean = false,
        key: String? = "a",
        lastKey: String? = "a",
        alpha: Int = 255,
        lastAlpha: Int = 255,
        dy: Double = 0.0,
        lastDy: Double = 0.0
    ) = RepaintPolicy.canSkipFrame(
        force, settings, animating, surface, hidden,
        key, lastKey, alpha, lastAlpha, dy, lastDy
    )

    @Test
    fun `identical static frame can be skipped`() {
        assertTrue(skip())
    }

    @Test
    fun `animation or transition blocks skipping`() {
        assertFalse(skip(animating = true))
        assertFalse(skip(surface = true))
        assertFalse(skip(force = true))
        assertFalse(skip(settings = true))
    }

    @Test
    fun `content alpha or offset change blocks skipping`() {
        assertFalse(skip(key = "b"))
        assertFalse(skip(alpha = 128))
        assertFalse(skip(dy = 2.0))
        assertFalse(skip(hidden = true))
        assertFalse(skip(key = null))
    }
}
