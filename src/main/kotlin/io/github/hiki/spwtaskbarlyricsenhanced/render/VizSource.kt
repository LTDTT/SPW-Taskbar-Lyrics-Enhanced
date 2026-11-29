package io.github.hiki.spwtaskbarlyricsenhanced.render

import kotlin.math.pow
import kotlin.math.sin

/**
 * 音频可视化的数据源：给出每根「柱子」的能量（0..1）。
 *
 * ⚠️ 当前生产实现是 [SimulatedVizSource]（**模拟律动**）：真实频谱需要 WASAPI
 * 回环捕获音频流，Java 侧没有可用接口（宿主 Workshop API 也不提供采样数据）。
 * 模拟源的输出与真实频谱同构——未来接入真实音频源时，只需另写一个实现替换，
 * 渲染与配置不用动。
 */
interface VizSource {
    /**
     * 取当前各柱子的能量。
     *
     * @param nowMs 单调毫秒时钟（调用方持续推进）
     * @param playing 是否正在播放；false 时能量应逐渐衰减到 0
     * @param sensitivity 灵敏度倍率（约 0.5..2.0）
     */
    fun levels(nowMs: Long, playing: Boolean, sensitivity: Float = 1f): FloatArray
}

/**
 * 模拟律动源。
 *
 * 每根柱子是一条相位/频率不同的慢速游走曲线，叠加一个约 2.4Hz 的「节拍」脉动
 * 与低频偏置（左侧更高，像真实的音乐频谱）。非播放时指数衰减到 0。
 * 对同一调用序列完全确定（便于测试）。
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
        // 每 16ms 一拍的指数逼近系数，按实际间隔缩放
        val k = (dt.toFloat() / TICK_MS).coerceIn(0.15f, 3f) * (if (playing) 0.38f else 0.30f)
        for (i in 0 until bars) {
            val target = if (playing) pseudo(i, nowMs, sensitivity) else 0f
            current[i] += (target - current[i]) * k
            if (current[i] < 0f) current[i] = 0f
            if (current[i] > 1f) current[i] = 1f
        }
        return current.copyOf()
    }

    /** 单柱目标值：慢速游走 × 节拍脉动 × 低频偏置。 */
    private fun pseudo(i: Int, nowMs: Long, sensitivity: Float): Float {
        val t = nowMs / 1000.0
        val freq = 0.55 + 0.13 * ((i * 7 + seed) % 5)
        val wobble = sin(t * freq * 2.1 + i * 0.73 + seed) * 0.5 + 0.5
        val beat = (sin(t * 2.4 + seed * 0.31) * 0.5 + 0.5).pow(2.2)
        val bassBias = 1.0 - i.toDouble() / bars * 0.45
        val v = (0.30 + 0.52 * wobble * (0.42 + 0.58 * beat)) * bassBias * sensitivity
        return v.coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        const val DEFAULT_BARS = 24
        private const val TICK_MS = 16L
    }
}