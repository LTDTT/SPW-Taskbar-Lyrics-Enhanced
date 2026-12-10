package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 动画判断 + 帧预算决策（FrameLoop 前置）。 */
class AnimationPolicyTest {

    private fun animating(
        transition: Boolean = false,
        surface: Boolean = false,
        push: Boolean = false,
        scan: Boolean = false,
        viz: Boolean = false,
        romaji: Boolean = false,
        playing: Boolean = false,
        painter: Boolean = false
    ) = AnimationPolicy.isAnimating(
        transition, surface, push, scan, viz, romaji, playing, painter
    )

    @Test
    fun `static frame is not animating`() {
        assertFalse(animating())
        assertFalse(animating(scan = true, playing = false))
    }

    @Test
    fun `any moving element counts as animating`() {
        assertTrue(animating(transition = true))
        assertTrue(animating(surface = true))
        assertTrue(animating(push = true))
        assertTrue(animating(scan = true, playing = true))
        assertTrue(animating(viz = true, playing = true))
        assertTrue(animating(romaji = true, playing = true))
        assertTrue(animating(painter = true))
    }

    @Test
    fun `frame budget follows pacing and fps`() {
        // vblank 节拍：不额外等定时器
        assertEquals(0L, FramePacing.frameBudgetNanos(true, true, 60, false))
        // 动画中按帧率档位
        assertEquals(1_000_000_000L / 60, FramePacing.frameBudgetNanos(false, true, 60, false))
        assertEquals(1_000_000_000L / 30, FramePacing.frameBudgetNanos(false, true, 30, false))
        // 完全隐藏时用长间隔；其余静止帧用空闲间隔
        assertTrue(FramePacing.frameBudgetNanos(false, false, 60, true) > 1_000_000_000L / 60)
        assertTrue(FramePacing.frameBudgetNanos(false, false, 60, false) > 0L)
    }
}
