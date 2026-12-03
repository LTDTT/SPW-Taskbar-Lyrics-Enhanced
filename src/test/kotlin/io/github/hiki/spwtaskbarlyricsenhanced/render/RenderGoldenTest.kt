package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricCell
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * 渲染像素基线（golden）。
 *
 * 为什么要它：这份渲染代码里「像素级正确」的东西太多——扫描羽化、长音强调的
 * 严丝合缝裁剪、转场缩放落点、gamma 补偿、掩膜/阴影的合成顺序。任何一次
 * 结构改造（例如把掩膜从整窗裁到字形包围盒）都可能只错一两个像素，
 * 肉眼未必看得出来，但用户会看到「重影 / 边缘发毛 / 字跳一下」。
 *
 * 基线是**提交进仓库的 PNG**：`src/test/resources/golden/<场景>.png`。
 * 重新生成（确认观感改动是预期的之后）：
 *
 * ```
 * .\gradlew.bat test --tests "*RenderGoldenTest*" -Dgolden.update=true
 * ```
 *
 * ⚠️ 基线依赖字体：本机没有「思源黑体」时整条测试**跳过**（CI 上通常没有），
 * 这是有意的——换字体渲染出的字形不同，比对没有意义。
 */
class RenderGoldenTest {

    /** 单通道允许的量化噪声（预乘/反预乘往返，见比对处的说明）。 */
    private val TOUCH_TOLERANCE = 2

    /**
     * 超过噪声阈值的像素个数上限。
     *
     * 当前实测：掩膜紧致化（v1.2.36）之后，12 个场景里
     * - 11 个场景 0 个超阈值像素；
     * - `narrow-bg`（45% 宽 × 70% 高，字体被截断到极限）有 **5 个**，
     *   都在首字左缘的同一条抗锯齿边上（人眼对比两张图完全一致）。
     * 留 8 个余量既是给这类边缘留口子，也仍然能抓住真正的回归：
     * 错位/重影/漏画会成百上千个像素超阈值。
     */
    private val MAX_BIG_PIXELS = 8

    private val w = 1900
    private val h = 84
    private val dpi = 1.75

    /** 固定时间步长：所有随时间收敛的东西（淡化、扫描追赶）都在这个节奏下确定。 */
    private val step = 16_000_000L
    private val origin = 50_000_000_000L

    private fun gradientCover(size: Int): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB_PRE)
        val g = img.createGraphics()
        for (y in 0 until size) {
            for (x in 0 until size) {
                g.color = Color((x * 255 / size), (y * 255 / size), 96, 255)
                g.fillRect(x, y, 1, 1)
            }
        }
        g.dispose()
        return img
    }

    private fun base() = RenderSettings(
        foregroundMode = ForegroundMode.CUSTOM,
        foregroundColor = "#FFFFFF",
        showBackground = true,
        backgroundOpacity = 60,
        showCover = true,
        coverSizePercent = 80,
        bgShrink = true,
        wordScanning = true,
        layoutScalePercent = 100
    )

    private fun plainFrame(
        main: String = "这是一句足够长的测试歌词用来触发截断与排版计算",
        second: String? = "a translation line that is long enough",
        cover: BufferedImage? = null,
        cells: List<LyricCell> = emptyList(),
        position: Long = 2_000L,
        start: Long = 1_000L,
        end: Long = 8_000L
    ) = LyricsFrame(
        mainText = main,
        secondText = second,
        cover = cover,
        cells = cells,
        positionMs = position,
        lineStartMs = start,
        lineEndMs = end,
        coverKey = "golden-song"
    )

    /** 把转场进度钉死在 [progress]，避免依赖真实时钟。 */
    private fun pinned(mode: TransitionMode, previous: LyricsFrame, progress: Double): LineTransition =
        object : LineTransition(mode, previous, 0L) {
            override fun state(nowNanos: Long): TransitionState = at(progress)
            override fun finished(nowNanos: Long): Boolean = false
        }

    private fun render(
        settings: RenderSettings,
        frame: LyricsFrame,
        transition: LineTransition? = null,
        offsetY: Double = 0.0,
        frames: Int = 24
    ): BufferedImage {
        val painter = LyricsPainter()
        val canvas = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
        // 多画几帧：封面淡化 250ms、扫描 90ms 追赶都要收敛，否则基线会随首帧状态漂移
        for (i in 0 until frames) {
            painter.paint(canvas, frame, settings, dpi, transition, offsetY, origin + i * step)
        }
        return canvas
    }

    private class Case(
        val name: String,
        val settings: RenderSettings,
        val frame: LyricsFrame,
        val transition: LineTransition? = null,
        val offsetY: Double = 0.0
    )

    private fun cases(): List<Case> {
        val cover = gradientCover(160)
        val longCells = listOf(
            LyricCell(1_000, 1_200, "长"),
            LyricCell(1_200, 3_000, "音"),
            LyricCell(3_000, 3_400, "测")
        )
        val shortCells = listOf(
            LyricCell(1_000, 1_400, "逐"),
            LyricCell(1_400, 1_800, "字"),
            LyricCell(1_800, 2_200, "扫"),
            LyricCell(2_200, 2_600, "描")
        )
        val prev = plainFrame(main = "上一句歌词在这里", second = null, position = 900)
        val curr = plainFrame(main = "这一句正在滚进来", second = null, position = 1_600)

        return listOf(
            Case("static", base(), plainFrame()),
            Case("static-no-shadow", base().copy(showTextShadow = false), plainFrame()),
            Case("no-second-line", base(), plainFrame(second = null)),
            Case("scan-half", base(), plainFrame(main = "逐字扫描", second = null, cells = shortCells, position = 1_600)),
            Case("emphasis", base(), plainFrame(main = "长音测", second = null, cells = longCells, position = 2_000)),
            Case(
                "transition-half", base(),
                curr, pinned(TransitionMode.SINGLE, prev, 0.5)
            ),
            Case(
                "transition-pair-half", base(), curr,
                pinned(TransitionMode.TRANSLATION_PAIR, prev, 0.5)
            ),
            Case("fade-offset", base(), plainFrame(), offsetY = 2.0),
            Case(
                "cover-right", base().copy(coverSide = CoverSide.RIGHT, coverRadiusPercent = 50),
                plainFrame(cover = cover)
            ),
            Case(
                "monet-gradient", base().copy(foregroundMode = ForegroundMode.MONET_GRADIENT),
                plainFrame(cover = cover)
            ),
            Case("narrow-bg", base().copy(bgWidthPercent = 45, bgHeightPercent = 70), plainFrame()),
            Case("no-shrink", base().copy(bgShrink = false), plainFrame())
        )
    }

    /**
     * 取**非预乘** ARGB 像素。
     *
     * 画布是 `TYPE_INT_ARGB_PRE`，直接写 PNG 会先反预乘一次、比对时再反预乘一次，
     * 半透明像素上两次取整不一致——基线会「自己变」。统一在非预乘空间里存取，
     * 同一次取整，基线才稳定。
     */
    private fun pixels(img: BufferedImage): IntArray {
        val out = IntArray(w * h)
        img.getRGB(0, 0, w, h, out, 0, w)
        return out
    }

    /** 四个通道里最大的差值（ARGB）。 */
    private fun maxChannelDelta(a: Int, b: Int): Int {
        var max = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            val d = kotlin.math.abs(((a ushr shift) and 0xFF) - ((b ushr shift) and 0xFF))
            if (d > max) max = d
        }
        return max
    }

    /** 由非预乘像素写出 PNG 用的图（TYPE_INT_ARGB，不再预乘）。 */
    private fun straightImage(pixels: IntArray): BufferedImage {
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        out.setRGB(0, 0, w, h, pixels, 0, w)
        return out
    }

    @Test
    fun `renderer output matches committed golden baselines`() {
        // 像素基线跟**具体字体**绑定（同一段字，换字体就是另一批像素），
        // 所以不能无条件跑：CI 上字体与作者机器不同，必然全红。
        // 用显式开关控制，改渲染时本地跑一次：
        //   1) 生成/更新基线：.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true
        //   2) 只校验：        .\gradlew.bat test --tests "*RenderGoldenTest*"
        // 想让它进 CI，得先把字体随测试资源打包（思源黑体 OFL，可直接分发）。
        assumeTrue(
            "像素基线只在显式开启时运行（GOLDEN=1 或 -Pgolden.update=true），它不是跨机器的断言",
            System.getenv("GOLDEN") == "1" ||
                System.getProperty("golden.update") == "true"
        )

        val dir = File("src/test/resources/golden")
        dir.mkdirs()
        val update = System.getenv("GOLDEN_UPDATE") == "1" ||
            System.getProperty("golden.update") == "true"

        val failures = ArrayList<String>()
        for (case in cases()) {
            val img = render(case.settings, case.frame, case.transition, case.offsetY)
            val got = pixels(img)
            if (System.getenv("GOLDEN_DUMP") == "1") {
                ImageIO.write(straightImage(got), "png", File("build/dump-${case.name}.png"))
            }
            val file = File(dir, case.name + ".png")
            if (update || !file.exists()) {
                ImageIO.write(straightImage(got), "png", file)
                continue
            }
            val ref = ImageIO.read(file)
            assertTrue(ref.width == w && ref.height == h, "${case.name}: 基线尺寸不匹配")
            val want = pixels(ref)
            var diff = 0
            var maxDelta = 0
            var big = 0
            val samples = StringBuilder()
            for (i in got.indices) {
                if (got[i] != want[i]) {
                    diff++
                    val d = maxChannelDelta(got[i], want[i])
                    if (d > maxDelta) maxDelta = d
                    if (d > TOUCH_TOLERANCE) {
                        big++
                        if (big <= 6) {
                            samples.append(
                                " [%d,%d] want=%08X got=%08X".format(i % w, i / w, want[i], got[i])
                            )
                        }
                    }
                }
            }
            // 允许的差异：
            // - 单个通道 ≤ 2：掩膜是「预乘画布 → getRGB 反预乘 → 非预乘缓存图」，
            //   再贴回预乘画布，这一来一回本来就有 1~2 级量化误差；
            // - 超出的像素必须极少（见 MAX_BIG_PIXELS 的说明）。
            if (big > MAX_BIG_PIXELS) {
                failures += "${case.name}: $diff 个像素不同（超过容差 $big 个），最大通道差 $maxDelta$samples"
            }
        }
        assertEquals(0, failures.size, "像素基线与当前渲染不一致：\n" + failures.joinToString("\n"))
    }
}
