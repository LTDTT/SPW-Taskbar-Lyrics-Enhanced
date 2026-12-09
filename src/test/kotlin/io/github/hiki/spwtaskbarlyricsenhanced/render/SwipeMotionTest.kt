package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 切歌动画的几何：不同样式反馈不同，上推有方向性，缩放与淡入淡出分开。
 */
class SwipeMotionTest {

    @Test
    fun `slide feedback follows the gesture horizontally`() {
        val (dxNext, dyNext) = swipeFeedbackOffset(SwipeAnimation.SLIDE, -1, 100.0, 0.5)
        val (dxPrev, dyPrev) = swipeFeedbackOffset(SwipeAnimation.SLIDE, 1, 100.0, 0.5)
        assertTrue(dxNext < 0 && dxPrev > 0)
        assertEquals(0.0, dyNext)
        assertEquals(0.0, dyPrev)
    }

    @Test
    fun `fade has no displacement feedback`() {
        val (dx, dy) = swipeFeedbackOffset(SwipeAnimation.FADE, -1, 100.0, 1.0)
        assertEquals(0.0, dx)
        assertEquals(0.0, dy)
        assertEquals(1.0, swipeFeedbackScale(SwipeAnimation.FADE, 1.0))
    }

    @Test
    fun `zoom uses a scale pulse instead of moving`() {
        val (dx, dy) = swipeFeedbackOffset(SwipeAnimation.ZOOM, -1, 100.0, 1.0)
        assertEquals(0.0, dx)
        assertEquals(0.0, dy)
        assertTrue(swipeFeedbackScale(SwipeAnimation.ZOOM, 1.0) < 1.0)
    }

    @Test
    fun `vertical push is reserved for vertical gestures`() {
        assertEquals(SwipeAnimation.SLIDE, PushPolicy.horizontalStyle(SwipeAnimation.SLIDE_UP))
        assertEquals(SwipeAnimation.FADE, PushPolicy.horizontalStyle(SwipeAnimation.FADE))
        assertEquals(SwipeAnimation.ZOOM, PushPolicy.horizontalStyle(SwipeAnimation.ZOOM))
    }

    @Test
    fun `vertical push is directional`() {
        val width = 1000.0
        val height = 100.0
        // 下一首：旧层向上滑出（负 dy），新层从上方进入（相对位置为负 → 露出下方？）
        val (oldNext, newNext) = swipeLayerOffsets(
            SwipeAnimation.SLIDE_UP, -1, 1.0, width, height
        )
        assertTrue(oldNext.second < 0, "下一首旧层应向上移出：$oldNext")
        assertEquals(0.0, oldNext.first)

        // 上一首：旧层向下滑出
        val (oldPrev, _) = swipeLayerOffsets(
            SwipeAnimation.SLIDE_UP, 1, 1.0, width, height
        )
        assertTrue(oldPrev.second > 0, "上一首旧层应向下移出：$oldPrev")

        // 水平推屏仍是水平位移
        val (slideOld, _) = swipeLayerOffsets(
            SwipeAnimation.SLIDE, -1, 1.0, width, height
        )
        assertTrue(slideOld.first < 0 && slideOld.second == 0.0)
        assertEquals(-width, slideOld.first)
        assertEquals(0.0, newNext.first)
    }
}
