package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 手势推屏与「换歌类」内部动画的互斥。
 *
 * 推屏自己负责旧内容滑出 / 新内容滑入；如果再叠加封面交叉淡化、背景收缩平滑、
 * 取色过渡，画面上会同时出现两套换歌动作（旧封面在滑出，新内容里还在淡化），
 * 看起来就是两首歌的封面和歌词不协调。
 */
class SongSwitchAnimationTest {

    @Test
    fun `clearing song animations drops pending painter animation`() {
        val painter = LyricsPainter()
        painter.clearSongChangeAnimations()
        assertFalse(painter.hasPendingAnimation())
    }

    @Test
    fun `crossfade reset makes the next cover switch immediate`() {
        val crossfade = CoverCrossfade()
        val first = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB_PRE)
        val second = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB_PRE)
        // 先切一次，进入淡化状态
        crossfade.layers(first, 0L, "song-a")
        val fading = crossfade.layers(second, 10_000_000L, "song-b")
        assertTrue(fading.mix < 1f, "这时应该在淡化中")

        // 推屏开始时 reset：下一次直接给完整的新封面，不再叠旧图
        crossfade.reset()
        val immediate = crossfade.layers(second, 20_000_000L, "song-b")
        assertNull(immediate.previous, "reset 后不应再有旧图参与淡化")
        // 没有旧图时绘制端会直接画满（见 LyricsPainter 的 currentAlpha）
        assertEquals(second, immediate.current)
    }
}
