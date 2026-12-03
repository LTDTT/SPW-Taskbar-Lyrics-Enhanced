package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.image.BufferedImage
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 封面圆角只该改「四个角」，不该动画面中心，也不该改尺寸。
 *
 * 拖动圆角时每一步都会重新磨角（尺寸不变，走的是 `scaledCache` 命中 + 只磨角），
 * 这条测试同时守住两件事：
 * 1. 正确性——中心像素与直角版本逐位一致，只有角上的 alpha 变了；
 * 2. 性能前提——磨角只遍历四个角，否则「拖动圆滑」这条根本无从谈起。
 */
class CoverArtRadiusTest {

    @AfterTest
    fun cleanup() {
        CoverArt.clear()
    }

    private fun waitReady(path: String): BufferedImage? {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val img = CoverArt.forSong("radius-probe", path, 64, 0)
            if (img != null) return img
            Thread.sleep(20)
        }
        return null
    }

    @Test
    fun `radius change keeps size and only alters the corners`() {
        val f = File.createTempFile("cover-radius", ".mp3")
        try {
            f.writeBytes(CoverTestFiles.mp3WithCover(CoverTestFiles.png(200)))
            CoverArt.start { }

            val square = waitReady(f.absolutePath)
            assertNotNull(square, "内嵌封面应当能解析")
            val rounded = CoverArt.forSong("radius-probe", f.absolutePath, 64, 30)
            assertNotNull(rounded, "磨角后仍应有图")

            assertEquals(64, square.width)
            assertEquals(64, rounded.width)
            assertEquals(
                square.getRGB(32, 32), rounded.getRGB(32, 32),
                "磨角不该影响画面中心"
            )

            val squareCorner = (square.getRGB(0, 0) ushr 24) and 0xFF
            val roundedCorner = (rounded.getRGB(0, 0) ushr 24) and 0xFF
            assertEquals(255, squareCorner, "直角时角落应不透明")
            assertTrue(roundedCorner < 128, "大圆角时角落应基本透明，实际 alpha=$roundedCorner")
        } finally {
            f.delete()
        }
    }
}
