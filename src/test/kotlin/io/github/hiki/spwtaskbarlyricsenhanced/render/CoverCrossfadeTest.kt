package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class CoverCrossfadeTest {

    private fun img() = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)

    @Test
    fun `cover swap crossfades instead of hard cut`() {
        val fade = CoverCrossfade(durationMs = 100)
        val a = img()
        val b = img()
        fade.layers(a, nowNanos = 1_000_000_000L)
        val mid = fade.layers(b, nowNanos = 1_050_000_000L) // 换图后 50ms
        assertSame(b, mid.current)
        assertSame(a, mid.previous, "旧封面应淡出而不是消失")
        assertEquals(0f, mid.mix, 0.01f, "刚换图时新封面透明度接近 0")
    }

    @Test
    fun `fade completes and drops the old cover`() {
        val fade = CoverCrossfade(durationMs = 100)
        val a = img()
        val b = img()
        fade.layers(a, nowNanos = 0L)
        fade.layers(b, nowNanos = 1L)
        val done = fade.layers(b, nowNanos = 200_000_000L)
        assertEquals(1f, done.mix, 0.01f)
        assertNull(done.previous, "淡完旧封面不再画")
    }

    @Test
    fun `same cover object does not restart the fade`() {
        val fade = CoverCrossfade(durationMs = 100)
        val a = img()
        fade.layers(a, nowNanos = 0L)           // 首次出现：淡入是刻意的
        fade.layers(a, nowNanos = 200_000_000L) // 淡入完成
        val l1 = fade.layers(a, nowNanos = 250_000_000L)
        assertNull(l1.previous, "同一对象不该重新起淡化")
        assertEquals(1f, l1.mix, 0.01f)
    }

    @Test
    fun `cover disappearing fades out`() {
        val fade = CoverCrossfade(durationMs = 100)
        val a = img()
        fade.layers(a, nowNanos = 0L)
        val mid = fade.layers(null, nowNanos = 50_000_000L)
        assertNull(mid.current)
        assertSame(a, mid.previous, "封面消失也要淡出，不硬摘")
        assertNotNull(fade.layers(null, nowNanos = 200_000_000L))
    }

    @Test
    fun `rebake of the same artwork snaps instead of fading`() {
        val fade = CoverCrossfade(durationMs = 100)
        val a = img()
        val b = img() // 同一张图重新烘焙出的新位图（拖动大小/圆角）
        fade.layers(a, nowNanos = 0L, key = "song-1")
        fade.layers(a, nowNanos = 200_000_000L, key = "song-1") // 淡入完成

        val swapped = fade.layers(b, nowNanos = 210_000_000L, key = "song-1")
        assertSame(b, swapped.current)
        assertNull(swapped.previous, "同一作品重烘焙不该起淡化")
        assertEquals(
            1f, swapped.mix, 0.01f,
            "重烘焙必须立刻可见：起淡化会让画面落后滑块一步（拖动不跟手）"
        )
    }

    @Test
    fun `different artwork still crossfades`() {
        val fade = CoverCrossfade(durationMs = 100)
        val a = img()
        val b = img()
        fade.layers(a, nowNanos = 0L, key = "song-1")
        fade.layers(a, nowNanos = 200_000_000L, key = "song-1")

        val mid = fade.layers(b, nowNanos = 250_000_000L, key = "song-2")
        assertSame(b, mid.current)
        assertSame(a, mid.previous, "换歌仍然要旧出新入")
        assertEquals(0f, mid.mix, 0.01f)
    }
}