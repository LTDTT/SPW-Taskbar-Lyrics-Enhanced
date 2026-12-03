@file:OptIn(com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import com.xuncorp.spw.workshop.api.PlaybackExtensionPoint
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 「引擎扰动」抑制不能被**换曲**误触发。
 *
 * 现场日志（v1.2.43）：
 * ```
 * 37574ms  frame.new  key=...#0#しないで - あたらよ     ← 新歌首行刚出来
 * 37575ms  frame.null churn                          ← 立刻被扰动抑制压掉
 * 38579ms  frame.ok   frame.new 同一行                ← 约 1 秒后才恢复
 * ```
 * 原因是宿主换曲的固定时序 `Idle → Buffering → Ready`（1 秒内三次）与
 * 「切输出设备」的扰动形态一模一样。扰动抑制会武装 6 秒，显示沿要等
 * 位置证据过 400ms 变可信才放行——于是"新歌词闪一下、空白约 1 秒、再出现"。
 *
 * 规则：换曲窗口内（[CHURN_EXEMPT] 默认 1.5s）的状态机连打**不计入扰动**，
 * 并解除上一首残留的抑制；真正的切设备扰动（没有换曲）仍然照旧武装。
 */
class LyricsStoreChurnTest {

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

    private fun advance(ms: Long) {
        nowNanos += ms * 1_000_000L
    }

    private fun item(title: String = "t") = PlaybackExtensionPoint.MediaItem(
        title, "artist", "album", "albumArtist", "C:/Music/$title.flac"
    )

    @Test
    fun `track switch state burst does not arm engine churn`() {
        LyricsStore.onSongChanged(item("a"))
        LyricsStore.onIsPlayingChanged(true)
        advance(2_000)
        LyricsStore.onIsPlayingChanged(false)

        // 换曲 + 宿主的 Idle → Buffering → Ready 连打
        advance(50)
        LyricsStore.onSongChanged(item("b"))
        LyricsStore.onPlaybackStateChanged(PlaybackExtensionPoint.State.Idle)
        LyricsStore.onPlaybackStateChanged(PlaybackExtensionPoint.State.Buffering)
        advance(20)
        LyricsStore.onPlaybackStateChanged(PlaybackExtensionPoint.State.Ready)

        assertEquals(
            0L, LyricsStore.engineChurnUntilNanos,
            "换曲自带的状态连打不能被当成引擎扰动，否则新歌词会先闪一下再空白约 1 秒"
        )
    }

    @Test
    fun `device switch burst without song change still arms churn`() {
        LyricsStore.onSongChanged(item("a"))
        LyricsStore.onIsPlayingChanged(true)
        advance(3_000) // 走出换曲豁免窗口

        LyricsStore.onPlaybackStateChanged(PlaybackExtensionPoint.State.Buffering)
        advance(100)
        LyricsStore.onPlaybackStateChanged(PlaybackExtensionPoint.State.Ready)

        assertTrue(
            LyricsStore.engineChurnUntilNanos > nowNanos,
            "没有换曲的连打仍应武装扰动抑制（防切输出设备时的假播放）"
        )
    }
}
