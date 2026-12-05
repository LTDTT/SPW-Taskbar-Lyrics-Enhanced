package io.github.hiki.spwtaskbarlyricsenhanced.render

/**
 * 渲染耗时统计（滚动窗口）。
 *
 * 用途有两个：
 * - 诊断信息里带上「最近平均/峰值帧耗时、跳过多少帧」，用户反馈卡顿时有据可查；
 * - 回归时验证优化是否真的生效（例如静止帧跳过有没有起作用）。
 */
class FrameStats(private val window: Int = 120) {

    private val samples = LongArray(window.coerceAtLeast(1))
    private var cursor = 0
    private var count = 0

    /** 累计真正绘制的帧数。 */
    var paintedFrames: Long = 0L
        private set

    /** 累计跳过的帧数（画面完全没变、也不在动画中）。 */
    var skippedFrames: Long = 0L
        private set

    fun record(frameNanos: Long) {
        samples[cursor] = frameNanos
        cursor = (cursor + 1) % samples.size
        if (count < samples.size) count++
        paintedFrames++
    }

    fun recordSkip() {
        skippedFrames++
    }

    fun averageNanos(): Double {
        if (count == 0) return 0.0
        var sum = 0L
        for (i in 0 until count) sum += samples[i]
        return sum.toDouble() / count
    }

    fun maxNanos(): Long {
        var max = 0L
        for (i in 0 until count) if (samples[i] > max) max = samples[i]
        return max
    }

    /** 诊断用的一行摘要。 */
    fun summary(): String {
        val avgMs = averageNanos() / 1_000_000.0
        val maxMs = maxNanos() / 1_000_000.0
        return "avg=%.2fms max=%.2fms painted=%d skipped=%d"
            .format(java.util.Locale.ROOT, avgMs, maxMs, paintedFrames, skippedFrames)
    }

    fun reset() {
        cursor = 0
        count = 0
        paintedFrames = 0
        skippedFrames = 0
    }
}
