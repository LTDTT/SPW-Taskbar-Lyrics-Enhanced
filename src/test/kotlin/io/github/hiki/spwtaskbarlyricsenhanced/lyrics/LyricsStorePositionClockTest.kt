@file:OptIn(com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 显示位置时钟：倍速外推 + 误差补偿 + 不回退。
 *
 * 宿主约每秒才回调一次位置，倍速下两次回调之间"跳着走"。以前外推固定按 1x，
 * 且每次回调把显示位置硬按回宿主值，于是逐字高亮表现为「跟不上」和「偶尔闪现」。
 */
class LyricsStorePositionClockTest {

    private var nowNanos = 1_000_000_000L

    @BeforeTest
    fun setUp() {
        nowNanos = 1_000_000_000L
        LyricsStore.clear()
        LyricsStore.nanoClock = { nowNanos }
        LyricsStore.wallClock = { nowNanos / 1_000_000L }
    }

    @AfterTest
    fun tearDown() {
        LyricsStore.nanoClock = { System.nanoTime() }
        LyricsStore.wallClock = { System.currentTimeMillis() }
        LyricsStore.clear()
    }

    private fun advanceWallClock(ms: Long) {
        nowNanos += ms * 1_000_000L
    }

    /** 让速率估计器收敛：按 [rate] 喂若干次推进回调。 */
    private fun feed(rate: Double, steps: Int, startPosition: Long = 1_000L): Long {
        var pos = startPosition
        LyricsStore.onPositionUpdated(pos)
        repeat(steps) {
            advanceWallClock(1_000)
            pos += (1_000 * rate).toLong()
            LyricsStore.onPositionUpdated(pos)
        }
        return pos
    }

    @Test
    fun `extrapolates between callbacks`() {
        feed(1.0, 4)
        advanceWallClock(400)
        val p = LyricsStore.estimatedPositionMs()
        assertTrue(p > 0)
        // 最后一次回调后的 400ms 应被外推出来
        val lastReported = 1_000L + 4 * 1_000L
        assertTrue(p in lastReported + 300..lastReported + 500, "外推位置应在回调后 400ms 附近，实际 $p")
    }

    @Test
    fun `extrapolates at playback speed`() {
        feed(1.5, 10)
        advanceWallClock(500)
        val p = LyricsStore.estimatedPositionMs()
        val lastReported = 1_000L + 10 * 1_500L
        // 1.5x 下 500ms 墙钟应走 750ms 媒体时间
        assertTrue(
            p in lastReported + 600..lastReported + 900,
            "1.5x 播放外推应约 +750ms，实际 +${p - lastReported}"
        )
    }

    @Test
    fun `display position never goes backwards`() {
        feed(1.0, 4)
        advanceWallClock(600)
        val before = LyricsStore.estimatedPositionMs()
        // 宿主回调报得比我们外推得少：以前这里会倒退，高亮"闪一下"
        LyricsStore.onPositionUpdated(before - 120)
        val after = LyricsStore.estimatedPositionMs()
        assertTrue(after >= before - 2, "显示位置不应回退（before=$before, after=$after）")
    }

    @Test
    fun `seek resets the clock`() {
        feed(1.0, 4)
        LyricsStore.onSeekTo(60_000)
        val p = LyricsStore.estimatedPositionMs()
        assertTrue(p in 59_900..60_200, "seek 后应直接对齐到新位置，实际 $p")
    }

    @Test
    fun `paused playback does not extrapolate`() {
        feed(1.0, 3)
        LyricsStore.onIsPlayingChanged(false)
        advanceWallClock(2_000)
        val p = LyricsStore.estimatedPositionMs()
        val lastReported = 1_000L + 3 * 1_000L
        assertEquals(lastReported, p, "暂停后不应继续外推")
    }
}
