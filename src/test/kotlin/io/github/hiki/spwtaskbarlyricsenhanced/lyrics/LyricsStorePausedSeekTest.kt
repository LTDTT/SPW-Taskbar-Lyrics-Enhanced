package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import io.github.hiki.spwtaskbarlyricsenhanced.HostCapabilities
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 暂停时拖动进度条 / 点宿主歌词跳句：
 * 任务栏歌词应停在选定位置，不能"演"一遍逐字动画再弹回去。
 */
class LyricsStorePausedSeekTest {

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
        HostCapabilities.setProbeForTest(null)
        LyricsStore.nanoClock = { System.nanoTime() }
        LyricsStore.wallClock = { System.currentTimeMillis() }
        LyricsStore.clear()
    }

    private fun advance(ms: Long) {
        nowNanos += ms * 1_000_000L
    }

    @Test
    fun `paused seek stays at the chosen position`() {
        HostCapabilities.setProbeForTest { false }
        LyricsStore.onIsPlayingChanged(false)
        LyricsStore.onSeekTo(60_000)
        advance(2_000)
        assertEquals(60_000, LyricsStore.estimatedPositionMs())
        assertFalse(LyricsStore.playing)
    }

    @Test
    fun `dragging while paused does not fake playback`() {
        HostCapabilities.setProbeForTest { false }
        LyricsStore.onIsPlayingChanged(false)
        LyricsStore.onPositionUpdated(10_000)
        advance(200)
        LyricsStore.onPositionUpdated(12_000)
        advance(300)
        assertEquals(12_000, LyricsStore.estimatedPositionMs())
        assertFalse(LyricsStore.playing)
    }

    @Test
    fun `seek while playing still extrapolates smoothly`() {
        HostCapabilities.setProbeForTest { true }
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onSeekTo(60_000)
        advance(500)
        val p = LyricsStore.estimatedPositionMs()
        assertTrue(p in 60_400..60_600, "播放中 seek 后应继续外推，实际 $p")
        assertTrue(LyricsStore.playing)
    }
}
