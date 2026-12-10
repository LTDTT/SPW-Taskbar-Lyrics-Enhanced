package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 可见性/绘制分支决策。 */
class VisibilityPolicyTest {

    @Test
    fun `fully hidden and already pushed is skipped`() {
        assertEquals(
            VisibilityPolicy.PaintMode.SKIP,
            VisibilityPolicy.paintMode(hasFrame = true, fullyHidden = true, hiddenPushed = true)
        )
    }

    @Test
    fun `existing frame is painted`() {
        assertEquals(
            VisibilityPolicy.PaintMode.FRAME,
            VisibilityPolicy.paintMode(hasFrame = true, fullyHidden = false, hiddenPushed = false)
        )
        assertEquals(
            VisibilityPolicy.PaintMode.FRAME,
            VisibilityPolicy.paintMode(hasFrame = true, fullyHidden = true, hiddenPushed = false)
        )
    }

    @Test
    fun `missing frame falls back to the tail`() {
        assertEquals(
            VisibilityPolicy.PaintMode.TAIL,
            VisibilityPolicy.paintMode(hasFrame = false, fullyHidden = false, hiddenPushed = false)
        )
    }

    @Test
    fun `alpha and fully hidden helpers`() {
        assertEquals(255, VisibilityPolicy.windowAlpha(1.0))
        assertEquals(0, VisibilityPolicy.windowAlpha(0.0))
        assertEquals(128, VisibilityPolicy.windowAlpha(0.5))
        assertTrue(VisibilityPolicy.fullyHidden(true, 0))
        assertFalse(VisibilityPolicy.fullyHidden(true, 128))
        assertFalse(VisibilityPolicy.fullyHidden(false, 0))
    }
}
