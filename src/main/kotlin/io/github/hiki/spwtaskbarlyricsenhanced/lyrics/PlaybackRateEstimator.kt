package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.math.abs

/**
 * 从宿主位置回调估计「媒体秒 / 墙钟秒」，让时间轴外推适配倍速播放。
 *
 * 采样规则（独立设计）：相邻两发**推进**回调（300ms~5s 间隔）给出一个观测速率，
 * 落在 [0.25, 4.0] 才收；与当前值偏离过大视为变速/跳变直接换值，否则按
 * 30% 权重渐进。seek / 暂停 / 换曲只断开样本连续性（速率本身保留——
 * 拖动进度条不会改变播放倍速）。
 */
internal class PlaybackRateEstimator {

    /** 当前估计的播放速率（1.0 = 常速）。 */
    @Volatile
    var rate: Double = 1.0
        private set

    private var prevPosMs = Long.MIN_VALUE
    private var prevNs = 0L

    /** 断开样本连续性（seek / 暂停 / 状态切换）；速率保留。 */
    fun discontinuity() {
        prevPosMs = Long.MIN_VALUE
    }

    /** 彻底复位（换曲）：速率回到常速。 */
    fun reset() {
        rate = 1.0
        discontinuity()
    }

    /** 喂一发推进回调。仅在推进回调上调用，重复回调会把速率拖向 0。 */
    fun onAdvance(positionMs: Long, nowNs: Long) {
        val prev = prevPosMs
        val prevTime = prevNs
        prevPosMs = positionMs
        prevNs = nowNs
        if (prev == Long.MIN_VALUE) return
        val elapsedSec = (nowNs - prevTime) / 1_000_000_000.0
        if (elapsedSec < 0.3 || elapsedSec > 5.0) return
        val observed = (positionMs - prev) / 1000.0 / elapsedSec
        if (observed < 0.25 || observed > 4.0) return
        rate = if (abs(observed - rate) > 0.3) observed else rate * 0.7 + observed * 0.3
    }
}