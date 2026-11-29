package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.Str
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricsStore
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 音频可视化小组件：独立的小型置顶窗口，显示随音乐律动的频谱条 / 波形。
 *
 * - 点击穿透、不抢焦点（复用分层窗口的 exStyle），铺在桌面角落不影响操作
 * - 播放时淡入、停止播放淡出；设置关闭立即收窗
 * - 数据源为模拟律动（见 [SimulatedVizSource]），渲染与配置已为真实音频源预留
 */
/** 屏幕矩形（供定位计算，测试可直接构造）。 */
data class ScreenRect(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal class VizWidget(
    private val settingsProvider: () -> RenderSettings
) {

    @Volatile private var running = false
    @Volatile private var generation = 0
    private var thread: Thread? = null

    @Volatile private var statusText: String = ""

    private val source = SimulatedVizSource()

    @Synchronized
    fun start() {
        if (running) return
        running = true
        val gen = ++generation
        thread = Thread({ loop(gen) }, "spw-taskbar-lyrics-viz").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop(joinBudgetMs: Long = 2000L) {
        running = false
        generation++
        val t = thread
        thread = null
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(joinBudgetMs.coerceAtLeast(0L))
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    fun status(): String = statusText

    private fun active(gen: Int): Boolean = running && gen == generation

    private fun loop(gen: Int) {
        if (!Win32.isAvailable()) {
            statusText = I18n.t(Str.VIZ_DISABLED)
            return
        }
        var window: TaskbarLayerWindow? = null
        var image: BufferedImage? = null
        var alpha = 0
        // 任务栏几何不必逐帧扫；2 秒一查足够（换屏/改设置会在 2 秒内跟上）
        var cachedTaskbar: Win32.Taskbar? = null
        var lastScanAt = 0L
        try {
            while (active(gen)) {
                val s = settingsProvider()
                if (!s.vizEnabled) {
                    val stale = window
                    if (stale != null) {
                        stale.destroy()
                        window = null
                        image = null
                        alpha = 0
                    }
                    statusText = I18n.t(Str.VIZ_DISABLED)
                    sleep(500, gen)
                    continue
                }
                val now = System.currentTimeMillis()
                if (cachedTaskbar == null || now - lastScanAt > SCAN_INTERVAL_MS) {
                    cachedTaskbar = Win32.findTaskbars().firstOrNull { !it.secondary }
                    lastScanAt = now
                }
                val taskbar = cachedTaskbar
                if (taskbar == null) {
                    statusText = I18n.t(Str.VIZ_DISABLED)
                    sleep(500, gen)
                    continue
                }
                val scale = taskbar.scale() * s.vizSizePercent / 100.0
                val w = (BASE_WIDTH * scale).roundToInt().coerceIn(80, 1200)
                val h = (BASE_HEIGHT * scale).roundToInt().coerceIn(36, 400)
                val r = Win32.screenRect()
                val screen = ScreenRect(r.left, r.top, r.right, r.bottom)
                val (x, y) = cornerPosition(
                    s.vizPosition, screen, taskbar.top, w, h, MARGIN
                )
                if (window == null || image == null || image.width != w || image.height != h) {
                    window?.destroy()
                    window = TaskbarLayerWindow(taskbar.hwnd, x, y, w, h, false)
                    image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
                    alpha = 0
                }
                val win = requireNotNull(window)
                val canvas = requireNotNull(image)
                win.setBounds(x, y, w, h)

                val playing = LyricsStore.playingEffective
                val levels = source.levels(now, playing, s.vizSensitivity / 100f)
                paint(canvas, levels, s)

                // 淡入淡出：目标 255（播放中）/ 0（暂停）；差值 2 以内直接贴齐
                val targetAlpha = if (playing) 255 else 0
                if (abs(targetAlpha - alpha) <= 2) {
                    alpha = targetAlpha
                } else {
                    alpha += ((targetAlpha - alpha) * 0.2f).roundToInt()
                    alpha = alpha.coerceIn(0, 255)
                }
                win.pushFrame(pixelsOf(canvas), alpha)
                statusText = I18n.t(Str.VIZ_LABEL) +
                    if (alpha > 0) I18n.t(Str.VIZ_SHOWING) else I18n.t(Str.VIZ_HIDDEN)
                sleep(if (alpha > 0) FRAME_MS else IDLE_MS, gen)
            }
        } catch (t: Throwable) {
            statusText = I18n.t(Str.VIZ_LABEL) + t.message
        } finally {
            window?.destroy()
        }
    }

    // ── 绘制 ────────────────────────────────────────────────────────────

    private fun paint(img: BufferedImage, levels: FloatArray, s: RenderSettings) {
        val g = img.createGraphics()
        try {
            g.composite = AlphaComposite.Src
            g.color = Color(0, 0, 0, 0)
            g.fillRect(0, 0, img.width, img.height)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            when (s.vizStyle) {
                VizStyle.BARS -> paintBars(g, img.width, img.height, levels, s)
                VizStyle.WAVE -> paintWave(g, img.width, img.height, levels, s)
            }
        } finally {
            g.dispose()
        }
    }

    private fun paintBars(g: Graphics2D, w: Int, h: Int, levels: FloatArray, s: RenderSettings) {
        val n = levels.size
        val slot = w.toFloat() / n
        val barW = (slot * 0.62f).coerceAtLeast(2f)
        val radius = barW / 2f
        for (i in 0 until n) {
            val level = levels[i]
            val barH = (level * (h - 4f)).coerceAtLeast(3f)
            val x = i * slot + (slot - barW) / 2f
            g.color = barColor(i, n, s)
            g.fill(RoundRectangle2D.Double(x.toDouble(), (h - barH).toDouble(), barW.toDouble(), barH.toDouble(), radius.toDouble(), radius.toDouble()))
        }
    }

    private fun paintWave(g: Graphics2D, w: Int, h: Int, levels: FloatArray, s: RenderSettings) {
        val n = levels.size
        val mid = h / 2f
        val amplitude = (h / 2f - 3f).coerceAtLeast(4f)
        val pts = Array(n) { i ->
            floatArrayOf(i * w.toFloat() / (n - 1), mid - (levels[i] - 0.35f) * amplitude * 1.6f)
        }
        g.stroke = BasicStroke((h / 14f).coerceAtLeast(2.5f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.color = barColor(0, 1, s)
        for (i in 0 until n - 1) {
            g.drawLine(pts[i][0].roundToInt(), pts[i][1].roundToInt().coerceIn(1, h - 2),
                pts[i + 1][0].roundToInt(), pts[i + 1][1].roundToInt().coerceIn(1, h - 2))
        }
    }

    private fun barColor(i: Int, n: Int, s: RenderSettings): Color = when (s.vizColorMode) {
        VizColorMode.THEME ->
            if (Win32.isSystemLightTheme()) Color(30, 32, 38, 235) else Color(235, 238, 245, 235)
        VizColorMode.GRADIENT ->
            Color.getHSBColor(0.52f + 0.30f * i / (n.coerceAtLeast(2) - 1), 0.65f, 0.95f)
        VizColorMode.CUSTOM ->
            parseColor(s.vizColor) ?: Color(76, 194, 255)
    }

    private fun pixelsOf(image: BufferedImage): IntArray =
        (image.raster.dataBuffer as DataBufferInt).data

    private fun sleep(ms: Long, gen: Int) {
        val end = System.currentTimeMillis() + ms
        while (active(gen) && System.currentTimeMillis() < end) {
            Thread.sleep(minOf(50L, ms))
        }
    }

    companion object {

        private const val BASE_WIDTH = 240
        private const val BASE_HEIGHT = 56
        private const val MARGIN = 24
        private const val FRAME_MS = 33L
        private const val IDLE_MS = 250L
        private const val SCAN_INTERVAL_MS = 2000L


        /**
         * 计算小组件左上角的屏幕坐标。
         * 底部两角贴在任务栏上沿之上（任务栏在屏幕底部的前提与主功能一致）。
         */
        fun cornerPosition(
            pos: VizPosition, screen: ScreenRect, taskbarTop: Int,
            w: Int, h: Int, margin: Int
        ): Pair<Int, Int> {
            val x = when (pos) {
                VizPosition.BOTTOM_LEFT, VizPosition.TOP_LEFT -> screen.left + margin
                VizPosition.BOTTOM_RIGHT, VizPosition.TOP_RIGHT -> screen.right - w - margin
            }
            val y = when (pos) {
                VizPosition.TOP_LEFT, VizPosition.TOP_RIGHT -> screen.top + margin
                VizPosition.BOTTOM_LEFT, VizPosition.BOTTOM_RIGHT -> taskbarTop - h - margin
            }
            return x to y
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
}