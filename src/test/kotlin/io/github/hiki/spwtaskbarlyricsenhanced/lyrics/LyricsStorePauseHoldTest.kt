package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import io.github.hiki.spwtaskbarlyricsenhanced.HostCapabilities
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 暂停时逐字高亮不能往回跳：
 * 宿主最后一次位置回调通常落后画面几百毫秒，直接回落到它会让高亮倒退。
 */
class LyricsStorePauseHoldTest {

    private var nowNanos = 1_000_000_000L

    @BeforeTest
    fun setUp() {
        nowNanos = 1_000_000_000L
        LyricsStore.clear()
        LyricsStore.nanoClock = { nowNanos }
        LyricsStore.wallClock = { nowNanos / 1_000_000L }
        HostCapabilities.setProbeForTest { true }
    }

    @AfterTest
    fun tearDown() {
        HostCapabilities.setProbeForTest(null)
        LyricsStore.nanoClock = { System.nanoTime() }
        LyricsStore.wallClock = { System.currentTimeMillis() }
        LyricsStore.clear()
    }

    private fun advance(ms: Long) {
        nowNanos += ms * 1_000_000L
    }

    /** 播放中推进几次，并让画面外推一段。 */
    private fun playingAndExtrapolated(): Long {
        LyricsStore.onIsPlayingChanged(true)
        var pos = 10_000L
        LyricsStore.onPositionUpdated(pos)
        repeat(3) {
            advance(1_000)
            pos += 1_000
            LyricsStore.onPositionUpdated(pos)
        }
        advance(400)
        return LyricsStore.estimatedPositionMs()
    }

    @Test
    fun `pausing keeps the displayed position`() {
        val shown = playingAndExtrapolated()
        HostCapabilities.setProbeForTest { false }
        LyricsStore.onIsPlayingChanged(false)
        advance(1_500)
        assertTrue(
            LyricsStore.estimatedPositionMs() >= shown,
            "暂停后不应回退：shown=$shown actual=${LyricsStore.estimatedPositionMs()}"
        )
    }

    @Test
    fun `stale callbacks while paused do not drag the position back`() {
        val shown = playingAndExtrapolated()
        HostCapabilities.setProbeForTest { false }
        LyricsStore.onIsPlayingChanged(false)
        // 宿主暂停后仍每秒回调同一个旧位置
        LyricsStore.onPositionUpdated(13_000)
        advance(1_000)
        LyricsStore.onPositionUpdated(13_000)
        assertEquals(shown, LyricsStore.estimatedPositionMs())
    }

    @Test
    fun `seek while paused can jump backwards`() {
        playingAndExtrapolated()
        HostCapabilities.setProbeForTest { false }
        LyricsStore.onIsPlayingChanged(false)
        LyricsStore.onSeekTo(5_000)
        advance(500)
        assertEquals(5_000, LyricsStore.estimatedPositionMs())
    }
}
