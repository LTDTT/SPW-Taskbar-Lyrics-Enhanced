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
    fun `previous line keeps its own alignment during a centered transition`() {
        // 居中 + 有译文时：每行的主行块宽 = 该行原文宽度 → 主行从 textLeft 开始。
        // 换句过渡里若把旧行塞进「当前行」的块宽重新居中，旧行就会整组向右缩进，
        // 与下一行对不上。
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
            wordScanning = false,
            translationGapPercent = 100
        )
        val prevMain = "WW"
        val curMain = "WWWWWWWW"
        val (prevMc, prevRc) = cells(prevMain, "ww")
        val (curMc, curRc) = cells(curMain, "wwwwwwww")
        val prevFrame = LyricsFrame(
            mainText = prevMain, secondText = "旧译文", cover = null, cells = prevMc,
            positionMs = 1500L, lineStartMs = 1000L, lineEndMs = 2000L,
            secondKind = SecondLineKind.TRANSLATION,
            romajiText = "ww", romajiCells = prevRc
        )
        val curFrame = LyricsFrame(
            mainText = curMain, secondText = "新译文", cover = null, cells = curMc,
            positionMs = 2000L, lineStartMs = 2000L, lineEndMs = 4000L,
            secondKind = SecondLineKind.TRANSLATION,
            romajiText = "wwwwwwww", romajiCells = curRc
        )
        val transition = object : LineTransition(TransitionMode.SINGLE, prevFrame, 0L) {
            override fun state(nowNanos: Long): TransitionState = at(0.5)
            override fun finished(nowNanos: Long): Boolean = false
        }
        val g = BufferedImage(400, 60, BufferedImage.TYPE_INT_ARGB_PRE).createGraphics()
        val rows = LyricsPainter().buildRows(
            g = g, h = 60, boxTop = 2.0, boxH = 56.0, frame = curFrame, s = s, layout = 1.0,
            textLeft = textLeft, textRight = textRight,
            mainFont = Font(Font.SANS_SERIF, Font.PLAIN, 20),
            secondFont = Font(Font.SANS_SERIF, Font.PLAIN, 18),
            transition = transition, nowNanos = 12_000_000L,
            mainFamily = Font.SANS_SERIF, secondFamily = Font.SANS_SERIF, romajiFamily = Font.SANS_SERIF
        )
        g.dispose()

        val prevRow = rows.firstOrNull { it.text == prevMain }
        val curRow = rows.firstOrNull { it.text == curMain }
        assertTrue(prevRow != null, "应画出旧行主行")
        assertTrue(curRow != null, "应画出新行主行")
        assertEquals(curRow!!.left, prevRow!!.left, "旧行与新行应对齐到同一起点，而不是旧行向右缩进")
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
