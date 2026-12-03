package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 时间轴三件套回归测试（独立实现）：速率感知外推 / seek 确认窗口 / 暂停冻结。
 */
class TimelineHardeningTest {

    private var clock = 1_000_000_000L

    @Before
    fun setUp() {
        clock = 1_000_000_000L
        LyricsStore.clear()
        LyricsStore.nanoClock = { clock }
    }

    private fun sec(n: Long) {
        clock += n * 1_000_000_000L
    }

    @Test
    fun rateAwareExtrapolationTracksSpeed() {
        // 1.5 倍速：每秒位置走 1500ms
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(0)
        sec(1); LyricsStore.onPositionUpdated(1_500)
        sec(1); LyricsStore.onPositionUpdated(3_000)   // rate 已收敛 ≈1.5
        sec(1)                                          // 无回调，靠外推
        val est = LyricsStore.estimatedPositionMs()
        // 常速外推只有 4000；速率感知应到 ≈4500
        assertTrue("1.5x 外推 " + est + " 应 >= 4300", est >= 4_300L)
    }

    @Test
    fun seekAckWindowDropsStaleClock() {
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(0)
        sec(1); LyricsStore.onPositionUpdated(1_000)
        LyricsStore.onSeekTo(50_000)
        // 旧时钟尾巴：seek 确认前补发的更新（偏差 >2s）
        LyricsStore.onPositionUpdated(1_200)
        val est = LyricsStore.estimatedPositionMs()
        assertTrue("旧时钟应被丢弃（" + est + " ≈ 50000）", est >= 48_000L)
    }

    @Test
    fun pauseFreezesPresentation() {
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(0)
        sec(1); LyricsStore.onPositionUpdated(1_000)
        LyricsStore.onIsPlayingChanged(false)
        // 暂停后迟到的野回调不得移动画面
        sec(1); LyricsStore.onPositionUpdated(25_000)
        val est = LyricsStore.estimatedPositionMs()
        assertTrue("暂停冻结（" + est + " ≈ 1000）", est in -500L..2_500L)
    }
}