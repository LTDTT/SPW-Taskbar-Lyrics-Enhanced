package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 封面交叉淡化期间**总不透明度必须恒为 1**。
 *
 * 曾经的写法是「旧图 alpha = 1−mix、新图 alpha = mix」。两层 SRC_OVER 合成后
 *
 *     a = (1−m) + m·(1−(1−m)) = 1 − m + m²
 *
 * 在 m = 0.5 时只有 0.75——封面会透出任务栏背景，肉眼就是**亮度明暗闪烁**。
 * 拖动「封面大小 / 圆角」时每一步尺寸变化都会重新烘焙封面对象（从而起一次淡化），
 * 所以这个缺陷在拖动时特别明显。
 *
 * 正确做法：旧图保持不透明，新图按 mix 叠上去（只有「封面消失」才让旧图按 1−mix 淡出）。
 */
class CoverBrightnessTest {

    private fun solid(size: Int, rgb: Int): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB_PRE)
        val g = img.createGraphics()
        g.color = Color(rgb)
        g.fillRect(0, 0, size, size)
        g.dispose()
        return img
    }

    private fun frame(c: BufferedImage) = LyricsFrame(
        mainText = "x",
        secondText = null,
        cover = c,
        cells = emptyList(),
        positionMs = 0L,
        lineStartMs = 0L,
        lineEndMs = 1_000L
    )

    private val settings = RenderSettings(
        foregroundMode = ForegroundMode.LIGHT,
        showTextShadow = false,
        showBackground = false,
        showCover = true,
        coverRadiusPercent = 0,
        bgShrink = false,
        wordScanning = false,
        coverSizePercent = 80
    )

    /** 封面内部一块区域的最小 alpha（避开圆角，这里圆角设 0，取中心即可）。 */
    private fun minCoverAlpha(img: BufferedImage): Int {
        val arr = (img.raster.dataBuffer as DataBufferInt).data
        var min = 255
        // 布局：layout=1.0、boxTop=2、boxH=44、封面边长=80%×44=35、左上角 (10,6)
        for (y in 8..38) {
            for (x in 12..42) {
                val a = (arr[y * img.width + x] ushr 24) and 0xFF
                if (a < min) min = a
            }
        }
        return min
    }

    @Test
    fun `crossfade between two covers never drops below full opacity`() {
        val painter = LyricsPainter()
        val canvas = BufferedImage(400, 48, BufferedImage.TYPE_INT_ARGB_PRE)
        val a = solid(64, 0x808080)
        val b = solid(64, 0xC0C0C0)

        // A 淡入并稳定
        painter.paint(canvas, frame(a), settings, 1.0, null, 0.0, 0L)
        painter.paint(canvas, frame(a), settings, 1.0, null, 0.0, 400_000_000L)
        assertEquals(255, minCoverAlpha(canvas), "静止时封面应完全不透明")

        // 换 B：淡化刚开始（mix≈0）
        painter.paint(canvas, frame(b), settings, 1.0, null, 0.0, 1_000_000_000L)
        assertEquals(255, minCoverAlpha(canvas), "淡化起点不能变暗")

        // 淡化中点（125ms / 250ms）
        painter.paint(canvas, frame(b), settings, 1.0, null, 0.0, 1_125_000_000L)
        assertEquals(255, minCoverAlpha(canvas), "淡化中点不能变暗（旧写法这里只有 0.75）")

        // 淡化结束
        painter.paint(canvas, frame(b), settings, 1.0, null, 0.0, 1_400_000_000L)
        assertEquals(255, minCoverAlpha(canvas), "淡化结束应完全不透明")
    }
}
