package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 推屏状态机决策（从渲染器里抽出的纯逻辑）。
 *
 * 覆盖最近踩过的时序问题：宿主切歌快/慢、frame 暂空、排队等待后歌曲没变。
 */
class PushPolicyTest {

    @Test
    fun `cannot start while another push is running or frame is missing`() {
        assertTrue(PushPolicy.canStartPush(1, true, true, 255))
        assertFalse(PushPolicy.canStartPush(0, true, true, 255))
        assertFalse(PushPolicy.canStartPush(1, false, true, 255))
        assertFalse(PushPolicy.canStartPush(1, true, false, 255))
        assertFalse(PushPolicy.canStartPush(1, true, true, 0))
    }

    @Test
    fun `waits until the nudge has played out`() {
        assertEquals(
            PushPolicy.NudgeStep.WAIT,
            PushPolicy.nudgeStep("a", "b", 100.0, 300.0, 3000.0, 255)
        )
        assertEquals(
            PushPolicy.NudgeStep.START_PUSH,
            PushPolicy.nudgeStep("a", "b", 300.0, 300.0, 3000.0, 255)
        )
    }

    @Test
    fun `slow host does not abort before timeout`() {
        // 新歌 1.5s 才到：仍然要等，不能中途放弃
        assertEquals(
            PushPolicy.NudgeStep.WAIT,
            PushPolicy.nudgeStep("a", null, 1_500.0, 300.0, 3000.0, 255)
        )
    }

    @Test
    fun `song never changes aborts early`() {
        assertEquals(
            PushPolicy.NudgeStep.ABORT,
            PushPolicy.nudgeStep("a", "a", 2_000.0, 300.0, 3000.0, 255)
        )
        assertEquals(
            PushPolicy.NudgeStep.ABORT,
            PushPolicy.nudgeStep("a", null, 3_500.0, 300.0, 3000.0, 255)
        )
    }

    @Test
    fun `faded out window aborts immediately`() {
        assertEquals(
            PushPolicy.NudgeStep.ABORT,
            PushPolicy.nudgeStep("a", "b", 1_000.0, 300.0, 3000.0, 0)
        )
    }

    @Test
    fun `progress is clamped`() {
        assertEquals(0.0, PushPolicy.progress(1_000L, 1_000L, 420.0))
        assertEquals(1.0, PushPolicy.progress(900_000_000L, 0L, 420.0))
        assertEquals(0.5, PushPolicy.progress(210_000_000L, 0L, 420.0), 1e-6)
    }

    @Test
    fun `vertical push style is reserved for vertical gestures`() {
        assertEquals(SwipeAnimation.SLIDE, PushPolicy.horizontalStyle(SwipeAnimation.SLIDE_UP))
        assertEquals(SwipeAnimation.ZOOM, PushPolicy.horizontalStyle(SwipeAnimation.ZOOM))
    }
}
