package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * 封面必须是**完整的那张图**，不能被裁成中间一块。
 *
 * 曾经的 bug：`decodeSource` 里 `side = min(min(w,h), MAX_SOURCE_SIDE)`，
 * 然后从原图裁 `side×side`——MAX_SOURCE_SIDE 是 512，所以任何大于 512 的封面
 * 都会被裁成中间 512×512 再放大到任务栏尺寸，观感是「封面放大了，只显示中间那一小块」。
 * 正确做法：先取完整的居中正方形（边长 = min(宽,高)），再等比缩到 512 以内。
 */
class CoverArtCropTest {

    @AfterTest
    fun cleanup() {
        CoverArt.clear()
    }

    /** 1024×1024：四周 200px 红边 + 中间蓝块。裁中之后红边会消失。 */
    private fun borderedPng(): ByteArray {
        val img = BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = Color.RED
        g.fillRect(0, 0, 1024, 1024)
        g.color = Color.BLUE
        g.fillRect(200, 200, 624, 624)
        g.dispose()
        val bos = ByteArrayOutputStream()
        ImageIO.write(img, "png", bos)
        return bos.toByteArray()
    }

    private fun readyCover(path: String): BufferedImage? {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val img = CoverArt.forSong("crop-song", path, 64, 0)
            if (img != null) return img
            Thread.sleep(20)
        }
        return null
    }

    @Test
    fun `cover keeps the whole artwork instead of cropping its center`() {
        val f = File.createTempFile("cover-crop", ".mp3")
        try {
            f.writeBytes(CoverTestFiles.mp3WithCover(borderedPng()))
            CoverArt.start { }

            val cover = readyCover(f.absolutePath)
            assertNotNull(cover, "内嵌封面应当能解析")
            assertEquals(64, cover.width)
            assertEquals(64, cover.height)

            // 200/1024 的红边缩到 64px 后约 12px 宽，所以左上角必须是红的。
            // 如果被裁成中间 512×512，左上角会落在蓝块里。
            val corner = cover.getRGB(2, 2)
            val r = (corner shr 16) and 0xFF
            val b = corner and 0xFF
            println("[cover-crop] corner=#%08X r=%d b=%d".format(corner, r, b))
            kotlin.test.assertTrue(
                r > 150 && b < 100,
                "左上角应是红边（说明完整封面被保留），实际 r=$r b=$b"
            )

            // 中心仍然是蓝块
            val center = cover.getRGB(32, 32)
            val cb = center and 0xFF
            kotlin.test.assertTrue(cb > 150, "中心应仍是蓝色区域，实际 #%08X".format(center))
        } finally {
            f.delete()
        }
    }
}
