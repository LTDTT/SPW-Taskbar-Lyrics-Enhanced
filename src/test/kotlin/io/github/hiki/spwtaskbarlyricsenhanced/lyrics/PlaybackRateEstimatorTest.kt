package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 播放速率估计。
 *
 * 这个类以前写好了却**没被任何地方调用**，于是倍速播放时外推按 1x 走，
 * 两次宿主回调之间位置持续落后——用户看到的「逐字略微跟不上唱」。
 * 这里钉住它的行为，避免再被孤立。
 */
class PlaybackRateEstimatorTest {

    private val msPerSec = 1_000_000_000.0

    private fun feed(est: PlaybackRateEstimator, startMs: Long, startNs: Long, rate: Double, steps: Int) {
        var pos = startMs
        var ns = startNs
        for (i in 1..steps) {
            val stepSec = 1.0
            pos += (stepSec * rate * 1000).toLong()
            ns += (stepSec * msPerSec).toLong()
            est.onAdvance(pos, ns)
        }
    }

    @Test
    fun `estimates normal speed`() {
        val est = PlaybackRateEstimator()
        feed(est, 0, 0, 1.0, 5)
        assertEquals(1.0, est.rate, 0.02)
    }

    @Test
    fun `estimates double speed`() {
        val est = PlaybackRateEstimator()
        feed(est, 0, 0, 2.0, 8)
        assertTrue(est.rate in 1.85..2.15, "2x 播放应估到约 2，实际 ${est.rate}")
    }

    @Test
    fun `discontinuity keeps the rate after a seek`() {
        val est = PlaybackRateEstimator()
        feed(est, 0, 0, 1.5, 8)
        val before = est.rate
        est.discontinuity()
        assertEquals(before, est.rate, 1e-9, "拖动进度条不改变播放倍速")
    }

    @Test
    fun `reset returns to normal speed on song change`() {
        val est = PlaybackRateEstimator()
        feed(est, 0, 0, 2.0, 8)
        est.reset()
        assertEquals(1.0, est.rate, 1e-9)
    }

    @Test
    fun `ignores single huge jump`() {
        val est = PlaybackRateEstimator()
        feed(est, 0, 0, 1.0, 5)
        // 一次 60x 的跳变（seek）应被丢弃，不污染速率
        est.onAdvance(60_000, 6 * msPerSec.toLong())
        assertTrue(est.rate < 1.2, "跳变不应把速率拉飞，实际 ${est.rate}")
    }
}
