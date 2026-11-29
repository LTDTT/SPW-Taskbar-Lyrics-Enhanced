package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import java.awt.Color
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.awt.geom.RoundRectangle2D
import kotlin.math.pow
import kotlin.math.sin

/**
 * 音频可视化的数据源：给出每根「柱子」的能量（0..1）。
 *
 * ⚠️ 当前生产实现是 [SimulatedVizSource]（**模拟律动**）：真实频谱需要 WASAPI
 * 回环捕获音频流，Java 侧没有可用接口（宿主 Workshop API 也不提供采样数据）。
 * 未来接入真实音频源时，只需另写一个实现替换，渲染与配置不用动。
 */
interface VizSource {
    /**
     * @param nowMs 单调毫秒时钟（调用方持续推进）
     * @param playing 是否正在播放；false 时能量应逐渐衰减到 0
     * @param sensitivity 灵敏度倍率（约 0.5..2.0）
     */
    fun levels(nowMs: Long, playing: Boolean, sensitivity: Float = 1f): FloatArray
}

/**
 * 模拟律动源。
 *
 * 每根柱子是一条相位/频率不同的慢速游走曲线，叠加节拍脉动与低频偏置。
 * 非播放时指数衰减到 0。对同一调用序列完全确定（便于测试）。
 */
class SimulatedVizSource(
    private val bars: Int = DEFAULT_BARS,
    private val seed: Long = 7L
) : VizSource {

    private val current = FloatArray(bars)
    private var lastMs = Long.MIN_VALUE

    override fun levels(nowMs: Long, playing: Boolean, sensitivity: Float): FloatArray {
        val dt = if (lastMs == Long.MIN_VALUE) TICK_MS else (nowMs - lastMs).coerceIn(0L, 250L)
        lastMs = nowMs
        // 按实际间隔缩放的指数逼近：多窗格并发调用也不会跑快
        val k = (dt.toFloat() / TICK_MS).coerceIn(0.15f, 3f) * (if (playing) 0.38f else 0.30f)
        for (i in 0 until bars) {
            val target = if (playing) pseudo(i, nowMs, sensitivity) else 0f
            current[i] += (target - current[i]) * k
            if (current[i] < 0f) current[i] = 0f
            if (current[i] > 1f) current[i] = 1f
        }
        return current.copyOf()
    }

    private fun pseudo(i: Int, nowMs: Long, sensitivity: Float): Float {
        val t = nowMs / 1000.0
        val freq = 0.55 + 0.13 * ((i * 7 + seed) % 5)
        val wobble = sin(t * freq * 2.1 + i * 0.73 + seed) * 0.5 + 0.5
        val beat = (sin(t * 2.4 + seed * 0.31) * 0.5 + 0.5).pow(2.2)
        val bassBias = 1.0 - i.toDouble() / bars * 0.35
        val v = (0.30 + 0.52 * wobble * (0.42 + 0.58 * beat)) * bassBias * sensitivity
        return v.coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        /** 任务栏迷你频谱条固定 4 根。 */
        const val DEFAULT_BARS = 4
        private const val TICK_MS = 16L
    }
}

/**
 * 全局共享的数据源：主屏与副屏的频谱条必须显示同一份律动，
 * 所以各窗格共用一个实例（内部按实际时间推进，多调用方也一致）。
 */
object VizLevels {
    private val source = SimulatedVizSource()

    fun levels(sensitivity: Float): FloatArray = synchronized(source) {
        source.levels(System.currentTimeMillis(), LyricsStore.playingEffective, sensitivity)
    }
}

/**
 * 任务栏里的迷你频谱条（4 根）：短小紧凑，占位与封面同一套布局规则。
 * 绘制端在 [LyricsPainter]，这里是几何与着色。
 */
object VizBars {

    const val COUNT = 4

    /** 4 根小柱的基准总宽（逻辑像素），随布局缩放与「大小」设置伸缩。 */
    private const val WIDTH_UNIT = 26.0

    fun width(layout: Double, sizePercent: Int): Double =
        (WIDTH_UNIT * layout * sizePercent / 100.0).coerceIn(10.0, 160.0)

    /**
     * 画 4 根柱子。[x] 为整组左缘，[y] 为内容盒顶，[h] 为内容盒高；
     * 柱子贴内容盒底生长，静默（全部能量 < 0.02）时干脆不画。
     */
    fun paint(
        g: Graphics2D, x: Double, y: Double, w: Double, h: Double,
        levels: FloatArray, s: RenderSettings, accent: Color? = null
    ) {
        val n = minOf(COUNT, levels.size)
        var peak = 0f
        for (v in levels) peak = maxOf(peak, v)
        if (peak < 0.02f) return
        val slot = w / COUNT
        val barW = slot * 0.5
        for (i in 0 until n) {
            val barH = (levels[i] * h * 0.5).coerceAtLeast(2.0)
            val bx = x + i * slot + (slot - barW) / 2.0
            val c = color(i, n, s, accent)
            // 辉光（灵动词岛式）：先铺一层放大的低透明度光晕，再画本体
            g.color = Color(c.red, c.green, c.blue, 55)
            g.fill(
                RoundRectangle2D.Double(
                    bx - barW * 0.35, y + h - barH - barW * 0.35,
                    barW * 1.7, barH + barW * 0.7, barW, barW
                )
            )
            g.color = c
            g.fill(
                RoundRectangle2D.Double(
                    bx, y + h - barH, barW, barH, barW / 2.0, barW / 2.0
                )
            )
        }
    }

    /**
     * 提取封面主色（灵动词岛式「封面取色」）：量化采样后取
     * 饱和度²×亮度 最高的颜色。灰白黑等低饱和封面返回 null（调用方回退渐变）。
     */
    fun dominantColor(image: BufferedImage): Color? {
        val step = maxOf(1, minOf(image.width, image.height) / 48)
        var best: Color? = null
        var bestScore = 0.0
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val argb = image.getRGB(x, y)
                val a = (argb ushr 24) and 0xFF
                if (a < 32) {
                    x += step
                    continue
                }
                val r = (argb shr 16) and 0xFF
                val g2 = (argb shr 8) and 0xFF
                val b = argb and 0xFF
                val max = maxOf(r, g2, b)
                val min = minOf(r, g2, b)
                val sat = if (max == 0) 0.0 else (max - min).toDouble() / max
                val score = sat * sat * (max / 255.0)
                if (score > bestScore) {
                    bestScore = score
                    best = Color(r, g2, b)
                }
                x += step
            }
            y += step
        }
        return if (bestScore < 0.045) null else best
    }

    private fun color(i: Int, n: Int, s: RenderSettings, accent: Color?): Color = when (s.vizColorMode) {
        VizColorMode.THEME ->
            if (Win32.isSystemLightTheme()) Color(30, 32, 38, 235) else Color(235, 238, 245, 235)
        VizColorMode.GRADIENT ->
            Color.getHSBColor(0.52f + 0.30f * i / (n.coerceAtLeast(2) - 1), 0.65f, 0.95f)
        VizColorMode.COVER ->
            accent ?: Color.getHSBColor(0.52f + 0.30f * i / (n.coerceAtLeast(2) - 1), 0.65f, 0.95f)
        VizColorMode.CUSTOM ->
            parseColor(s.vizColor) ?: Color(76, 194, 255)
    }

    /** 解析 #RRGGBB / #AARRGGBB；非法返回 null。 */
    fun parseColor(text: String): Color? {
        val t = text.trim()
        if (!t.startsWith("#")) return null
        return try {
            when (t.length) {
                7 -> Color(t.substring(1).toInt(16))
                9 -> Color(t.substring(1).toLong(16).toInt(), true)
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }
}