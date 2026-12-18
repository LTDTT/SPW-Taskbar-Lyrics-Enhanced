package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.Font
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 罗马音与主行的 x 对齐回归。
 *
 * 主行在居中/右对齐或在换句过渡里宽度变化时，`rowGeo` 会把主行放在
 * `textLeft` 右侧的某个位置；逐字罗马音若仍以 `textLeft` 为起点，就会相对歌词左移。
 */
class RomajiAlignmentTest {

    private val textLeft = 20.0
    private val textRight = 320.0
    private val main = "WWWWWWWWWW"

    private fun cells(text: String, romaji: String): Pair<List<LyricCell>, List<LyricCell>> {
        val mainCells = text.mapIndexed { i, c ->
            LyricCell(1000L + i * 300, 1000L + (i + 1) * 300, c.toString())
        }
        val romajiCells = romaji.mapIndexed { i, c ->
            LyricCell(1000L + i * 300, 1000L + (i + 1) * 300, c.toString())
        }
        return mainCells to romajiCells
    }

    @Test
    fun `ruby labels stay above their characters when centered`() {
        val s = RenderSettings(
            fontSize = 20f,
            bold = false,
            textAlign = TextAlign.CENTER,
            romajiMode = RomajiMode.ON,
            showCover = false,
            showBackground = false,
            showTextShadow = false,
            vizEnabled = false,
            bgShrink = false,
            wordScanning = false
        )
        val (mc, rc) = cells(main, "wwwwwwwwww")
        val frame = LyricsFrame(
            mainText = main,
            secondText = null,
            cover = null,
            cells = mc,
            positionMs = 2000L,
            lineStartMs = 1000L,
            lineEndMs = 4000L,
            romajiText = "wwwwwwwwww",
            romajiCells = rc
        )
        val g = BufferedImage(400, 60, BufferedImage.TYPE_INT_ARGB_PRE).createGraphics()
        val painter = LyricsPainter()
        val rows = painter.buildRows(
            g = g, h = 60, boxTop = 2.0, boxH = 56.0, frame = frame, s = s, layout = 1.0,
            textLeft = textLeft, textRight = textRight,
            mainFont = Font(Font.SANS_SERIF, Font.PLAIN, 20),
            secondFont = Font(Font.SANS_SERIF, Font.PLAIN, 18),
            transition = null, nowNanos = 0L,
            mainFamily = Font.SANS_SERIF, secondFamily = Font.SANS_SERIF, romajiFamily = Font.SANS_SERIF
        )
        g.dispose()

        val mainRow = rows.first()
        assertEquals(main, mainRow.text, "第一行应是主行")
        assertTrue(mainRow.left > textLeft + 10, "居中时主行左缘应明显右移，实际 ${mainRow.left}")

        val rubyRows = rows.drop(1).filter { it.text == "w" }
        assertEquals(main.length, rubyRows.size, "每个字都应有对应的罗马音")
        val cellW = mainRow.font.getStringBounds("W", g.fontRenderContext).width
        for (i in rubyRows.indices) {
            val expectedCenter = mainRow.left + (i + 0.5) * cellW
            val actualCenter = rubyRows[i].left + rubyRows[i].width / 2.0
            assertTrue(
                kotlin.math.abs(actualCenter - expectedCenter) <= 2.0,
                "第 ${i + 1} 个罗马音中心应约 $expectedCenter（主行 left=${mainRow.left}），实际 $actualCenter"
            )
        }
    }
}
