package io.github.hiki.spwtaskbarlyricsenhanced.render

import java.awt.image.BufferedImage

/**
 * 封面换图的交叉淡化。
 *
 * 封面固定贴在歌词区左/右侧，**不参与换行滚动**——帧一换就硬切换图很突兀，
 * 异步解码的封面「后补」上屏时更是啪一下。这里对变化做一次 [durationMs] 的旧出新入。
 *
 * 判变有两级，缺一不可：
 *
 * 1. **作品身份**（[layers] 的 `key`，通常是歌曲 key）：变了才算「换歌」，才淡化。
 * 2. **位图身份**：同一首作品内部重新烘焙（拖动封面大小/圆角、换 DPI）时位图会换新，
 *    但那只是同一张图的另一种尺寸/圆角，**必须立刻替换、不做淡化**。
 *
 * ⚠️ 只按位图身份判变会有一个隐蔽后果：每拖一步都会从 `mix ≈ 0` 重新起一次 250ms
 * 淡化，可见帧永远只显示上一张图 → 用户看到的是「拖动不跟手、卡顿」。
 *
 * 叠法由绘制端决定（见 `LyricsPainter`）：旧图保持不透明、新图按 [Layers.mix]
 * 叠上去，总不透明度恒为 1。若两层都按 mix 互补淡化，中点总不透明度只有 0.75，
 * 封面会透出背景，看起来就是明暗闪烁。
 */
internal class CoverCrossfade(
    private val durationMs: Long = DEFAULT_DURATION_MS
) {

    /** 一次淡化的两层：[previous] 淡出、[current] 以 [mix] 的强度淡入。 */
    data class Layers(val current: BufferedImage?, val previous: BufferedImage?, val mix: Float)

    private var shown: BufferedImage? = null
    private var shownKey: String? = null
    private var fading: BufferedImage? = null
    private var startNanos = 0L

    /**
     * @param key 作品身份（歌曲 key）。为 null 时退回「按位图身份」的旧行为——
     *            单元测试与探针就是这么用的。
     */
    fun layers(cover: BufferedImage?, nowNanos: Long, key: String? = null): Layers {
        val keyChanged = key != null && key != shownKey
        val bitmapChanged = cover !== shown
        if (bitmapChanged || keyChanged) {
            // 同一首作品的重烘焙：直接换图，跳过淡化
            val rebake = key != null && !keyChanged && shown != null && cover != null
            fading = if (rebake) null else shown
            shown = cover
            if (key != null) {
                shownKey = key
            }
            // 重烘焙时把时间线直接推到终点，下面算出来的 mix 就是 1
            startNanos = if (rebake) nowNanos - durationMs * 1_000_000L else nowNanos
        }
        val t = ((nowNanos - startNanos) / 1_000_000.0 / durationMs).coerceIn(0.0, 1.0)
        if (t >= 1.0) {
            fading = null
        }
        return Layers(shown, fading, LineTransition.easeOutCubic(t).toFloat())
    }

    fun reset() {
        shown = null
        shownKey = null
        fading = null
    }

    companion object {
        /** 与显隐淡入淡出同量级：够柔、不拖沓。 */
        const val DEFAULT_DURATION_MS = 250L
    }
}
