package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 渲染**结构不变量**：与字体无关，因此能在 CI 上跑（不像像素基线那样依赖本机字体）。
 *
 * 背景：`RenderGoldenTest` 是逐像素基线，只有装了同款字体的机器才能比对，
 * 默认跳过；而真正容易改坏的东西往往是**几何/层级**，不是某几个抗锯齿像素：
 *
 * - 逐字扫描的边界有没有跟着已唱宽度走；
 * - 封面的占位有没有让文字右移对应的宽度；
 * - 阴影是不是只落在文字下方（而不是四周描边）；
 * - 「背景随歌词收缩」是不是真的收窄了。
 *
 * 这些用"两次渲染求差集"就能验证，且对所有字体都成立。
 */
class RendererInvariantTest {

    private val w = 900
    private val h = 60
    private val dpi = 1.0

    private fun settings(scan: Boolean = false, cover: Boolean = false, shrink: Boolean = false) =
        RenderSettings(
            foregroundMode = ForegroundMode.CUSTOM,
            foregroundColor = "#FFFFFF",
            showBackground = false,
            showCover = cover,
            showTextShadow = false,
            bgShrink = shrink,
            wordScanning = scan,
            layoutScalePercent = 100,
            fontSize = 20f
        )

    /** 4 个等长单元，位置 2000ms 时正好走完一半。 */
    private fun halfSungFrame(cells: List<LyricCell>, position: Long) = LyricsFrame(
        mainText = "ABCDEFGHIJ",
        secondText = null,
        cover = null,
        cells = cells,
        positionMs = position,
        lineStartMs = 0L,
        lineEndMs = 4_000L
    )

    private val cells = (0 until 4).map { i ->
        LyricCell(
            startMs = i * 1_000L,
            endMs = (i + 1) * 1_000L,
            text = "AB".substring(0, 1) + "CDEFGHIJ".substring(i * 2, i * 2 + 1)
        )
    }

    private fun render(
        s: RenderSettings,
        frame: LyricsFrame,
        frames: Int = 10,
        cover: BufferedImage? = null,
        transition: LineTransition? = null
    ): IntArray {
        val painter = LyricsPainter()
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        val f = if (cover != null) frame.copy(cover = cover, coverKey = "inv") else frame
        repeat(frames) { i ->
            painter.paint(img, f, s, dpi, transition, 0.0, 1_000_000_000L + i * 16_000_000L)
        }
        return (img.raster.dataBuffer as DataBufferInt).data.copyOf()
    }

    /** 把转场进度钉死在 [progress]，避免依赖真实时钟。 */
    private fun pinned(mode: TransitionMode, previous: LyricsFrame, progress: Double): LineTransition =
        object : LineTransition(mode, previous, 0L) {
            override fun state(nowNanos: Long): TransitionState =
                TransitionState(progress, progress, progress, 1.0 - progress)
            override fun finished(nowNanos: Long): Boolean = false
        }

    private fun alpha(p: Int) = (p ushr 24) and 0xFF

    private class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    private fun boxOf(px: IntArray, threshold: Int = 32): Box? {
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (alpha(px[y * w + x]) > threshold) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
        return if (x1 < 0) null else Box(x0, y0, x1, y1)
    }

    private fun diffBox(a: IntArray, b: IntArray): Box? {
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (a[i] != b[i]) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
            }
        }
        return if (x1 < 0) null else Box(x0, y0, x1, y1)
    }

    @Test
    fun `low performance skips the cover crossfade`() {
        fun solid(color: java.awt.Color) = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB_PRE).also {
            val g = it.createGraphics(); g.color = color; g.fillRect(0, 0, 64, 64); g.dispose()
        }

        fun afterSwitch(low: Boolean): IntArray {
            val painter = LyricsPainter()
            val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
            val base = LyricsFrame("AB", null, null, emptyList(), 0L, 0L, 4_000L)
            val red = base.copy(cover = solid(java.awt.Color.RED), coverKey = "a")
            val blue = base.copy(cover = solid(java.awt.Color.BLUE), coverKey = "b")
            val settings = settings(cover = true).copy(lowPerformance = low)
            val t0 = 5_000_000_000L
            // 先稳定在红色封面，再切到蓝色封面并只画一帧（16ms 后，淡化远未完成）
            repeat(4) { painter.paint(img, red, settings, dpi, null, 0.0, t0 + it * 16_000_000L) }
            painter.paint(img, blue, settings, dpi, null, 0.0, t0 + 4 * 16_000_000L)
            return (img.raster.dataBuffer as DataBufferInt).data.copyOf()
        }

        fun count(px: IntArray, test: (Int, Int, Int) -> Boolean): Int {
            var n = 0
            for (p in px) {
                val a = (p ushr 24) and 0xFF
                if (a < 200) continue
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (test(r, g, b)) n++
            }
            return n
        }

        val normal = afterSwitch(low = false)
        val low = afterSwitch(low = true)

        val normalRed = count(normal) { r, _, b -> r > 150 && b < 100 }
        val normalBlue = count(normal) { _, _, b -> b > 200 }
        val lowBlue = count(low) { _, _, b -> b > 200 }
        val lowRed = count(low) { r, _, b -> r > 150 && b < 100 }
        println("[invariant] normal red=$normalRed blue=$normalBlue | low red=$lowRed blue=$lowBlue")

        // 低性能模式：切图一帧就到位（纯蓝）
        assertTrue(lowBlue > 100, "低性能模式下封面应立即换成新图（蓝色像素 $lowBlue）")
        assertTrue(lowRed < 50, "低性能模式不应再画旧封面（红色像素 $lowRed）")
        // 普通模式：这一帧还处在淡化早期，旧封面仍占主导
        assertTrue(normalBlue == 0 || normalRed > normalBlue, "普通模式此时应仍在淡化（红=$normalRed 蓝=$normalBlue）")
    }

    @Test
    fun `low performance snaps the background shrink instead of easing`() {
        val long = LyricsFrame("ABCDEFGHIJKLMNOPQRST", null, null, emptyList(), 0L, 0L, 4_000L)
        val short = LyricsFrame("AB", null, null, emptyList(), 0L, 0L, 4_000L)

        fun bg(low: Boolean) = settings(shrink = true)
            .copy(showBackground = true, backgroundOpacity = 100, lowPerformance = low)

        /** 用**同一个 painter**：先画长句收敛出宽胶囊，再切短句只画一帧。 */
        fun widthAfterSwitch(low: Boolean): Int {
            val painter = LyricsPainter()
            val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
            val s = bg(low)
            val t0 = 3_000_000_000L
            repeat(40) { painter.paint(img, long, s, dpi, null, 0.0, t0 + it * 16_000_000L) }
            painter.paint(img, short, s, dpi, null, 0.0, t0 + 40 * 16_000_000L)
            val box = boxOf((img.raster.dataBuffer as DataBufferInt).data.copyOf(), threshold = 8)
                ?: error("应画出背景胶囊")
            return box.x1 - box.x0 + 1
        }

        // 目标宽度 = 短句稳定后的胶囊宽度
        fun convergedWidth(): Int {
            val painter = LyricsPainter()
            val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
            val s = bg(false)
            repeat(40) { painter.paint(img, short, s, dpi, null, 0.0, 3_000_000_000L + it * 16_000_000L) }
            val box = boxOf((img.raster.dataBuffer as DataBufferInt).data.copyOf(), threshold = 8)!!
            return box.x1 - box.x0 + 1
        }

        val target = convergedWidth()
        val eased = widthAfterSwitch(low = false)
        val snapped = widthAfterSwitch(low = true)
        println("[invariant] target=$target eased=$eased snapped=$snapped")

        assertTrue(
            kotlin.math.abs(snapped - target) <= 2,
            "低性能模式切到短句应立刻贴上目标宽度（$snapped vs $target）"
        )
        assertTrue(
            eased > target + 5,
            "普通模式同一帧还在从宽往窄收（$eased vs $target），否则说明平滑没生效"
        )
    }

    /** 每行（y）的墨迹像素数。 */
    private fun inkRows(px: IntArray): IntArray {
        val out = IntArray(h)
        for (y in 0 until h) {
            var c = 0
            for (x in 0 until w) if (alpha(px[y * w + x]) > 64) c++
            out[y] = c
        }
        return out
    }

    /** 墨迹被空白行分成了几段（相邻的墨迹行算一段）。 */
    private fun bandCount(rows: IntArray): Int {
        var bands = 0
        var inBand = false
        for (v in rows) {
            if (v > 0 && !inBand) { bands++; inBand = true }
            if (v == 0) inBand = false
        }
        return bands
    }

    @Test
    fun `romaji and main text do not overlap`() {
        val frame = LyricsFrame("このそらのあお", null, null, emptyList(), 0L, 0L, 4_000L)
        val withRomaji = frame.copy(romajiText = "konosoranoao")

        val plain = bandCount(inkRows(render(settings(), frame)))
        val romaji = bandCount(inkRows(render(settings().copy(romajiMode = RomajiMode.ON), withRomaji)))

        println("[invariant] bands plain=$plain romaji=$romaji")
        assertEquals(1, plain, "没有罗马音时应是一整段文字")
        assertTrue(
            romaji >= 2,
            "罗马音和原文之间应有空白隔开（否则就是重影），实际段数=$romaji"
        )
    }

    @Test
    fun `translation sits beside the romaji pair`() {
        val base = LyricsFrame("あい", null, null, emptyList(), 0L, 0L, 4_000L)
        val s = settings().copy(romajiMode = RomajiMode.ON)

        val withoutTranslation = render(s, base.copy(romajiText = "ai"), frames = 2)
        val withTranslation = render(s, base.copy(romajiText = "ai", secondText = "翻译文字"), frames = 2)

        fun maxInkX(px: IntArray): Int {
            for (x in w - 1 downTo 0) for (y in 0 until h) if (alpha(px[y * w + x]) > 64) return x
            return -1
        }
        val x0 = maxInkX(withoutTranslation)
        val x1 = maxInkX(withTranslation)
        println("[invariant] maxInkX without=$x0 with=$x1")
        assertTrue(
            x1 > x0 + 80,
            "译文应排在罗马音+原文的右侧（with=$x1, without=$x0）"
        )
    }

    @Test
    fun `translation gap setting moves the translation`() {
        val frame = LyricsFrame(
            mainText = "あい",
            secondText = "翻译文字",
            cover = null,
            cells = emptyList(),
            positionMs = 0L,
            lineStartMs = 0L,
            lineEndMs = 4_000L,
            romajiText = "ai"
        )
        val tight = render(settings().copy(romajiMode = RomajiMode.ON, translationGapPercent = 0), frame)
        val wide = render(settings().copy(romajiMode = RomajiMode.ON, translationGapPercent = 300), frame)

        // 按列统计墨迹，找出「有字」的列区间；间距足够大时原文块与译文块之间会出现空列
        fun columnRuns(px: IntArray): List<IntRange> {
            val cols = BooleanArray(w)
            for (x in 0 until w) {
                for (y in 0 until h) if (alpha(px[y * w + x]) > 64) { cols[x] = true; break }
            }
            val runs = ArrayList<IntRange>()
            var start = -1
            for (x in 0 until w) {
                if (cols[x] && start < 0) start = x
                if (!cols[x] && start >= 0) { runs += start until x; start = -1 }
            }
            if (start >= 0) runs += start until w
            return runs
        }

        val a = columnRuns(tight)
        val b = columnRuns(wide)
        println("[invariant] runs tight=$a wide=$b")
        assertTrue(b.size >= 2, "间距拉大后原文与译文之间应出现空列（runs=$b）")
        assertTrue(
            b.last().first > a.last().first,
            "调大间距后译文应右移（tight=${a.last().first}, wide=${b.last().first}）"
        )
    }

    @Test
    fun `romaji is truncated together with the ellipsized lyric`() {
        // 一行长假名：窗口放不下，原文会被省略号截断
        val cells = listOf(
            LyricCell(0, 500, "あいうえお"),
            LyricCell(500, 1000, "かきくけこ"),
            LyricCell(1000, 1500, "さしすせそ"),
            LyricCell(1500, 2000, "たちつてと"),
            LyricCell(2000, 2500, "なにぬねの"),
            LyricCell(2500, 3000, "はひふへほ")
        )
        val frame = LyricsFrame(
            mainText = "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほ",
            secondText = "译文在这里",
            cover = null,
            cells = cells,
            positionMs = 0L,
            lineStartMs = 0L,
            lineEndMs = 4_000L,
            romajiText = "aiueokakikukekosashisusesotachitsutetona"
        )
        val px = render(settings().copy(romajiMode = RomajiMode.ON), frame, frames = 2)

        fun maxX(fromY: Int, toY: Int): Int {
            for (x in w - 1 downTo 0) for (y in fromY until toY) if (alpha(px[y * w + x]) > 64) return x
            return -1
        }
        // 罗马音在上半部分，原文在下一点
        val romajiMax = maxX(0, h / 3)
        val mainMax = maxX(h / 3, h * 2 / 3)
        println("[invariant] romajiMax=$romajiMax mainMax=$mainMax")
        assertTrue(romajiMax >= 0 && mainMax >= 0, "两行都应有内容")
        assertTrue(
            romajiMax <= mainMax + 8,
            "罗马音不应超出被截断的原文（romajiMax=$romajiMax, mainMax=$mainMax）"
        )
    }

    @Test
    fun `romaji layout still animates line changes`() {
        val prev = LyricsFrame(
            "あいうえお", "译文", null, emptyList(), 0L, 0L, 4_000L,
            romajiText = "aiueo"
        )
        val curr = LyricsFrame(
            "かきくけこ", "另一句", null, emptyList(), 0L, 0L, 4_000L,
            romajiText = "kakikukeko"
        )
        val s = settings().copy(romajiMode = RomajiMode.ON)

        val still = render(s, curr, frames = 2)
        val moving = render(s, curr, frames = 2, transition = pinned(TransitionMode.SINGLE, prev, 0.5))

        var diff = 0
        for (i in still.indices) if (still[i] != moving[i]) diff++
        println("[invariant] romaji transition diff=$diff")
        assertTrue(diff > 500, "罗马音布局换句时应处于动画中间态（diff=$diff）")
    }

    @Test
    fun `long lines wrap into two bands when enabled`() {
        // 200 个假名：一行绝对放不下
        val long = "あ".repeat(200)
        val frame = LyricsFrame(long, null, null, emptyList(), 0L, 0L, 4_000L)

        val truncated = bandCount(inkRows(render(settings().copy(wrapLongLines = false), frame)))
        val wrapped = bandCount(inkRows(render(settings().copy(wrapLongLines = true), frame)))

        println("[invariant] bands truncated=$truncated wrapped=$wrapped")
        assertEquals(1, truncated, "关闭折行时应是单行 + 省略号")
        assertTrue(wrapped >= 2, "开启折行后应折成两段文字（实际 $wrapped 段）")
    }

    @Test
    fun `wrapped layout drops the translation when space is tight`() {
        val long = "あ".repeat(200)
        val frame = LyricsFrame(long, "译文行", null, emptyList(), 0L, 0L, 4_000L)
        val px = render(settings().copy(wrapLongLines = true), frame, frames = 2)
        val bands = bandCount(inkRows(px))
        println("[invariant] tight-wrap bands=$bands")
        // 两排歌词 + 译文放不下 → 译文让位；折行本身仍生效（两段文字）
        assertEquals(2, bands, "应折成两排歌词且不画译文（实际 $bands 段）")
    }

    @Test
    fun `scan boundary follows the sung width`() {
        // 注意：不能拿「开扫描」和「关扫描」相比——那是整行底色都不一样（0.588 vs 0.882），
        // 差集会覆盖整行。要比的是**两个不同进度**的扫描：差异只出现在两段边界之间。
        val noScan = render(settings(scan = false), halfSungFrame(cells, 2_000))
        val quarter = render(settings(scan = true), halfSungFrame(cells, 1_000))
        val threeQuarter = render(settings(scan = true), halfSungFrame(cells, 3_000))

        val ink = boxOf(noScan) ?: error("没有文字像素")
        val span = diffBox(quarter, threeQuarter) ?: error("25% 与 75% 的扫描应不同")

        val textWidth = (ink.x1 - ink.x0).toDouble()
        val from = (span.x0 - ink.x0) / textWidth
        val to = (span.x1 - ink.x0) / textWidth
        println("[invariant] ink=${ink.x0}..${ink.x1} scanDiff=${span.x0}..${span.x1} from=$from to=$to")

        // 两个进度之间的差集，左缘应接近 25%、右缘接近 75%（留出羽化与字宽误差）
        assertTrue(from in 0.10..0.45, "扫描差异的左缘应接近 25%，实际 $from")
        assertTrue(to in 0.60..0.95, "扫描差异的右缘应接近 75%，实际 $to")
    }

    @Test
    fun `cover slot shifts the text by cover width plus gap`() {
        // 封面用**全透明**图：占位（走布局）但不产生墨迹，这样测到的就是纯文字的位置
        val cover = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB_PRE)
        val frame = LyricsFrame("ABCDEFGHIJ", null, null, emptyList(), 0L, 0L, 4_000L)
        val without = render(settings(cover = false), frame)
        val with = render(settings(cover = true), frame, cover = cover)

        val a = boxOf(without) ?: error("无封面时应有文字")
        val b = boxOf(with) ?: error("有封面时应有内容")

        // 文字左缘的位移 = 封面边长 + 间距（都由 LyricsLayout 从设置算出，与字体无关）
        val layout = LyricsLayout.scale(dpi, settings())
        val boxH = LyricsLayout.boxHeightPx(h, layout, 100)
        val coverSize = LyricsLayout.coverSizePx(settings(), layout, boxH)
        val expectedShift = coverSize + (settings().coverGap * layout).toInt()
        val shift = b.x0 - a.x0
        println("[invariant] coverSize=$coverSize shift=$shift expected=$expectedShift")
        assertTrue(
            kotlin.math.abs(shift - expectedShift) <= 3,
            "文字应右移约 ${expectedShift}px（封面 + 间距），实际 $shift"
        )
    }

    @Test
    fun `shadow only darkens below the glyphs`() {
        val dark = settings().copy(showTextShadow = true)
        val noShadow = render(settings(), halfSungFrame(emptyList(), 0))
        val withShadow = render(dark, halfSungFrame(emptyList(), 0))

        val ink = boxOf(noShadow) ?: error("没有文字像素")
        val diff = diffBox(noShadow, withShadow) ?: error("开关阴影应改变画面")
        println("[invariant] inkY=${ink.y0}..${ink.y1} diffY=${diff.y0}..${diff.y1}")
        // 阴影 = 文字 alpha 的下移 + 模糊：模糊本身会向四周扩 1~3px，
        // 所以不能断言"只出现在下方"，只能断言"重心在下方、上方外扩很小"。
        assertTrue(
            diff.y0 >= ink.y0 - 4,
            "阴影不该在文字上方扩出太多（diff.y0=${diff.y0} ink.y0=${ink.y0}）"
        )
        assertTrue(
            diff.y1 > ink.y1,
            "阴影应向下延伸（diff.y1=${diff.y1} ink.y1=${ink.y1}）"
        )
    }

    @Test
    fun `background shrink narrows the pill for short text`() {
        val shortFrame = LyricsFrame("AB", null, null, emptyList(), 0L, 0L, 4_000L)
        val bg = settings(shrink = true).copy(showBackground = true, backgroundOpacity = 100)
        val px = render(bg, shortFrame)
        val box = boxOf(px, threshold = 8) ?: error("应画出背景胶囊")
        val width = box.x1 - box.x0 + 1
        println("[invariant] short-text pill width=$width / canvas=$w")
        assertTrue(
            width < w * 3 / 4,
            "短歌词时背景应收缩（实际 $width，画布 $w）"
        )
    }
}
