@file:OptIn(com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import com.xuncorp.spw.workshop.api.PlaybackExtensionPoint
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 「启动时别闪歌词」与「用户暂停要立刻消失」的两个信号源。
 *
 * 渲染器的无播放隐藏有一道 1.2s 宽限，本意是吸收宿主状态机的 Idle/Buffering 毛刺。
 * 但它把两件不该等的事也兜住了：
 *
 * 1. **刚启动、还没播过任何东西**时，宿主照样推歌词行与位置 0 → 任务栏闪一下歌词；
 * 2. **用户按暂停**是明确的用户动作 → 却也要等 1.2s 才消失。
 *
 * 所以这里把「是否真的播放过」与「是否显式暂停」分开记：
 * - [LyricsStore.hasPlayedEver] 一旦见过真播放就置位，重启插件才清；
 * - [LyricsStore.userPausedAtNanos] 只由 `onIsPlayingChanged(false)` 打，
 *   状态机的 Idle 毛刺**不能**打（否则宽限期就形同虚设）。
 */
class LyricsStorePauseSignalTest {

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

    private fun item() = PlaybackExtensionPoint.MediaItem(
        "title", "artist", "album", "albumArtist", "C:/Music/test.flac"
    )

    @Test
    fun `never played means no frame should be shown`() {
        LyricsStore.onSongChanged(item())
        // 宿主在没播的时候也会推行与位置 0
        LyricsStore.onPositionUpdated(0)
        assertFalse(LyricsStore.hasPlayedEver, "位置没推进过就不算播放过")
        assertFalse(LyricsStore.playingEffective)
    }

    @Test
    fun `playing marks hasPlayedEver`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        assertTrue(LyricsStore.hasPlayedEver)
        assertEquals(0L, LyricsStore.userPausedAtNanos, "播放中不该有暂停标记")
    }

    @Test
    fun `position advance also marks hasPlayedEver`() {
        // 插件启动晚于首曲：错过 onIsPlayingChanged(true)，靠位置推进补
        LyricsStore.onSongChanged(item())
        LyricsStore.onPositionUpdated(1_000)
        LyricsStore.onPositionUpdated(2_000)
        assertTrue(LyricsStore.hasPlayedEver)
    }

    @Test
    fun `explicit pause is recorded`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        nowNanos += 500_000_000L
        LyricsStore.onIsPlayingChanged(false)
        assertEquals(nowNanos, LyricsStore.userPausedAtNanos, "用户暂停必须打上标记")
    }

    @Test
    fun `state machine idle does not look like an explicit pause`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        nowNanos += 300_000_000L
        // 缓冲/切设备时的 Idle 毛刺：只改播放值，不能标成「用户暂停」
        LyricsStore.onPlaybackStateChanged(PlaybackExtensionPoint.State.Idle)
        assertFalse(LyricsStore.playing, "Idle 应把播放值压成 false")
        assertEquals(0L, LyricsStore.userPausedAtNanos, "毛刺不能触发立即隐藏")
    }

    @Test
    fun `resume clears the pause mark`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onIsPlayingChanged(false)
        assertNotEquals(0L, LyricsStore.userPausedAtNanos)
        LyricsStore.onIsPlayingChanged(true)
        assertEquals(0L, LyricsStore.userPausedAtNanos)
        assertTrue(LyricsStore.hasPlayedEver)
    }
}
