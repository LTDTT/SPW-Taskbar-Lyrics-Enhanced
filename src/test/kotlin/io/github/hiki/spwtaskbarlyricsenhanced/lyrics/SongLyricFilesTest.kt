package io.github.hiki.spwtaskbarlyricsenhanced.lyrics

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 每首歌手动指定的歌词文件：存储与优先级。
 *
 * 优先级是这一批的核心：手动文件必须压过内嵌与同名 `.lrc`，文件消失时又要能退回。
 */
class SongLyricFilesTest {

    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("spw-lyric-files").toFile()
        SongLyricFiles.resetForTest()
        SongLyricFiles.attach(dir)
    }

    @AfterTest
    fun tearDown() {
        SongLyricFiles.resetForTest()
        dir.deleteRecursively()
    }

    @Test
    fun `parse and format round trip`() {
        val map = linkedMapOf("abc" to "C:\\Music\\a.lrc", "def" to "D:\\b.lrc")
        val text = SongLyricFiles.format(map)
        assertEquals(map, SongLyricFiles.parse(text))
        // 注释与坏行被忽略
        val messy = "# 注释\n\n坏行没有制表符\nk\tC:\\x.lrc"
        assertEquals(mapOf("k" to "C:\\x.lrc"), SongLyricFiles.parse(messy))
    }

    @Test
    fun `put get remove`() {
        val f = File(dir, "custom.lrc").apply { writeText("[00:01.00]A\n") }
        SongLyricFiles.put("song1", f)
        assertEquals(f.absolutePath, SongLyricFiles.get("song1")?.absolutePath)
        assertEquals(1, SongLyricFiles.count())
        assertEquals(f.absolutePath, SongLyricFiles.rawPath("song1"))

        SongLyricFiles.remove("song1")
        assertNull(SongLyricFiles.get("song1"))
        assertEquals(0, SongLyricFiles.count())
    }

    @Test
    fun `missing file yields null but keeps raw record`() {
        SongLyricFiles.put("song2", File(dir, "gone.lrc"))
        assertNull(SongLyricFiles.get("song2"), "文件不存在时不返回，避免下游读失败")
        assertNotNull(SongLyricFiles.rawPath("song2"), "记录本身还在，诊断能看到")
    }

    @Test
    fun `manual file wins over sidecar`() {
        val audio = File(dir, "song.mp3").apply { writeText("not really audio") }
        File(dir, "song.lrc").writeText("[00:01.00]sidecar\n[00:02.00]line2\n")
        val manual = File(dir, "manual.lrc").apply {
            writeText("[00:01.00]manual\n[00:02.00]line2\n")
        }

        SongLyricFiles.put("k1", manual)
        val parsed = LyricsStore.parseFrom(audio, "k1")
        assertEquals(LyricsOrigin.MANUAL, parsed.origin)
        assertEquals("manual", parsed.lines.first().text)

        SongLyricFiles.remove("k1")
        val sidecar = LyricsStore.parseFrom(audio, "k1")
        assertEquals(LyricsOrigin.SIDECAR, sidecar.origin)
        assertEquals("sidecar", sidecar.lines.first().text)
    }

    @Test
    fun `manual file falls back when unreadable`() {
        val audio = File(dir, "song2.mp3").apply { writeText("x") }
        File(dir, "song2.lrc").writeText("[00:01.00]sidecar\n")
        val broken = File(dir, "broken.lrc").apply { writeText("完全没有时间戳的一行") }

        SongLyricFiles.put("k2", broken)
        val parsed = LyricsStore.parseFrom(audio, "k2")
        assertEquals(LyricsOrigin.SIDECAR, parsed.origin, "手动文件解析不出歌词时应退回同名 .lrc")
    }
}
