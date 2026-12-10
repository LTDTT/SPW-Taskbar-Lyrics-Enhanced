package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 甩动 → 推屏衔接：开始推屏时只能丢临时图，不能丢旧快照。
 */
class PushSnapshotLifecycleTest {

    private val w = 400
    private val h = 60

    private fun paintedCanvas(): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        val g = img.createGraphics()
        try {
            g.color = Color(30, 120, 220, 255)
            g.fillRect(20, 10, 80, 30)
        } finally {
            g.dispose()
        }
        return img
    }

    private fun ink(img: BufferedImage): Int {
        val px = (img.raster.dataBuffer as DataBufferInt).data
        return px.count { ((it ushr 24) and 0xFF) > 8 }
    }

    @Test
    fun `releasing the nudge temp keeps the old snapshot`() {
        val src = paintedCanvas()
        val renderer = PushRenderer()
        renderer.snapshot(src)
        renderer.releaseTemp() // 开始推屏：只丢甩动临时图

        val target = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        renderer.paintSnapshot(target)
        assertTrue(ink(target) > 0, "旧快照应仍可用于推屏合成")
    }

    @Test
    fun `release drops the old snapshot`() {
        val src = paintedCanvas()
        val renderer = PushRenderer()
        renderer.snapshot(src)
        renderer.release()

        val target = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        renderer.paintSnapshot(target)
        assertTrue(ink(target) == 0, "release 后旧快照应被释放")
    }
}
