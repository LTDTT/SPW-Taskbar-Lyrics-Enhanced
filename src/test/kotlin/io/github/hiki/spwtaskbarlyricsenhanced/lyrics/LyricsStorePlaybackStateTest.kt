@file:OptIn(com.xuncorp.spw.workshop.api.UnstableSpwWorkshopApi::class)

package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import com.xuncorp.spw.workshop.api.PlaybackExtensionPoint
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 切换音频设备后的「假播放」状态：宿主一直报「正在播放 + 位置不变」。
 * 旧行为是播放标志永远为 true——无播放隐藏不生效，位置外推还会让歌词
 * 每秒往前飘一秒再被回调拽回（「反复滚到下一句再跳回上一句」）。
 * 这里把「位置推进证据」的停滞判定钉死。
 */
class LyricsStorePlaybackStateTest {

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

    private fun item() = PlaybackExtensionPoint.MediaItem(
        "title", "artist", "album", "albumArtist", "C:/Music/test.flac"
    )

    @Test
    fun `same position callbacks freeze extrapolation after two repeats`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(1000)
        LyricsStore.onPositionUpdated(2000)
        advance(500)
        assertEquals(2500L, LyricsStore.estimatedPositionMs(), "推进中：两次回调之间应该外推")

        // 单次同值 = 位置取整/量化抖动：不冻结，外推继续（v1.2.3 顺滑语义）
        LyricsStore.onPositionUpdated(2000)
        advance(500)
        assertEquals(3000L, LyricsStore.estimatedPositionMs(), "单次同值不冻结（顺滑）")

        // 连续同值 = 位置真没在走（暂停 / 切设备假播放）：冻结，
        // 不再每秒往前飘 1 秒再被拽回（歌词反复横跳的来源）。
        LyricsStore.onPositionUpdated(2000)
        assertEquals(2000L, LyricsStore.estimatedPositionMs())
        advance(500)
        assertEquals(2000L, LyricsStore.estimatedPositionMs())
    }

    @Test
    fun `stale playback counts as not playing for auto hide`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(1000)
        LyricsStore.onPositionUpdated(2000)
        assertTrue(LyricsStore.playingEffective)

        // 位置不再推进（宿主反复报同一个值），超过证据保质期
        var waited = 0L
        while (waited <= 4_000L) {
            advance(1_000)
            LyricsStore.onPositionUpdated(2000)
            waited += 1_000
        }
        assertTrue(LyricsStore.playing, "宿主自报的播放态没变")
        assertFalse(LyricsStore.playingEffective, "但位置停滞超过保质期后应视为没在播放")

        LyricsStore.onPositionUpdated(3000)
        assertTrue(LyricsStore.playingEffective, "位置重新推进后恢复")
    }

    @Test
    fun `resume is trusted until evidence expires`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onPositionUpdated(1000)
        LyricsStore.onIsPlayingChanged(false)
        assertFalse(LyricsStore.playingEffective)

        LyricsStore.onIsPlayingChanged(true)
        assertTrue(LyricsStore.playingEffective, "刚恢复播放先当在播放，等位置推进证据接力")

        advance(4_000)
        LyricsStore.onPositionUpdated(1000)
        assertFalse(LyricsStore.playingEffective, "恢复后一直没有任何位置推进，不该无限信任")
    }

    @Test
    fun `hosts without position callbacks keep trusting the playing flag`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        advance(60_000)
        assertTrue(LyricsStore.playingEffective, "从不回调位置的老宿主维持旧行为")
    }

    @Test
    fun `same song reload keeps the playback position`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onIsPlayingChanged(true)
        LyricsStore.onPositionUpdated(5000)
        LyricsStore.onPositionUpdated(6000)

        LyricsStore.onSongChanged(item())

        assertEquals(6000L, LyricsStore.positionMs, "同一首歌重新加载（如切换音频设备）不能把位置清零")
    }

    @Test
    fun `instrumental settles as soon as the host confirms no lyrics`() {
        LyricsStore.onSongChanged(item())
        advance(900)
        LyricsStore.onLyricsLoadFinished(item())
        assertEquals(LyricsState.NONE, LyricsStore.lyricsState, "宿主确认加载完成 + 宽限期一过就判无歌词，纯音乐秒出提示")
    }

    @Test
    fun `settle waits out the fast grace right after a song change`() {
        LyricsStore.onSongChanged(item())
        LyricsStore.onLyricsLoadFinished(item())
        assertEquals(LyricsState.PENDING, LyricsStore.lyricsState, "刚换曲先留宽限，不闪「无歌词」")
        advance(900)
        LyricsStore.onSongSettled()
        assertEquals(LyricsState.NONE, LyricsStore.lyricsState)
    }

    @Test
    fun `stale load finished callback from another song is ignored`() {
        LyricsStore.onSongChanged(item())
        advance(2_000)
        val other = PlaybackExtensionPoint.MediaItem("t", "a", "al", "aa", "C:/Music/other.flac")
        LyricsStore.onLyricsLoadFinished(other)
        assertEquals(LyricsState.PENDING, LyricsStore.lyricsState, "换曲竞态的过期回调不能提前判死")
    }

    @Test
    fun `time window fallback still works without host confirmation`() {
        LyricsStore.onSongChanged(item())
        advance(5_100)
        LyricsStore.onSongSettled()
        assertEquals(LyricsState.NONE, LyricsStore.lyricsState, "老宿主不回调加载完成时按时间窗兜底")
    }

    @Test
    fun `late lyrics recover from the no lyrics state`() {
        LyricsStore.onSongChanged(item())
        advance(900)
        LyricsStore.onLyricsLoadFinished(item())
        assertEquals(LyricsState.NONE, LyricsStore.lyricsState)
        LyricsStore.onLyricLineUpdated(
            PlaybackExtensionPoint.LyricsLine(1000, 2000, emptyList(), "迟到的歌词", null)
        )
        assertEquals(LyricsState.READY, LyricsStore.lyricsState, "迟到的歌词要能把提示滚成歌词")
    }
    @Test
    fun `scheduled recheck settles without any further callbacks`() {
        var scheduled: (() -> Unit)? = null
        LyricsStore.settleScheduler = { _, block -> scheduled = block }
        LyricsStore.onSongChanged(item())
        advance(50) // 宽限未到
        LyricsStore.onLyricsLoadFinished(item())
        assertEquals(LyricsState.PENDING, LyricsStore.lyricsState)
        val block = scheduled
        assertNotNull(block, "宽限未到时应登记一次延迟补检，而不是干等位置轮询")
        advance(400) // 越过 300ms 宽限
        block.invoke()
        assertEquals(LyricsState.NONE, LyricsStore.lyricsState, "补检到点即判，不依赖任何回调")
    }

    @Test
    fun `settle change wakes the renderer hook exactly once`() {
        var woke = 0
        LyricsStore.settleListener = { woke++ }
        LyricsStore.onSongChanged(item())
        advance(400)
        LyricsStore.onLyricsLoadFinished(item())
        assertEquals(1, woke, "判定翻转应唤醒渲染线程")
        LyricsStore.onSongSettled()
        assertEquals(1, woke, "状态没变的重复调用不再唤醒")
    }

    @Test
    fun `stale line update right after a song switch is dropped`() {
        LyricsStore.onSongChanged(item())
        advance(50)
        val other = PlaybackExtensionPoint.MediaItem("t2", "a2", "al2", "aa2", "C:/Music/next.flac")
        LyricsStore.onSongChanged(other) // 真换曲
        // 上一首晚到的行回调（跨线程乱序送达）
        LyricsStore.onLyricLineUpdated(
            PlaybackExtensionPoint.LyricsLine(1000, 2000, emptyList(), "旧歌的歌词", null)
        )
        assertEquals(0, LyricsStore.lines.size, "换曲窗口内的行更新是上一首的残余，必须丢弃")
        assertEquals(LyricsState.PENDING, LyricsStore.lyricsState, "不能被旧行提前判成有歌词")
    }

    @Test
    fun `line updates after the guard window are accepted`() {
        val other = PlaybackExtensionPoint.MediaItem("t2", "a2", "al2", "aa2", "C:/Music/next.flac")
        LyricsStore.onSongChanged(other)
        advance(LyricsStore.LINE_STALE_GUARD_MS + 100)
        LyricsStore.onLyricLineUpdated(
            PlaybackExtensionPoint.LyricsLine(1000, 2000, emptyList(), "新歌的歌词", null)
        )
        assertEquals(1, LyricsStore.lines.size)
        assertEquals("新歌的歌词", LyricsStore.lines[0].text)
    }

    @Test
    fun `same song reload does not gate line updates`() {
        LyricsStore.onSongChanged(item())
        advance(LyricsStore.LINE_STALE_GUARD_MS + 100)
        LyricsStore.onSongChanged(item()) // 同曲重新加载，不算换曲
        LyricsStore.onLyricLineUpdated(
            PlaybackExtensionPoint.LyricsLine(1000, 2000, emptyList(), "循环回来的歌词", null)
        )
        assertEquals(1, LyricsStore.lines.size, "同曲循环不应被换曲窗口误伤")
    }

    @Test
    fun `content snapshot pairs song lines and state together`() {
        LyricsStore.onSongChanged(item())
        advance(LyricsStore.LINE_STALE_GUARD_MS + 100)
        LyricsStore.onLyricLineUpdated(
            PlaybackExtensionPoint.LyricsLine(1000, 2000, emptyList(), "配对", null)
        )
        val (song, lines, state) = LyricsStore.contentSnapshot()
        assertEquals("C:/Music/test.flac", song?.path)
        assertEquals(1, lines.size)
        assertEquals(LyricsState.READY, state)
    }}
