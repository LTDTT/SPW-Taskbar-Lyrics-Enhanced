package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.AlphaComposite
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.math.roundToInt

/**
 * 推屏动画的绘制组件：
 * - 手势瞬间截「旧页面」快照；
 * - 甩动反馈（按样式水平/垂直轻移或缩放脉冲）；
 * - 推屏合成（推屏 / 上推 / 淡入淡出 / 缩放）。
 *
 * 与状态机（何时开始/结束）解耦：这里只负责"给定进度与参数，画一帧"。
 * 离屏图按画布尺寸复用，推屏结束/中止时释放大图。
 */
internal class PushRenderer {

    private var scratch: BufferedImage? = null
    private var oldImage: BufferedImage? = null
    private var temp: BufferedImage? = null

    private fun reuse(reference: BufferedImage, current: BufferedImage?): BufferedImage =
        if (current != null && current.width == reference.width && current.height == reference.height) {
            current
        } else {
            BufferedImage(reference.width, reference.height, BufferedImage.TYPE_INT_ARGB_PRE)
        }

    private fun clear(canvas: BufferedImage) {
        val g = canvas.createGraphics()
        try {
            g.composite = AlphaComposite.Src
            g.color = java.awt.Color(0, 0, 0, 0)
            g.fillRect(0, 0, canvas.width, canvas.height)
        } finally {
            g.dispose()
        }
    }

    /** 手势触发瞬间把当前画面留一张快照，作为推屏的「旧页面」。 */
    fun snapshot(canvas: BufferedImage) {
        val target = reuse(canvas, oldImage)
        oldImage = target
        val g = target.createGraphics()
        try {
            g.composite = AlphaComposite.Src
            g.drawImage(canvas, 0, 0, null)
        } finally {
            g.dispose()
        }
    }

    /** 甩动阶段：把旧画面快照画回画布。 */
    fun paintSnapshot(canvas: BufferedImage) {
        clear(canvas)
        val old = oldImage ?: return
        if (old.width != canvas.width || old.height != canvas.height) return
        val g = canvas.createGraphics()
        try {
            g.composite = AlphaComposite.Src
            g.drawImage(old, 0, 0, null)
        } finally {
            g.dispose()
        }
    }

    /** 甩动反馈：不同动画样式用不同的反馈形态。 */
    fun feedback(
        canvas: BufferedImage,
        style: SwipeAnimation,
        dir: Int,
        startedNanos: Long,
        nowNanos: Long
    ) {
        val t = ((nowNanos - startedNanos) / 1_000_000.0).coerceIn(0.0, NUDGE_MS)
        val k = kotlin.math.sin(Math.PI * t / NUDGE_MS)
        if (k <= 0.0) return
        val amp = when (style) {
            SwipeAnimation.SLIDE -> canvas.width * NUDGE_RATIO
            SwipeAnimation.SLIDE_UP -> canvas.height * NUDGE_VERTICAL_RATIO
            else -> 0.0
        }
        val (dx, dy) = swipeFeedbackOffset(style, dir, amp, k)
        applyTransform(canvas, dx, dy, swipeFeedbackScale(style, k))
    }

    private fun applyTransform(canvas: BufferedImage, dx: Double, dy: Double, scale: Double) {
        if (kotlin.math.abs(dx) < 0.5 && kotlin.math.abs(dy) < 0.5 && scale == 1.0) return
        val copyImage = reuse(canvas, temp)
        temp = copyImage
        val copy = copyImage.createGraphics()
        try {
            copy.composite = AlphaComposite.Src
            copy.drawImage(canvas, 0, 0, null)
        } finally {
            copy.dispose()
        }
        clear(canvas)
        val g = canvas.createGraphics()
        try {
            g.composite = AlphaComposite.SrcOver
            g.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR
            )
            val at = java.awt.geom.AffineTransform()
            if (scale != 1.0) {
                at.translate(canvas.width / 2.0, canvas.height / 2.0)
                at.scale(scale, scale)
                at.translate(-canvas.width / 2.0, -canvas.height / 2.0)
            }
            at.translate(dx, dy)
            g.drawImage(copyImage, at, null)
        } finally {
            g.dispose()
        }
    }

    /**
     * 推屏的一帧：旧内容滑出/淡出，新内容滑入/淡入。
     *
     * @param frozen 冻结的新歌帧（动画期间内容不随播放进度变化）
     * @return true 表示动画已结束（旧快照与临时图已释放）
     */
    fun paint(
        canvas: BufferedImage,
        frozen: LyricsFrame,
        s: RenderSettings,
        dpiScale: Double,
        nowNanos: Long,
        painter: LyricsPainter,
        style: SwipeAnimation,
        dir: Int,
        startedNanos: Long
    ): Boolean {
        val progress = PushPolicy.progress(nowNanos, startedNanos, PUSH_DURATION_MS)
        // ease-in-out cubic：起步与收尾都慢，中段快
        val ease = if (progress < 0.5) {
            4.0 * progress * progress * progress
        } else {
            1.0 - Math.pow(-2.0 * progress + 2.0, 3.0) / 2.0
        }
        val scratchImage = reuse(canvas, scratch)
        scratch = scratchImage
        painter.paint(scratchImage, frozen, s, dpiScale, null, 0.0)
        clear(canvas)
        val g = canvas.createGraphics()
        try {
            g.composite = AlphaComposite.SrcOver
            g.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR
            )
            val w = canvas.width.toDouble()
            val h = canvas.height.toDouble()
            val cx = w / 2.0
            val cy = h / 2.0

            fun drawLayer(image: BufferedImage, alpha: Float, scale: Double, dx: Double, dy: Double) {
                if (alpha <= 0.002f) return
                val at = java.awt.geom.AffineTransform()
                if (scale != 1.0) {
                    at.translate(cx, cy)
                    at.scale(scale, scale)
                    at.translate(-cx, -cy)
                }
                at.translate(dx, dy)
                val previous = g.composite
                g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)
                g.drawImage(image, at, null)
                g.composite = previous
            }

            val old = oldImage
            val (oldOffset, newOffset) = swipeLayerOffsets(style, dir, ease, w, h)
            when (style) {
                SwipeAnimation.SLIDE, SwipeAnimation.SLIDE_UP -> {
                    if (old != null && old.width == canvas.width) {
                        drawLayer(old, 1f, 1.0, oldOffset.first, oldOffset.second)
                    }
                    drawLayer(scratchImage, 1f, 1.0, newOffset.first, newOffset.second)
                }

                SwipeAnimation.FADE -> {
                    if (old != null && old.width == canvas.width) {
                        drawLayer(old, (1.0 - ease).toFloat(), 1.0, 0.0, 0.0)
                    }
                    drawLayer(scratchImage, ease.toFloat(), 1.0, 0.0, 0.0)
                }

                SwipeAnimation.ZOOM -> {
                    if (old != null && old.width == canvas.width) {
                        drawLayer(old, (1.0 - ease).toFloat(), 1.0 + 0.15 * ease, 0.0, 0.0)
                    }
                    drawLayer(scratchImage, ease.toFloat(), 0.80 + 0.20 * ease, 0.0, 0.0)
                }
            }
        } finally {
            g.dispose()
        }
        if (progress >= 1.0) {
            release()
        }
        return progress >= 1.0
    }

    /** 甩动阶段结束、开始推屏前：只丢临时图，**旧快照还要用于推屏合成**。 */
    fun releaseTemp() {
        temp = null
    }

    /** 推屏结束/中止：释放旧快照与临时图（scratch 保留复用）。 */
    fun release() {
        oldImage = null
        temp = null
    }

    /** 窗口重建：全部释放。 */
    fun reset() {
        scratch = null
        oldImage = null
        temp = null
    }

    companion object {
        /** 推屏动画时长（毫秒）。 */
        const val PUSH_DURATION_MS = 420.0

        /** 甩动反馈时长（毫秒）。 */
        const val NUDGE_MS = 300.0

        /** 推屏甩动幅度：画布宽度的 5%。 */
        const val NUDGE_RATIO = 0.05

        /** 上推甩动幅度：画布高度的 6%。 */
        const val NUDGE_VERTICAL_RATIO = 0.06
    }
}
