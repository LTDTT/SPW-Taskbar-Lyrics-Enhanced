package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 安静段落里频谱条**不能消失**，要收敛成一条水平的小平条。
 *
 * 用户反馈：歌曲里的安静片段一到，频谱条整组消失，下一段又冒出来，像坏了。
 * 根因是 `VizBars.paint` 开头有一句 `if (peak < 0.02f) return`——
 * 静默时直接不画。现在改成始终画（每根柱子的底座高度 `2*sc` 就是那条平线），
 * 只在峰值帽上保留阈值：静默时峰值归零，帽子上方不该再浮小点。
 */
class VizSilenceTest {

    private fun inkPixels(img: BufferedImage): Int {
        var ink = 0
        for (y in 0 until img.height) {
            for (x in 0 until img.width) {
                if ((img.getRGB(x, y) ushr 24) != 0) ink++
            }
        }
        return ink
    }

    @Test
    fun `silent levels still draw a flat row of bars`() {
        val img = BufferedImage(200, 40, BufferedImage.TYPE_INT_ARGB_PRE)
        val g = img.createGraphics()
        val s = RenderSettings(
            vizEnabled = true,
            vizBars = 4,
            vizPeakCaps = true,
            vizGlow = false,
            vizSizePercent = 100
        )
        VizBars.paint(g, 10.0, 0.0, 180.0, 40.0, FloatArray(9), s)
        g.dispose()

        val ink = inkPixels(img)
        println("[viz-silence] ink pixels = $ink")
        assertTrue(ink > 0, "静默时频谱条不应消失（应保留一排小平条）")
    }

    @Test
    fun `loud levels draw much more than silent ones`() {
        val loud = BufferedImage(200, 40, BufferedImage.TYPE_INT_ARGB_PRE)
        val g = loud.createGraphics()
        val s = RenderSettings(vizEnabled = true, vizBars = 4, vizPeakCaps = false, vizSizePercent = 100)
        VizBars.paint(g, 10.0, 0.0, 180.0, 40.0, FloatArray(9) { 0.9f }, s)
        g.dispose()

        val silent = BufferedImage(200, 40, BufferedImage.TYPE_INT_ARGB_PRE)
        val g2 = silent.createGraphics()
        VizBars.paint(g2, 10.0, 0.0, 180.0, 40.0, FloatArray(9), s)
        g2.dispose()

        assertTrue(
            inkPixels(loud) > inkPixels(silent) * 3,
            "有声音时柱子应明显高于静默平条（loud=${inkPixels(loud)} silent=${inkPixels(silent)}）"
        )
    }
}
