package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.image.BufferedImage
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/**
 * 「拖动封面大小/圆角时抽搐」的回归测试。
 *
 * 实测根因：拖动时封面的目标边长每一步都会变（71 步里有 31 个不同尺寸），
 * 而每换一个尺寸就要重新「缩放 + 8×8 超采样圆角」——几毫秒到十几毫秒，
 * 且发生在渲染线程上（`CoverArt.forSong` 由 `buildFrame` 每帧调用）。
 * 于是每拖一步就掉一帧，观感就是一顿一顿。
 *
 * 约定：安静 [DRAG_QUIET] 之内换尺寸，直接复用上一张烘焙结果；
 * 安静之后才按新尺寸重烘焙。这样拖动全程最多多糊 160ms，松手即清晰。
 */
class CoverArtDragTest {

    @AfterTest
    fun cleanup() {
        CoverArt.clear()
        CoverArt.clock = System::currentTimeMillis
    }

    private fun decodeReady(path: String): BufferedImage? {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val img = CoverArt.forSong("drag-song", path, 64, 8)
            if (img != null) return img
            Thread.sleep(20)
        }
        return null
    }

    @Test
    fun `dragging cover size reuses the previous bitmap until quiet`() {
        val f = File.createTempFile("cover-drag", ".mp3")
        try {
            f.writeBytes(CoverTestFiles.mp3WithCover(CoverTestFiles.png(200)))
            CoverArt.start { }

            var now = 1_000_000L
            CoverArt.clock = { now }

            val first = decodeReady(f.absolutePath)
            assertNotNull(first, "内嵌封面应当能被解析并烘焙")

            // 拖动中（间隔 20ms < 160ms 安静窗口）：换尺寸必须复用同一张
            now += 20
            val duringDrag = CoverArt.forSong("drag-song", f.absolutePath, 70, 8)
            assertSame(first, duringDrag, "拖动期间不应重新烘焙封面")

            // 再拖一步，仍然复用
            now += 20
            val duringDrag2 = CoverArt.forSong("drag-song", f.absolutePath, 76, 8)
            assertSame(first, duringDrag2, "连续拖动期间不应重新烘焙封面")

            // 松手 300ms 后：按最终尺寸重新烘焙一次
            now += 300
            val settled = CoverArt.forSong("drag-song", f.absolutePath, 76, 8)
            assertNotNull(settled, "安静后应烘焙出最终尺寸")
            assertNotSame(first, settled, "安静后必须重新烘焙，否则封面一直是拉伸的糊图")
        } finally {
            f.delete()
        }
    }
}
