package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.image.BufferedImage

/** NEXT 模式（第二行显示下一句）的提升过渡接缝探针。 */
class TransitionProbeTest {

    private val lrc = """
[00:56.356]<00:56.356>魂<00:56.972>の<00:57.163>白<00:57.485>い<00:57.816>白<00:58.180>い<00:58.490>色<00:58.926>で<00:59.884>
[00:56.356]<00:56.356>只想用灵魂纯白的色泽<00:59.884>
[00:59.884]<00:59.884>喜<01:00.779>び<01:00.974>の<01:01.403>火<01:01.674>に<01:02.927>火<01:03.154>を<01:03.669>つ<01:03.827>け<01:04.016>た<01:04.270>い<01:04.493>だ<01:04.766>け<01:05.313>
[00:59.884]<00:59.884>为喜悦的火焰再添上一把火<01:05.313>
""".trimIndent()

    private val w = 640
    private val h = 64

    @Test
    fun nextModePromotionSeam() {
        val lines = LrcParser.parse(lrc)
        assertEquals(2, lines.size)
        val prevLine = lines[0]
        val nextLine = lines[1]

        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val painter = LyricsPainter()
        val s = RenderSettings()

        fun snap(): IntArray {
            val px = IntArray(w * h); img.getRGB(0, 0, w, h, px, 0, w); return px
        }
        fun diff(a: IntArray, b: IntArray, y0: Int, y1: Int): Long {
            var d = 0L
            for (y in y0 until y1) for (x in 0 until w) {
                val i = y * w + x; val p = a[i]; val q = b[i]
                d += kotlin.math.abs((p ushr 16 and 0xFF) - (q ushr 16 and 0xFF)).toLong()
                d += kotlin.math.abs((p ushr 8 and 0xFF) - (q ushr 8 and 0xFF)).toLong()
                d += kotlin.math.abs((p and 0xFF) - (q and 0xFF)).toLong()
                d += kotlin.math.abs((p ushr 24 and 0xFF) - (q ushr 24 and 0xFF)).toLong()
            }
            return d
        }

        // 静态旧帧：第二行显示「下一句」（NEXT 模式）
        val staticPrevFrame = LyricsFrame(
            mainText = prevLine.text, secondText = nextLine.text, cover = null,
            cells = prevLine.cells, positionMs = prevLine.endMs,
            lineStartMs = prevLine.startMs, lineEndMs = prevLine.endMs,
            secondKind = SecondLineKind.NEXT
        )
        painter.paint(img, staticPrevFrame, s, 1.0, null, 0.0, 0L)
        val staticPrev = snap()

        // SINGLE 模式过渡首帧（progress=0）
        val nextFrame = LyricsFrame(
            mainText = nextLine.text, secondText = null, cover = null,
            cells = nextLine.cells, positionMs = nextLine.startMs,
            lineStartMs = nextLine.startMs, lineEndMs = nextLine.endMs,
            secondKind = SecondLineKind.NEXT
        )
        val tr0 = object : LineTransition(TransitionMode.SINGLE, staticPrevFrame, 0L) {
            override fun state(nowNanos: Long) = at(0.0)
            override fun finished(nowNanos: Long) = false
        }
        painter.paint(img, nextFrame, s, 1.0, tr0, 0.0, 1_000_000L)
        val entry = snap()
        println("NEXT 模式入口跳变: 全图=${diff(staticPrev, entry, 0, h)} 上半=${diff(staticPrev, entry, 0, h / 2)} 下半=${diff(staticPrev, entry, h / 2, h)}")

        // 对照：内部基线（随机取两帧）
        val trA = object : LineTransition(TransitionMode.SINGLE, staticPrevFrame, 0L) {
            override fun state(nowNanos: Long) = at(0.3)
            override fun finished(nowNanos: Long) = false
        }
        val fA = nextFrame.copy(positionMs = nextLine.startMs + 168)
        painter.paint(img, fA, s, 1.0, trA, 0.0, 168_000_000L)
        val a = snap()
        val trB = object : LineTransition(TransitionMode.SINGLE, staticPrevFrame, 0L) {
            override fun state(nowNanos: Long) = at(0.3222)
            override fun finished(nowNanos: Long) = false
        }
        val fB = nextFrame.copy(positionMs = nextLine.startMs + 184)
        painter.paint(img, fB, s, 1.0, trB, 0.0, 184_000_000L)
        val b = snap()
        println("NEXT 模式内部基线: 全图=${diff(a, b, 0, h)}")
    }
}