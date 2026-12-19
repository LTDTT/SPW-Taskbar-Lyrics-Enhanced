package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.Font
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 罗马音三排布局的对齐回归：
 * - 逐字罗马音必须压在对应歌词上方（居中 / 右对齐 / 无译文 / 过渡都成立）；
 * - 文本对齐必须同时作用于原文（整组一起横向移动）；
 * - 换句过渡里旧行不能套用当前行的块宽而「缩进」。
 */
class RomajiAlignmentTest {

    private val textLeft = 20.0
    private val textRight = 320.0
    private val availCenter = (textLeft + textRight) / 2.0

    private fun cells(text: String, romaji: String): Pair<List<LyricCell>, List<LyricCell>> {
        val mainCells = text.mapIndexed { i, c ->
            LyricCell(1000L + i * 300, 1000L + (i + 1) * 300, c.toString())
        }
        val romajiCells = romaji.mapIndexed { i, c ->
            LyricCell(1000L + i * 300, 1000L + (i + 1) * 300, c.toString())
        }
        return mainCells to romajiCells
    }

    private fun settings(align: TextAlign) = RenderSettings(
        fontSize = 20f,
        bold = false,
        textAlign = align,
        romajiMode = RomajiMode.ON,
        showCover = false,
        showBackground = false,
        showTextShadow = false,
        vizEnabled = false,
        bgShrink = false,
        wordScanning = false,
        translationGapPercent = 100
    )

    private fun frame(
        main: String, romaji: String, second: String? = null,
        lineStartMs: Long = 1000L, lineEndMs: Long = 4000L
    ): LyricsFrame {
        val (mc, rc) = cells(main, romaji)
        return LyricsFrame(
            mainText = main, secondText = second, cover = null, cells = mc,
            positionMs = 2000L, lineStartMs = lineStartMs, lineEndMs = lineEndMs,
            secondKind = SecondLineKind.TRANSLATION,
            romajiText = romaji, romajiCells = rc
        )
    }

    private fun buildRows(
        align: TextAlign, frame: LyricsFrame, transition: LineTransition? = null
    ): List<Row> {
        val g = BufferedImage(400, 60, BufferedImage.TYPE_INT_ARGB_PRE).createGraphics()
        try {
            return LyricsPainter().buildRows(
                g = g, h = 60, boxTop = 2.0, boxH = 56.0, frame = frame, s = settings(align),
                layout = 1.0, textLeft = textLeft, textRight = textRight,
                mainFont = Font(Font.SANS_SERIF, Font.PLAIN, 20),
                secondFont = Font(Font.SANS_SERIF, Font.PLAIN, 18),
                transition = transition, nowNanos = 12_000_000L,
                mainFamily = Font.SANS_SERIF, secondFamily = Font.SANS_SERIF, romajiFamily = Font.SANS_SERIF
            )
        } finally {
            g.dispose()
        }
    }

    private fun groupCenter(rows: List<Row>, mainText: String, transText: String): Double {
        val mainRow = rows.firstOrNull { it.text == mainText }
        val transRow = rows.firstOrNull { it.text == transText }
        assertNotNull(mainRow, "应画出主行 '$mainText'")
        assertNotNull(transRow, "应画出译文 '$transText'")
        return (mainRow!!.left + transRow!!.left + transRow.width) / 2.0
    }

    @Test
    fun `text alignment moves the original lyric together with the translation`() {
        val main = "WWWW"
        val frame = frame(main, "wwww", second = "译文")

        val leftMain = buildRows(TextAlign.LEFT, frame).first { it.text == main }
        val centerRows = buildRows(TextAlign.CENTER, frame)
        val rightMain = buildRows(TextAlign.RIGHT, frame).first { it.text == main }
        val centerMain = centerRows.first { it.text == main }

        assertTrue(
            leftMain.left < centerMain.left && centerMain.left < rightMain.left,
            "居中和右对齐应让原文整体右移：left=${leftMain.left} center=${centerMain.left} right=${rightMain.left}"
        )
        assertEquals(
            textLeft + 0.0, leftMain.left.toDouble(), 1.0, "左对齐时原文贴文字区左边"
        )
        assertEquals(
            availCenter, groupCenter(centerRows, main, "译文"), 3.0,
            "居中时整组应以文字区中心居中"
        )
        val rightTrans = buildRows(TextAlign.RIGHT, frame).first { it.text == "译文" }
        assertEquals(
            textRight, (rightTrans.left + rightTrans.width).toDouble(), 2.0,
            "右对齐时译文右缘应贴文字区右边"
        )
    }

    @Test
    fun `ruby labels stay above their characters when centered`() {
        val main = "WWWWWWWWWW"
        val frame = frame(main, "wwwwwwwwww")
        val rows = buildRows(TextAlign.CENTER, frame)
        val mainRow = rows.first()
        assertEquals(main, mainRow.text, "第一行应是主行")
        assertTrue(mainRow.left > textLeft + 10, "居中时主行左缘应明显右移，实际 ${mainRow.left}")

        val rubyRows = rows.drop(1).filter { it.text == "w" }
        assertEquals(main.length, rubyRows.size, "每个字都应有对应的罗马音")
        val cellW = mainRow.font.getStringBounds(
            "W", java.awt.font.FontRenderContext(null, true, true)
        ).width
        for (i in rubyRows.indices) {
            val expectedCenter = mainRow.left + (i + 0.5) * cellW
            val actualCenter = rubyRows[i].left + rubyRows[i].width / 2.0
            assertTrue(
                kotlin.math.abs(actualCenter - expectedCenter) <= 2.0,
                "第 ${i + 1} 个罗马音中心应约 $expectedCenter（主行 left=${mainRow.left}），实际 $actualCenter"
            )
        }
    }

    @Test
    fun `centered transition keeps old and new groups on the same center axis`() {
        val prevFrame = frame("WW", "ww", second = "旧译文", lineStartMs = 1000L, lineEndMs = 2000L)
        val curFrame = frame("WWWWWWWW", "wwwwwwww", second = "新译文", lineStartMs = 2000L, lineEndMs = 4000L)
        val transition = object : LineTransition(TransitionMode.SINGLE, prevFrame, 0L) {
            override fun state(nowNanos: Long): TransitionState = at(0.5)
            override fun finished(nowNanos: Long): Boolean = false
        }
        val rows = buildRows(TextAlign.CENTER, curFrame, transition)

        val prevCenter = groupCenter(rows, "WW", "旧译文")
        val curCenter = groupCenter(rows, "WWWWWWWW", "新译文")
        assertEquals(availCenter, prevCenter, 3.0, "居中时旧行组应围绕文字区中心")
        assertEquals(availCenter, curCenter, 3.0, "居中时新行组应围绕文字区中心")
        assertEquals(curCenter, prevCenter, 3.0, "新旧行组应共用同一条中心轴，而不是旧行被挤到一边")
    }
}
