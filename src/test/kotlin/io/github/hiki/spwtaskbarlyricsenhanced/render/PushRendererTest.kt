package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 推屏绘制组件：快照回放、合成结束状态。
 */
class PushRendererTest {

    private val w = 400
    private val h = 60

    private fun canvas(): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        val g = img.createGraphics()
        try {
            g.color = Color(200, 30, 30, 255)
            g.fillRect(10, 10, 50, 20)
        } finally {
            g.dispose()
        }
        return img
    }

    private fun alpha(img: BufferedImage): IntArray =
        (img.raster.dataBuffer as DataBufferInt).data.map { (it ushr 24) and 0xFF }.toIntArray()

    @Test
    fun `snapshot can be painted back`() {
        val owner = canvas()
        val renderer = PushRenderer()
        renderer.snapshot(owner)
        val target = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        renderer.paintSnapshot(target)
        val a = alpha(target)
        val src = alpha(owner)
        assertTrue(a.indices.any { src[it] > 8 && a[it] > 8 }, "快照应被完整画回")
    }

    @Test
    fun `push finishes after the duration`() {
        val owner = canvas()
        val renderer = PushRenderer()
        val painter = LyricsPainter()
        val s = RenderSettings(
            foregroundMode = ForegroundMode.CUSTOM,
            foregroundColor = "#FFFFFF",
            showBackground = false,
            fontSize = 20f
        )
        val frame = LyricsFrame(
            mainText = "test",
            secondText = null,
            cover = null,
            cells = emptyList(),
            positionMs = 0L,
            lineStartMs = 0L,
            lineEndMs = 1_000L
        )
        renderer.snapshot(owner)
        val start = 1_000_000_000L
        val running = renderer.paint(
            owner, frame, s, 1.0, start + 100_000_000L, painter,
            SwipeAnimation.SLIDE, -1, start
        )
        assertFalse(running, "刚过 100ms 不应结束")
        val done = renderer.paint(
            owner, frame, s, 1.0,
            start + (PushRenderer.PUSH_DURATION_MS * 1_000_000L).toLong() + 1,
            painter, SwipeAnimation.FADE, -1, start
        )
        assertTrue(done, "超过时长后应结束")
    }
}
