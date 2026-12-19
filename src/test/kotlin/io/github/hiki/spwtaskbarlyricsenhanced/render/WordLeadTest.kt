package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.Font
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertTrue

/** 逐字提前量只作用于扫描进度（正值提前），不改换句与时间轴。 */
class WordLeadTest {

    private val main = "ABCDEFGH"
    private val positions = listOf(1000L, 1300L, 1600L, 1900L, 2200L, 2500L, 2800L, 3100L)

    private fun frame(): LyricsFrame {
        val cells = positions.mapIndexed { i, start ->
            LyricCell(start, start + 300, main[i].toString())
        }
        return LyricsFrame(
            mainText = main, secondText = null, cover = null, cells = cells,
            positionMs = 2000L, lineStartMs = 1000L, lineEndMs = 3400L,
            romajiText = null
        )
    }

    private fun sungPx(leadMs: Int): Double {
        val s = RenderSettings(
            fontSize = 20f, textAlign = TextAlign.LEFT, wordScanning = true,
            wordLeadMs = leadMs, showCover = false, showBackground = false,
            showTextShadow = false, vizEnabled = false, bgShrink = false, bold = false
        )
        val g = BufferedImage(600, 60, BufferedImage.TYPE_INT_ARGB_PRE).createGraphics()
        try {
            val rows = LyricsPainter().buildRows(
                g = g, h = 60, boxTop = 2.0, boxH = 56.0, frame = frame(), s = s, layout = 1.0,
                textLeft = 20.0, textRight = 520.0,
                mainFont = Font(Font.SANS_SERIF, Font.PLAIN, 20),
                secondFont = Font(Font.SANS_SERIF, Font.PLAIN, 18),
                transition = null, nowNanos = 0L,
                mainFamily = Font.SANS_SERIF, secondFamily = Font.SANS_SERIF, romajiFamily = Font.SANS_SERIF
            )
            val mainRow = rows.firstOrNull { it.text == main }
            assertTrue(mainRow != null, "应画出主行")
            return mainRow!!.sungPx
        } finally {
            g.dispose()
        }
    }

    @Test
    fun `positive lead advances the word highlight`() {
        val base = sungPx(0)
        val ahead = sungPx(200)
        val behind = sungPx(-200)
        assertTrue(base > 0.0, "基准进度应大于 0：$base")
        assertTrue(ahead > base, "正 lead 应更靠前：$ahead vs $base")
        assertTrue(behind < base, "负 lead 应更靠后：$behind vs $base")
    }
}
