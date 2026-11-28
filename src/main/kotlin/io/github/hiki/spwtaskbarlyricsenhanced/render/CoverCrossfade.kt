package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.image.BufferedImage

/**
 * 封面换图的交叉淡化。
 *
 * 封面固定贴在歌词区左/右侧，**不参与换行滚动**——帧一换就硬切换图很突兀，
 * 异步解码的封面「后补」上屏时更是啪一下。这里对位图对象的变化做一次
 * [durationMs] 的旧出新入：旧图淡出、新图淡入，视觉上像"化"过去。
 *
 * 判变用的是**位图对象身份**（`!==`）而不是内容比较：同一首歌的封面缓存
 * 命中时是同一个对象，不会误起淡化。
 */
internal class CoverCrossfade(
    private val durationMs: Long = DEFAULT_DURATION_MS
) {

    /** 一次淡化的两层：[previous] 淡出、[current] 以 [mix] 的强度淡入。 */
    data class Layers(val current: BufferedImage?, val previous: BufferedImage?, val mix: Float)

    private var shown: BufferedImage? = null
    private var fading: BufferedImage? = null
    private var startNanos = 0L

    fun layers(cover: BufferedImage?, nowNanos: Long): Layers {
        if (cover !== shown) {
            fading = shown
            shown = cover
            startNanos = nowNanos
        }
        val t = ((nowNanos - startNanos) / 1_000_000.0 / durationMs).coerceIn(0.0, 1.0)
        if (t >= 1.0) {
            fading = null
        }
        return Layers(shown, fading, LineTransition.easeOutCubic(t).toFloat())
    }

    fun reset() {
        shown = null
        fading = null
    }

    companion object {
        /** 与显隐淡入淡出同量级：够柔、不拖沓。 */
        const val DEFAULT_DURATION_MS = 250L
    }
}