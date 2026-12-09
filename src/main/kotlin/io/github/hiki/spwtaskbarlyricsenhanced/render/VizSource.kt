package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import java.awt.Color
import java.awt.Graphics2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import kotlin.math.pow
import kotlin.math.sin

/**
 * 音频可视化的数据源：给出每根「柱子」的能量（0..1）。
 *
 * 生产实现有两个：[RealSpectrumSource]（WASAPI 回环真实频谱，见
 * [SpectrumCapture]）与 [SimulatedVizSource]（模拟律动，自动回落）。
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
 * 模拟律动源（参考灵动词岛 SyntheticSpectrum 思路，独立实现）：
 * 慢波（310ms 相位）+ 快脉冲（127ms 相位）双正弦叠加，温和「呼吸」。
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
        val slow = sin(nowMs / 310.0 + i * 1.7 + seed * 0.11)
        val pulse = sin(nowMs / 127.0 + i * 0.9 + seed * 0.07)
        val v = 0.28 + slow * 0.13 + pulse * 0.07
        return (v * sensitivity).toFloat().coerceIn(0.06f, 0.62f)
    }

    companion object {
        /** 任务栏迷你频谱条固定 4 根。 */
        const val DEFAULT_BARS = 9
        private const val TICK_MS = 16L
    }
}

/**
 * 全局共享的数据源：主屏与副屏的频谱条必须显示同一份律动。
 * 「实时音频」开启且助手可用时走真实频谱，否则回落模拟。
 */
object VizLevels {
    private val simulated = SimulatedVizSource()
    private val real = RealSpectrumSource()

    fun levels(s: RenderSettings): FloatArray {
        val playing = LyricsStore.playingEffective
        val sensitivity = s.vizSensitivity / 100f
        val raw = if (s.vizLive) {
            val live = real.levels(System.currentTimeMillis(), playing, sensitivity)
            if (real.available) live else simulated.levels(System.currentTimeMillis(), playing, sensitivity)
        } else {
            simulated.levels(System.currentTimeMillis(), playing, sensitivity)
        }
        return aggregate(raw, s.vizBars.coerceIn(1, 9))
    }

    /**
     * 9 个对数频段 → N 根柱：按对数切片取平均（CAVA 式可变柱数）。
     * N 少时相邻频段合并，N 多时逐段展开。
     */
    fun aggregate(raw: FloatArray, n: Int): FloatArray {
        if (n >= raw.size) return raw
        val out = FloatArray(n)
        for (i in 0 until n) {
            val a = i * raw.size / n
            val b = (((i + 1) * raw.size) / n).coerceAtMost(raw.size)
            var sum = 0f
            for (j in a until b) sum += raw[j]
            out[i] = sum / (b - a)
        }
        return out
    }

    /** 停用/退出时释放真实采集进程。 */
    fun stop() {
        real.stop()
    }
}

/**
 * 任务栏里的迷你频谱条（4 根）：短小紧凑，占位与封面同一套布局规则。
 * 几何**参考灵动词岛**：32px 基准、柱宽 3 / 间距 6、中心对称生长、单强调色。
 */
object VizBars {

    const val COUNT = 4

    /** 灵动岛式几何基准（32px 方形区域）。 */
    private const val BASE_SIZE = 32.0

    /** 峰值帽回落速度（每秒，CAVA 的 gravity 语义）。 */
    private const val GRAVITY = 0.45f

    private val peaks = FloatArray(9)
    private var peakNanos = 0L

    // ── 每帧复用的绘制对象：频谱是持续动画，避免每帧 new 一堆几何体 ──
    private val wavePoints = Array(9) { java.awt.geom.Point2D.Double() }
    private val waveCurve = java.awt.geom.Path2D.Double()
    private val waveFill = java.awt.geom.Path2D.Double()

    /** 提亮色缓存（key = 原色 rgb），避免每帧为每根柱子 new Color。 */
    private val brighterCache = HashMap<Int, Color>()

    /** 整组宽度（布局占位用），与 [paint] 的实际绘制跨度一致。 */
    fun width(h: Double, sizePercent: Int, bars: Int = 4): Double {
        val n = bars.coerceIn(1, 9)
        val span = 5.0 * (n - 1) + 3.0
        return (span * h / BASE_SIZE * sizePercent / 100.0).coerceIn(10.0, 200.0)
    }

    /**
     * 画 4 根柱子。[x] 为整组左缘，[y] 为内容盒顶，[h] 为内容盒高；
     * 柱子以内容盒垂直中心对称生长。
     *
     * ⚠️ 静默时**不隐藏**：安静段落里柱子应该收敛成一条水平的小平条
     * （高度 = `2*sc` 的底座），而不是整组消失。以前这里有一句
     * `if (peak < 0.02f) return`，于是副歌间的安静片段里频谱条凭空消失、
     * 下一段又冒出来——观感像坏了。
     */
    fun paint(
        g: Graphics2D, x: Double, y: Double, w: Double, h: Double,
        levels: FloatArray, s: RenderSettings, accent: Color? = null, monetTones: Monet.Tones? = null
    ) {
        val n = levels.size.coerceIn(1, 9)
        val sc = h / BASE_SIZE * (s.vizSizePercent / 100.0)
        // 图一的纤细比例：柱宽 3 : 间距 5（小间距、克制）
        val barW = 3.0 * sc
        val pitch = 5.0 * sc
        // 峰值帽状态（CAVA 式：即时跟随、重力回落）
        val now = System.nanoTime()
        val dt = if (peakNanos == 0L) 0.016 else ((now - peakNanos) / 1_000_000_000.0).coerceIn(0.0, 0.12)
        peakNanos = now
        // 全 9 槽都衰减：柱数减少再增加时，隐藏槽位的旧峰值不会闪现
        for (i in peaks.indices) {
            val v = if (i < n) levels[i].coerceIn(0f, 1f) else 0f
            peaks[i] = if (v >= peaks[i]) v else (peaks[i] - GRAVITY * dt.toFloat()).coerceAtLeast(v)
        }
        // 柱宽设置：默认 3:5 的柱宽:间距，按百分比缩放；上限压到间距的 90%，避免柱子粘连
        val widthScale = (s.vizBarWidthPercent / 100.0).coerceIn(0.6, 2.0)
        val barWUsed = (barW * widthScale).coerceAtMost(pitch * 0.9)
        val totalW = pitch * (n - 1) + barWUsed
        val x0 = x + (w - totalW) / 2.0
        val cy = y + h / 2.0
        val maxH = h * 0.65
        for (i in 0 until n) {
            val level = levels[i].coerceIn(0f, 1f)
            val barH = 2.0 * sc + level * (maxH - 2.0 * sc)
            val bx = x0 + i * pitch
            val c = color(i, n, s, accent, monetTones)
            val topY = cy - barH / 2.0
            when (s.vizStyle) {
                VizStyle.WAVE -> {
                    // 波形：用「中点二次贝塞尔」把电平连成平滑曲线，下方铺淡填充。
                    // 比折线更像示波器，也不会在 4 根柱子时显得锯齿。
                    val pts = ArrayList<java.awt.geom.Point2D.Double>(n)
                    for (i in 0 until n) {
                        val lv = levels[i].coerceIn(0f, 1f)
                        val point = wavePoints[i]
                        point.x = x0 + i * pitch + barWUsed / 2.0
                        point.y = cy - lv * maxH / 2.0
                        pts.add(point)
                    }
                    if (pts.size >= 2) {
                        val curve = smoothPath(pts, waveCurve)
                        waveFill.reset()
                        waveFill.append(curve, false)
                        waveFill.lineTo(pts.last().x, cy + maxH / 2.0)
                        waveFill.lineTo(pts[0].x, cy + maxH / 2.0)
                        waveFill.closePath()
                        g.color = Color(c.red, c.green, c.blue, 46)
                        g.fill(waveFill)

                        if (s.vizGlow && !s.lowPerformance) {
                            g.color = Color(c.red, c.green, c.blue, 60)
                            g.stroke = java.awt.BasicStroke(
                                (5.0 * sc).toFloat(),
                                java.awt.BasicStroke.CAP_ROUND,
                                java.awt.BasicStroke.JOIN_ROUND
                            )
                            g.draw(curve)
                        }

                        g.color = c
                        g.stroke = java.awt.BasicStroke(
                            (2.2 * sc).toFloat(),
                            java.awt.BasicStroke.CAP_ROUND,
                            java.awt.BasicStroke.JOIN_ROUND
                        )
                        g.draw(curve)
                        // 顶部再叠一条更亮的细线，像示波器的余晖
                        g.color = Color(255, 255, 255, 60)
                        g.stroke = java.awt.BasicStroke(
                            (0.9 * sc).toFloat(),
                            java.awt.BasicStroke.CAP_ROUND,
                            java.awt.BasicStroke.JOIN_ROUND
                        )
                        g.draw(curve)
                        g.stroke = java.awt.BasicStroke()
                    }
                }

                VizStyle.SPLIT -> {
                    val gap = (2.0 * sc).coerceAtMost(barH * 0.3)
                    val half = (barH - gap) / 2.0
                    if (half > 0.5) {
                        g.color = c
                        g.fill(
                            RoundRectangle2D.Double(
                                bx, cy - gap / 2.0 - half, barWUsed, half,
                                barWUsed / 2.0, barWUsed / 2.0
                            )
                        )
                        g.color = brighter(c, 0.18f)
                        g.fill(
                            RoundRectangle2D.Double(
                                bx, cy + gap / 2.0, barWUsed, half,
                                barWUsed / 2.0, barWUsed / 2.0
                            )
                        )
                    }
                }

                VizStyle.BARS, VizStyle.PILLS -> {
                    // 药丸比圆角柱明显更宽（占满间距的 ~80%），并且用平涂 + 顶部高光，
                    // 避免「两种样式看起来一样」
                    val pill = s.vizStyle == VizStyle.PILLS
                    val bw = if (pill) {
                        minOf(pitch * 0.82, barWUsed * 2.4)
                    } else {
                        minOf(barWUsed, pitch * 0.5)
                    }
                    val pillX = bx + (barWUsed - bw) / 2.0
                    if (s.vizGlow) {
                        g.color = Color(c.red, c.green, c.blue, 55)
                        g.fill(
                            RoundRectangle2D.Double(
                                pillX - bw * 0.4, topY - bw * 0.4,
                                bw * 1.8, barH + bw * 0.8, bw, bw
                            )
                        )
                    }
                    // 圆角柱：渐变；药丸：平涂（顶部叠一条高光）
                    if (pill || barH < 3.0) {
                        g.color = c
                    } else {
                        g.paint = java.awt.LinearGradientPaint(
                            java.awt.geom.Point2D.Float(bx.toFloat(), topY.toFloat()),
                            java.awt.geom.Point2D.Float(bx.toFloat(), (topY + barH).toFloat()),
                            floatArrayOf(0f, 1f),
                            arrayOf(brighter(c, 0.28f), c)
                        )
                    }
                    val radius = if (pill) bw / 2.0 else bw * 0.22
                    g.fill(RoundRectangle2D.Double(pillX, topY, bw, barH, radius, radius))
                    g.paint = null
                    if (pill && barH > 4.0) {
                        // 药丸顶部高光，和圆角柱的渐变质感拉开区别
                        g.color = Color(255, 255, 255, 40)
                        g.fill(
                            RoundRectangle2D.Double(
                                pillX + bw * 0.18, topY + bw * 0.18,
                                bw * 0.64, (barH * 0.18).coerceAtLeast(1.0),
                                bw * 0.32, bw * 0.32
                            )
                        )
                    }
                    if (!pill && s.vizPeakCaps && peaks[i] > 0.02f) {
                        val peakH = 2.0 * sc + peaks[i] * (maxH - 2.0 * sc)
                        val capH = (1.2 * sc).coerceAtLeast(1.0)
                        val capY = cy - peakH / 2.0 - capH
                        g.color = brighter(c, 0.45f)
                        g.fill(
                            RoundRectangle2D.Double(
                                pillX + (bw - barWUsed.coerceAtMost(bw)) / 2.0, capY,
                                barWUsed.coerceAtMost(bw), capH, capH / 2.0, capH / 2.0
                            )
                        )
                    }
                }

                VizStyle.BLOCKS -> {
                    // 一列向上堆叠的小方块：点亮的层数随音量增加（整体限制在柱高内）
                    val lit = (2 + level * 4f).toInt().coerceIn(1, 6)
                    val step = barH / lit
                    val block = minOf(barWUsed, step * 0.82).coerceAtLeast(1.5)
                    for (d in 0 until lit) {
                        val by = cy + barH / 2.0 - (d + 1) * step + (step - block) / 2.0
                        val t = if (lit == 1) 0f else d / (lit - 1).toFloat()
                        g.color = if (t > 0.62f) brighter(c, 0.32f) else c
                        g.fill(
                            RoundRectangle2D.Double(
                                bx, by, block, block, block * 0.28, block * 0.28
                            )
                        )
                    }
                }

                VizStyle.SPIKE -> {
                    // 上下对称的尖峰：中间亮、两端收细
                    val half = level * maxH / 2.0
                    if (half > 0.5) {
                        val path = java.awt.geom.Path2D.Double()
                        path.moveTo(bx + barWUsed / 2.0, cy - half)
                        path.lineTo(bx + barWUsed, cy)
                        path.lineTo(bx + barWUsed / 2.0, cy + half)
                        path.lineTo(bx, cy)
                        path.closePath()
                        g.color = c
                        g.fill(path)
                        g.color = Color(255, 255, 255, 55)
                        g.fill(
                            java.awt.geom.Ellipse2D.Double(
                                bx + barWUsed / 2.0 - barWUsed * 0.18,
                                cy - barWUsed * 0.18,
                                barWUsed * 0.36, barWUsed * 0.36
                            )
                        )
                    }
                }

                VizStyle.DOTS -> {
                    // 一列圆点：点亮的点数随音量增加，整体居中
                    val dot = barWUsed.coerceAtLeast(2.0)
                    val step = dot * 1.55
                    val lit = (2 + level * 5f).toInt().coerceIn(1, 7)
                    val span = step * (lit - 1)
                    val startY = cy - span / 2.0
                    for (d in 0 until lit) {
                        val dotY = startY + d * step - dot / 2.0
                        val t = if (lit == 1) 0f else d / (lit - 1).toFloat()
                        g.color = if (t > 0.66f) brighter(c, 0.35f) else c
                        g.fill(java.awt.geom.Ellipse2D.Double(bx, dotY, dot, dot))
                    }
                }

                VizStyle.SPLIT -> {
                    // 上下分离双柱：中间留 2*sc 的缝，两种高度各画一半
                    val gap = (2.0 * sc).coerceAtMost(barH * 0.3)
                    val half = (barH - gap) / 2.0
                    if (half > 0.5) {
                        g.color = c
                        g.fill(
                            RoundRectangle2D.Double(
                                bx, cy - gap / 2.0 - half, barWUsed, half,
                                barWUsed / 2.0, barWUsed / 2.0
                            )
                        )
                        g.color = brighter(c, 0.18f)
                        g.fill(
                            RoundRectangle2D.Double(
                                bx, cy + gap / 2.0, barWUsed, half,
                                barWUsed / 2.0, barWUsed / 2.0
                            )
                        )
                    }
                    if (s.vizPeakCaps && peaks[i] > 0.02f) {
                        val peakH = 2.0 * sc + peaks[i] * (maxH - 2.0 * sc)
                        val capH = (1.2 * sc).coerceAtLeast(1.0)
                        g.color = brighter(c, 0.45f)
                        g.fill(
                            RoundRectangle2D.Double(
                                bx, cy - peakH / 2.0 - capH, barWUsed, capH,
                                capH / 2.0, capH / 2.0
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Catmull-Rom 平滑：把各柱电平连成真正顺滑、且穿过每个点的曲线。
     *
     * 4 个点时二次贝塞尔仍显棱角；这里每段再采样 12 个点，端点夹紧不甩出去。
     */
    private fun smoothPath(
        points: List<java.awt.geom.Point2D.Double>,
        path: java.awt.geom.Path2D.Double
    ): java.awt.geom.Path2D.Double {
        path.reset()
        if (points.isEmpty()) return path
        path.moveTo(points[0].x, points[0].y)
        val n = points.size
        for (i in 0 until n - 1) {
            val p0 = points[(i - 1).coerceAtLeast(0)]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = points[(i + 2).coerceAtMost(n - 1)]
            for (step in 1..12) {
                val t = step / 12.0
                path.lineTo(
                    catmullRom(p0.x, p1.x, p2.x, p3.x, t),
                    catmullRom(p0.y, p1.y, p2.y, p3.y, t)
                )
            }
        }
        return path
    }

    private fun catmullRom(p0: Double, p1: Double, p2: Double, p3: Double, t: Double): Double {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5 * (
            2.0 * p1 +
                (-p0 + p2) * t +
                (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2 +
                (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3
            )
    }

    /** 向白提亮 t（0..1）。 */
    private fun brighter(c: Color, t: Float): Color {
        val f = t.coerceIn(0f, 1f)
        val key = (c.rgb shl 8) or (f * 255).toInt()
        brighterCache[key]?.let { return it }
        val out = Color(
            (c.red + (255 - c.red) * f).toInt(),
            (c.green + (255 - c.green) * f).toInt(),
            (c.blue + (255 - c.blue) * f).toInt(),
            c.alpha
        )
        if (brighterCache.size > 64) brighterCache.clear()
        brighterCache[key] = out
        return out
    }

    /**
     * 提取封面主色（「封面取色」）：量化采样后取饱和度²×亮度 最高的颜色。
     * 灰白黑等低饱和封面返回 null（调用方回退渐变色）。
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

    private fun color(i: Int, n: Int, s: RenderSettings, accent: Color?, monetTones: Monet.Tones? = null): Color =
        when (s.vizColorMode) {
            VizColorMode.THEME ->
                if (Win32.isSystemLightTheme()) Color(30, 32, 38, 235) else Color(235, 238, 245, 235)
            VizColorMode.GRADIENT -> {
                // 白 → 紫：色相锁 0.73，饱和度由 0.08 渐浓到 0.63（参照截图的糖果渐变）
                val tt = i.toFloat() / (n.coerceAtLeast(2) - 1)
                Color.getHSBColor(0.73f, 0.08f + 0.55f * tt, 1f)
            }
            VizColorMode.COVER ->
                accent ?: Color.getHSBColor(0.52f + 0.30f * i / (n.coerceAtLeast(2) - 1), 0.65f, 0.95f)
            VizColorMode.MONET ->
                monetTones?.accent ?: accent ?: Color.getHSBColor(0.52f, 0.55f, 0.95f)
            VizColorMode.MONET_GRADIENT ->
                monetTones?.gradient?.get(i % monetTones.gradient.size)
                    ?: accent ?: Color.getHSBColor(0.73f, 0.10f + 0.5f * i / (n.coerceAtLeast(2) - 1), 1f)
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