package io.github.hiki.spwtaskbarlyricsenhanced.render

import io.github.hiki.spwtaskbarlyricsenhanced.AppLanguage
import io.github.hiki.spwtaskbarlyricsenhanced.I18n
import io.github.hiki.spwtaskbarlyricsenhanced.lyrics.LyricSong
import kotlin.test.BeforeTest
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class NoLyricsFrameTest {

    @BeforeTest
    fun pinLanguage() {
        // 提示文案随语言切换，这里钉死简体中文以便断言字面值
        I18n.language = AppLanguage.ZH_CN
    }

    private val song = LyricSong("key", "晴天", "周杰伦", "", "C:/Music/song.flac")
    private val cover = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)

    @Test
    fun `instrumental shows hint with song info and cover`() {
        val frame = NoLyricsFrame.compose(song, RenderSettings(), cover)
        assertEquals("无歌词", frame.mainText)
        assertEquals("晴天 · 周杰伦", frame.secondText)
        assertSame(cover, frame.cover)
        assertEquals(0, frame.cells.size, "提示帧没有逐字单元")
    }

    @Test
    fun `second line respects none mode`() {
        val frame = NoLyricsFrame.compose(song, RenderSettings(secondLine = SecondLineMode.NONE), cover)
        assertNull(frame.secondText)
    }

    @Test
    fun `missing metadata falls back gracefully`() {
        val empty = LyricSong("key", "", "", "", "")
        val frame = NoLyricsFrame.compose(empty, RenderSettings(), null)
        assertEquals("无歌词", frame.mainText)
        assertNull(frame.secondText)
    }

    @Test
    fun `cover can be disabled by settings`() {
        // compose 只是装帧；封面的取舍在 coverFor（与歌词帧共用一条路径）
        val frame = NoLyricsFrame.compose(song, RenderSettings(showCover = false), null)
        assertNull(frame.cover)
    }
}